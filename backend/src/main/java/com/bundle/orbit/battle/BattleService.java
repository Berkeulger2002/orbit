package com.bundle.orbit.battle;

import com.bundle.orbit.game.GameRules;
import com.mongodb.client.model.IndexOptions;
import com.mongodb.MongoException;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.HashMap;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ThreadLocalRandom;
import org.bson.Document;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.data.domain.Sort;
import org.springframework.data.mongodb.core.FindAndModifyOptions;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.query.Criteria;
import org.springframework.data.mongodb.core.query.Query;
import org.springframework.data.mongodb.core.query.Update;
import org.springframework.data.mongodb.MongoTransactionManager;
import org.springframework.http.HttpStatus;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;
import java.util.concurrent.ConcurrentHashMap;
import org.springframework.web.server.ResponseStatusException;

@Service
@ConditionalOnProperty(name = "orbit.battle.enabled", havingValue = "true")
public class BattleService {
    private static final Duration WAIT_LIMIT = Duration.ofMinutes(2);
    private static final Duration BOT_WAIT = Duration.ofSeconds(10);
    private static final int MAX_EXPIRED_TURNS_PER_READ = 100;
    private final MongoTemplate mongo;
    private final BattleLevel pool;
    private final BattleEvents events;
    private final BattleSettings settings;
    private final TransactionTemplate transaction;
    private static final Duration REACTION_COOLDOWN = Duration.ofSeconds(3);
    private static final Set<String> ALLOWED_EMOTES = Set.of(
            "thumbs_up", "fire", "clap", "think", "gg", "sweat");
    private static final Map<String, String> CHAT_PRESETS = Map.of(
            "hello", "Merhaba!",
            "nice_move", "İyi hamle!",
            "good_luck", "Bol şans!",
            "good_game", "Güzel oyun!",
            "repeat", "Rövanş isterim");
    private final ConcurrentHashMap<String, Instant> lastReactionAt = new ConcurrentHashMap<>();
    public BattleService(MongoTemplate mongo, BattleLevel battleLevel,
                         BattleEvents events, BattleSettings settings,
                         MongoTransactionManager transactionManager) {
        this.mongo = mongo;
        this.pool = battleLevel;
        this.events = events;
        this.settings = settings;
        this.transaction = new TransactionTemplate(transactionManager);
    }

    @EventListener(ApplicationReadyEvent.class)
    public void ensureIndexes() {
        var matches = mongo.getCollection("battle-matches");
        matches.createIndex(new Document("players", 1),
                new IndexOptions().name("battle_open_player_unique").unique(true)
                        .partialFilterExpression(new Document("open", true)));
        matches.createIndex(new Document("status", 1).append("createdAt", 1),
                new IndexOptions().name("battle_status_created"));
        mongo.getCollection("battle-player-history").createIndex(
                new Document("userId", 1).append("puzzleHash", 1),
                new IndexOptions().name("battle_player_puzzle_unique").unique(true));
    }
    public void sendEmote(String userId, String matchId, String emoteId) {
        if (matchId == null || matchId.isBlank() || !ALLOWED_EMOTES.contains(emoteId)) {
            return;
        }
        BattleMatch match = mongo.findById(matchId, BattleMatch.class);
        if (match == null || !"ACTIVE".equals(match.status())) {
            return;
        }
        int seat = match.players().indexOf(userId);
        if (seat < 0) {
            return;
        }
        Instant now = Instant.now();
        if (reserveReaction(matchId, userId, now)) {
            events.emote(match.players(), seat, emoteId, now.toEpochMilli());
        }
    }

    public void sendChat(String userId, String matchId, String messageId) {
        String text = CHAT_PRESETS.get(messageId);
        if (matchId == null || matchId.isBlank() || text == null) return;
        BattleMatch match = mongo.findById(matchId, BattleMatch.class);
        if (match == null || !"ACTIVE".equals(match.status())) return;
        int seat = match.players().indexOf(userId);
        if (seat < 0) return;
        Instant now = Instant.now();
        if (!reserveReaction(matchId, userId, now)) return;
        try {
            mongo.insert(new BattleChatMessage(UUID.randomUUID().toString(), matchId,
                    userId, seat, messageId, text, now));
        } catch (RuntimeException exception) {
            lastReactionAt.remove(matchId + ":" + userId, now);
            throw exception;
        }
        events.chat(match.players(), matchId, seat, messageId, now.toEpochMilli());
    }

    private boolean reserveReaction(String matchId, String userId, Instant now) {
        boolean[] allowed = {false};
        lastReactionAt.compute(matchId + ":" + userId, (ignored, previous) -> {
            if (previous == null || !now.isBefore(previous.plus(REACTION_COOLDOWN))) {
                allowed[0] = true;
                return now;
            }
            return previous;
        });
        return allowed[0];
    }
    public BattleView current(String userId) {
        reconnected(userId);
        BattleMatch match = openFor(userId);
        if (match != null && "WAITING".equals(match.status())
                && hasCompatibleEarlierWaiting(match)) {
            if (cancelWaiting(match)) return join(userId);
            match = openFor(userId);
        }
        if (match == null) {
            match = mongo.findOne(Query.query(Criteria.where("players").is(userId))
                    .with(Sort.by(Sort.Direction.DESC, "createdAt")), BattleMatch.class);
        }
        return match == null ? null : view(advanceExpired(match), userId);
    }

    private boolean hasCompatibleEarlierWaiting(BattleMatch own) {
        Query waiting = Query.query(Criteria.where("status").is("WAITING")
                .and("open").is(true)
                .and("createdAt").gt(Instant.now().minus(WAIT_LIMIT)))
                .with(Sort.by(Sort.Direction.ASC, "createdAt")
                        .and(Sort.by(Sort.Direction.ASC, "_id"))).limit(100);
        for (BattleMatch candidate : mongo.find(waiting, BattleMatch.class)) {
            int order = candidate.createdAt().compareTo(own.createdAt());
            if (order > 0 || (order == 0 && candidate.id().compareTo(own.id()) >= 0)) {
                break;
            }
            try {
                chooseLevel(List.of(own.players().get(0), candidate.players().get(0)));
                return true;
            } catch (NoFreshLevelException ignored) {
                // Keep waiting until a player with a shared fresh puzzle arrives.
            }
        }
        return false;
    }

    public BattleView join(String userId) {
        for (int attempt = 0; attempt < 3; attempt++) {
            try {
                return joinOnce(userId);
            } catch (RuntimeException exception) {
                if (!transientTransactionError(exception)) throw exception;
            }
        }
        throw conflict("Eşleşme aynı anda değişti. Tekrar dene.");
    }

    private boolean transientTransactionError(Throwable error) {
        for (Throwable cause = error; cause != null; cause = cause.getCause()) {
            if (cause instanceof MongoException mongoError
                    && mongoError.hasErrorLabel("TransientTransactionError")) {
                return true;
            }
        }
        return false;
    }

    private BattleView joinOnce(String userId) {
        BattleMatch existing = openFor(userId);
        if (existing != null && "WAITING".equals(existing.status())
                && existing.createdAt().isBefore(Instant.now().minus(WAIT_LIMIT))) {
            cancelWaiting(existing);
            existing = openFor(userId);
        }
        if (existing != null) return view(advanceExpired(existing), userId);

        try {
            chooseLevel(List.of(userId));
        } catch (NoFreshLevelException exception) {
            throw conflict("Senin için yeni Battle bölümü kalmadı.");
        }

        Instant now = Instant.now();
        Query waiting = Query.query(Criteria.where("status").is("WAITING")
                .and("open").is(true).and("players").ne(userId)
                .and("createdAt").gt(now.minus(WAIT_LIMIT)))
                .with(Sort.by(Sort.Direction.ASC, "createdAt")).limit(100);
        try {
            for (BattleMatch candidate : mongo.find(waiting, BattleMatch.class)) {
                try {
                    BattleMatch joined = transaction.execute(ignored -> {
                        BattleMatch claimed = mongo.findAndModify(Query.query(
                                        Criteria.where("_id").is(candidate.id())
                                                .and("status").is("WAITING")
                                                .and("open").is(true)
                                                .and("createdAt").gt(now.minus(WAIT_LIMIT))
                                                .and("players").ne(userId)),
                                new Update().addToSet("players", userId)
                                        .set("status", "ACTIVE")
                                        .set("turnSeat", ThreadLocalRandom.current().nextInt(2))
                                        .set("deadlineAt", now.plusSeconds(settings.turnSeconds()))
                                        .inc("version", 1),
                                FindAndModifyOptions.options().returnNew(true), BattleMatch.class);
                        if (claimed == null) return null;
                        BattleLevel.PoolEntry chosen = chooseLevel(claimed.players());
                        for (String player : claimed.players()) {
                            mongo.insert(new BattlePlayerHistory(UUID.randomUUID().toString(),
                                    player, chosen.puzzleHash(), chosen.shapeHash(),
                                    claimed.id(), now));
                        }
                        return mongo.findAndModify(Query.query(Criteria.where("_id").is(claimed.id())
                                        .and("version").is(claimed.version())),
                                new Update().set("puzzleHash", chosen.puzzleHash())
                                        .set("shapeHash", chosen.shapeHash())
                                        .set("level", chosen.level())
                                        .set("letters", chosen.level().start())
                                        .set("clues", chosen.clues()),
                                FindAndModifyOptions.options().returnNew(true), BattleMatch.class);
                    });
                    if (joined != null) {
                        events.changed(joined.players());
                        return view(joined, userId);
                    }
                } catch (NoFreshLevelException exception) {
                    // Another waiting player may still share a fresh puzzle.
                }
            }
            BattleMatch created = mongo.insert(new BattleMatch(
                    UUID.randomUUID().toString(), List.of(userId), "WAITING", true,
                    null, null, null, List.of(), List.of(0, 0), 0, 0, 0,
                    now, null, null, List.of(), null, null,
                    List.of(-1, -1), List.of(false, false), null,
                    null, null, null, List.of(0, 0), null, false, List.of()));
            events.changed(created.players());
            return view(created, userId);
        } catch (org.springframework.dao.DuplicateKeyException | com.mongodb.DuplicateKeyException exception) {
            BattleMatch open = openFor(userId);
            if (open != null) return view(advanceExpired(open), userId);
            throw conflict("Eşleşme aynı anda değişti. Tekrar dene.");
        }
    }

    private BattleLevel.PoolEntry chooseLevel(List<String> players) {
        List<BattlePlayerHistory> seen = mongo.find(Query.query(
                Criteria.where("userId").in(players)), BattlePlayerHistory.class);
        List<BattleLevel.PoolEntry> allLevels = pool.all();
        Map<String, BattleLevel.PoolEntry> byPuzzle = new HashMap<>();
        allLevels.forEach(entry -> byPuzzle.put(entry.puzzleHash(), entry));
        Set<String> usedPuzzles = new HashSet<>();
        Set<String> recentShapes = new HashSet<>();
        Set<String> recentWords = new HashSet<>();
        seen.stream().sorted(Comparator.comparing(BattlePlayerHistory::firstSeenAt).reversed())
                .limit(8).forEach(item -> {
                    recentShapes.add(item.shapeHash());
                    BattleLevel.PoolEntry previous = byPuzzle.get(item.puzzleHash());
                    if (previous != null) recentWords.addAll(levelWords(previous));
                });
        seen.forEach(item -> usedPuzzles.add(item.puzzleHash()));
        List<BattleLevel.PoolEntry> fresh = allLevels.stream()
                .filter(item -> !usedPuzzles.contains(item.puzzleHash())).toList();
        if (fresh.isEmpty()) throw new NoFreshLevelException();
        List<BattleLevel.PoolEntry> varied = fresh.stream()
                .filter(item -> !recentShapes.contains(item.shapeHash())).toList();
        List<BattleLevel.PoolEntry> choices = varied.isEmpty() ? fresh : varied;
        int smallestOverlap = choices.stream().mapToInt(item ->
                (int) levelWords(item).stream().filter(recentWords::contains).count())
                .min().orElse(0);
        List<BattleLevel.PoolEntry> leastRepeated = choices.stream().filter(item ->
                levelWords(item).stream().filter(recentWords::contains).count()
                        == smallestOverlap).toList();
        return leastRepeated.get(ThreadLocalRandom.current().nextInt(leastRepeated.size()));
    }

    private Set<String> levelWords(BattleLevel.PoolEntry entry) {
        Set<String> words = new HashSet<>();
        entry.level().words().forEach(word -> {
            StringBuilder text = new StringBuilder();
            word.cells().forEach(id -> text.append(entry.level().solution().get(id)));
            words.add(text.toString());
        });
        return words;
    }

    BattleMatch createDirectMatch(List<String> players, Instant now) {
        if (players.size() != 2 || players.get(0).equals(players.get(1))) {
            throw badRequest("İki farklı oyuncu gerekli.");
        }
        if (openFor(players.get(0)) != null || openFor(players.get(1)) != null) {
            throw conflict("Oyunculardan biri başka bir maçta veya rakip arıyor.");
        }
        BattleLevel.PoolEntry chosen;
        try {
            chosen = chooseLevel(players);
        } catch (NoFreshLevelException exception) {
            throw conflict("İki oyuncu için yeni Battle bölümü kalmadı.");
        }
        BattleMatch match = mongo.insert(new BattleMatch(UUID.randomUUID().toString(),
                players, "ACTIVE", true, chosen.puzzleHash(), chosen.shapeHash(),
                chosen.level(), chosen.level().start(), List.of(0, 0),
                ThreadLocalRandom.current().nextInt(2), 0, 0, now,
                now.plusSeconds(settings.turnSeconds()), null, List.of(), null, null,
                List.of(-1, -1), List.of(false, false), chosen.clues(),
                null, null, null, List.of(0, 0), null, false, List.of()));
        for (String player : players) {
            mongo.insert(new BattlePlayerHistory(UUID.randomUUID().toString(),
                    player, chosen.puzzleHash(), chosen.shapeHash(), match.id(), now));
        }
        return match;
    }

    BattleView viewFor(String matchId, String userId) {
        return view(requirePlayer(matchId, userId), userId);
    }

    public BattleView owl(String userId, String matchId, int wordId, int expectedVersion) {
        BattleMatch match = advanceExpired(requirePlayer(matchId, userId));
        if (match.version() != expectedVersion) throw conflict("Eski oyun durumu. Yenile.");
        if (!"ACTIVE".equals(match.status())) throw conflict("Maç aktif değil.");
        int seat = match.players().indexOf(userId);
        if (owlWordId(match, seat) >= 0) throw conflict("Baykuş jokerini kullandın.");
        if (wordId < 0 || wordId >= match.level().words().size()) {
            throw badRequest("Geçerli bir kelime seç.");
        }
        List<Integer> used = new ArrayList<>(List.of(owlWordId(match, 0), owlWordId(match, 1)));
        used.set(seat, wordId);
        BattleMatch saved = mongo.findAndModify(Query.query(Criteria.where("_id").is(matchId)
                        .and("version").is(match.version()).and("status").is("ACTIVE")),
                new Update().set("owlWordIds", used).inc("version", 1),
                FindAndModifyOptions.options().returnNew(true), BattleMatch.class);
        if (saved == null) throw conflict("Oyun durumu değişti. Yenile.");
        events.changed(saved.players());
        return view(saved, userId);
    }

    public BattleView letterJoker(String userId, String matchId, int target,
                                  int expectedVersion) {
        BattleMatch match = advanceExpired(requirePlayer(matchId, userId));
        if (match.version() != expectedVersion) throw conflict("Eski oyun durumu. Yenile.");
        if (!"ACTIVE".equals(match.status())) throw conflict("Maç aktif değil.");
        int seat = match.players().indexOf(userId);
        if (seat != match.turnSeat()) throw conflict("Sıra rakipte.");
        if (letterUsed(match, seat)) throw conflict("Harf jokerini kullandın.");
        Instant now = Instant.now();
        if (!now.isBefore(match.deadlineAt())) {
            advanceExpired(match);
            throw conflict("Tur süresi doldu.");
        }
        if (target < 0 || target >= match.letters().size()
                || match.letters().get(target).equals(match.level().solution().get(target))) {
            throw badRequest("Yanlış yerdeki bir harfi seç.");
        }
        int source = -1;
        for (int id = 0; id < match.letters().size(); id++) {
            if (GameRules.canSwap(match.level(), match.letters(), target, id)
                    && match.letters().get(id).equals(match.level().solution().get(target))) {
                if (source < 0) source = id;
                if (match.letters().get(target).equals(match.level().solution().get(id))) {
                    source = id;
                    break;
                }
            }
        }
        if (source < 0) throw conflict("Bu harf için uygun takas bulunamadı.");

        List<String> letters = GameRules.applySwap(match.letters(), target, source);
        BattleRules.Award award = BattleRules.score(match.level(), match.letters(), letters,
                seat, settings);
        List<Integer> scores = new ArrayList<>(match.scores());
        scores.set(seat, scores.get(seat) + award.points());
        BattleMatch.TurnEvent turnEvent = new BattleMatch.TurnEvent(match.turnsPlayed() + 1,
                seat, "LETTER_JOKER", award.points(), award.letters(),
                BattleRules.completedWords(match.level(), match.letters(), letters),
                award.speedBonus(), target, source, letters,
                GameRules.computeStates(match.level(), letters), scores);
        List<Boolean> used = new ArrayList<>(List.of(letterUsed(match, 0), letterUsed(match, 1)));
        used.set(seat, true);
        boolean finished = BattleRules.solved(match.level(), letters);
        BattleMatch saved = mongo.findAndModify(Query.query(Criteria.where("_id").is(matchId)
                        .and("version").is(match.version()).and("status").is("ACTIVE")
                        .and("deadlineAt").gt(now)),
                new Update().set("letters", letters).set("scores", scores)
                        .set("letterJokerUsed", used).set("lastAward", award)
                        .push("turnHistory").slice(-200).each(turnEvent)
                        .set("status", finished ? "FINISHED" : "ACTIVE")
                        .set("open", !finished)
                        .set("deadlineAt", finished ? null : match.deadlineAt())
                        .set("winnerSeat", finished ? BattleRules.winner(scores) : null)
                        .set("finishReason", finished ? "SOLVED" : null)
                        .inc("version", 1),
                FindAndModifyOptions.options().returnNew(true), BattleMatch.class);
        if (saved == null) throw conflict("Oyun durumu değişti veya süre doldu. Yenile.");
        events.changed(saved.players());
        return view(saved, userId);
    }

    private int owlWordId(BattleMatch match, int seat) {
        return match.owlWordIds() == null ? -1 : match.owlWordIds().get(seat);
    }

    private boolean letterUsed(BattleMatch match, int seat) {
        return match.letterJokerUsed() != null && match.letterJokerUsed().get(seat);
    }

    public BattleView move(String userId, String matchId, String moveId,
                           int expectedVersion, int from, int to) {
        if (moveId == null || !moveId.matches("[0-9a-fA-F-]{36}")) {
            throw badRequest("Geçerli bir moveId gerekli.");
        }
        BattleMatch match = requirePlayer(matchId, userId);
        if (alreadyUsed(match, moveId)) return view(match, userId);
        match = advanceExpired(match);
        if (match.version() != expectedVersion) throw conflict("Eski oyun durumu. Yenile.");
        if (!"ACTIVE".equals(match.status())) throw conflict("Maç aktif değil.");
        int seat = match.players().indexOf(userId);
        if (seat != match.turnSeat()) throw conflict("Sıra rakipte.");
        Instant now = Instant.now();
        if (!now.isBefore(match.deadlineAt())) {
            advanceExpired(match);
            throw conflict("Tur süresi doldu.");
        }
        if (!GameRules.canSwap(match.level(), match.letters(), from, to)) {
            throw badRequest("Bu iki harf takas edilemez.");
        }

        List<String> letters = GameRules.applySwap(match.letters(), from, to);
        BattleRules.Award award = BattleRules.score(match.level(), match.letters(), letters, seat,
                settings, match.deadlineAt(), now, userId.startsWith("bot:"));
        List<Integer> scores = new ArrayList<>(match.scores());
        scores.set(seat, scores.get(seat) + award.points());
        BattleMatch.TurnEvent turnEvent = new BattleMatch.TurnEvent(match.turnsPlayed() + 1,
                seat, "MOVE", award.points(), award.letters(),
                BattleRules.completedWords(match.level(), match.letters(), letters),
                award.speedBonus(), from, to, letters,
                GameRules.computeStates(match.level(), letters), scores);
        int turnsPlayed = match.turnsPlayed() + 1;
        boolean finished = BattleRules.solved(match.level(), letters);
        boolean bonusTurn = !finished && award.letters() > 0
                && !Boolean.TRUE.equals(match.bonusTurn());
        List<Integer> timeoutStreaks = new ArrayList<>(timeoutStreaks(match));
        timeoutStreaks.set(seat, 0);
        Query guard = Query.query(Criteria.where("_id").is(matchId)
                .and("version").is(match.version())
                .and("status").is("ACTIVE")
                .and("deadlineAt").gt(now));
        Update update = new Update().set("letters", letters).set("scores", scores)
                .set("lastAward", award).set("lastMoveId", moveId)
                .push("usedMoveIds").slice(-100).each(moveId)
                .push("turnHistory").slice(-200).each(turnEvent)
                .set("timeoutStreaks", timeoutStreaks)
                .set("turnsPlayed", turnsPlayed)
                .set("turnSeat", bonusTurn ? seat : 1 - seat)
                .set("bonusTurn", bonusTurn)
                .set("deadlineAt", finished ? null : now.plusSeconds(settings.turnSeconds()))
                .set("status", finished ? "FINISHED" : "ACTIVE")
                .set("open", !finished)
                .set("winnerSeat", finished ? BattleRules.winner(scores) : null)
                .set("finishReason", finished ? "SOLVED" : null)
                .inc("version", 1);
        BattleMatch saved = mongo.findAndModify(guard, update,
                FindAndModifyOptions.options().returnNew(true), BattleMatch.class);
        if (saved == null) {
            BattleMatch latest = requirePlayer(matchId, userId);
            if (alreadyUsed(latest, moveId)) return view(latest, userId);
            throw conflict("Hamle yarışa girdi veya süre doldu. Yenile.");
        }
        events.changed(saved.players());
        return view(saved, userId);
    }

    private boolean alreadyUsed(BattleMatch match, String moveId) {
        return moveId.equals(match.lastMoveId())
                || match.usedMoveIds() != null && match.usedMoveIds().contains(moveId);
    }

    private List<Integer> timeoutStreaks(BattleMatch match) {
        return match.timeoutStreaks() == null || match.timeoutStreaks().size() != 2
                ? List.of(0, 0) : match.timeoutStreaks();
    }

    public BattleView resign(String userId, String matchId) {
        BattleMatch match = advanceExpired(requirePlayer(matchId, userId));
        int seat = match.players().indexOf(userId);
        if ("FINISHED".equals(match.status()) && "RESIGNED".equals(match.finishReason())
                && Integer.valueOf(seat).equals(match.forfeitedSeat())) {
            return view(match, userId);
        }
        if (!"ACTIVE".equals(match.status())) throw conflict("Maç aktif değil.");
        BattleMatch saved = mongo.findAndModify(Query.query(Criteria.where("_id").is(matchId)
                        .and("status").is("ACTIVE").and("version").is(match.version())),
                new Update().set("status", "FINISHED").set("open", false)
                        .set("deadlineAt", null).set("winnerSeat", 1 - seat)
                        .set("forfeitedSeat", seat).set("finishReason", "RESIGNED")
                        .unset("lastAward")
                        .inc("version", 1),
                FindAndModifyOptions.options().returnNew(true), BattleMatch.class);
        if (saved == null) throw conflict("Oyun durumu değişti. Yenile.");
        events.changed(saved.players());
        return view(saved, userId);
    }

    public void cancelWaiting(String userId) {
        BattleMatch waiting = openFor(userId);
        if (waiting != null && "WAITING".equals(waiting.status())) cancelWaiting(waiting);
    }

    private boolean cancelWaiting(BattleMatch waiting) {
        BattleMatch saved = mongo.findAndModify(Query.query(Criteria.where("_id").is(waiting.id())
                        .and("status").is("WAITING").and("open").is(true)
                        .and("version").is(waiting.version())),
                new Update().set("status", "CANCELLED").set("open", false)
                        .inc("version", 1),
                FindAndModifyOptions.options().returnNew(true), BattleMatch.class);
        if (saved != null) events.changed(saved.players());
        return saved != null;
    }

    @Scheduled(fixedDelay = 1000)
    public void expireTurns() {
        Instant now = Instant.now();
        List<BattleMatch> botTurns = mongo.find(Query.query(Criteria.where("status").is("ACTIVE")
                .and("players.1").regex("^bot:").and("turnSeat").is(1)
                .and("deadlineAt").gt(now.plusSeconds(1))
                .lte(now.plusSeconds(settings.turnSeconds() - 2))).limit(100),
                BattleMatch.class);
        for (BattleMatch match : botTurns) playBotTurn(match);
        List<BattleMatch> botCandidates = mongo.find(Query.query(Criteria.where("status").is("WAITING")
                .and("open").is(true).and("createdAt").lte(now.minus(BOT_WAIT)))
                .with(Sort.by(Sort.Direction.ASC, "createdAt")).limit(100), BattleMatch.class);
        for (BattleMatch match : botCandidates) startBotMatch(match);
        List<BattleMatch> disconnected = mongo.find(Query.query(Criteria.where("status")
                .is("ACTIVE")).addCriteria(new Criteria().orOperator(
                        Criteria.where("disconnect0Until").lte(now),
                        Criteria.where("disconnect1Until").lte(now))).limit(100),
                BattleMatch.class);
        for (BattleMatch match : disconnected) forfeitExpired(match);
        List<BattleMatch> expired = mongo.find(Query.query(Criteria.where("status").is("ACTIVE")
                .and("deadlineAt").lte(Instant.now())).limit(100), BattleMatch.class);
        for (BattleMatch match : expired) advanceExpired(match);
        List<BattleMatch> waiting = mongo.find(Query.query(Criteria.where("status").is("WAITING")
                .and("createdAt").lte(Instant.now().minus(WAIT_LIMIT))).limit(100), BattleMatch.class);
        for (BattleMatch match : waiting) cancelWaiting(match);
    }

    private String botId(String matchId) {
        return "bot:" + matchId;
    }

    private void startBotMatch(BattleMatch waiting) {
        if (waiting.players().size() != 1) return;
        Instant now = Instant.now();
        try {
            BattleMatch started = transaction.execute(ignored -> {
                BattleLevel.PoolEntry chosen = chooseLevel(waiting.players());
                BattleMatch claimed = mongo.findAndModify(Query.query(Criteria.where("_id")
                                .is(waiting.id()).and("status").is("WAITING")
                                .and("open").is(true).and("version").is(waiting.version())
                                .and("createdAt").lte(now.minus(BOT_WAIT))),
                        new Update().set("players", List.of(waiting.players().get(0), botId(waiting.id())))
                                .set("status", "ACTIVE")
                                .set("turnSeat", ThreadLocalRandom.current().nextInt(2))
                                .set("deadlineAt", now.plusSeconds(settings.turnSeconds()))
                                .set("puzzleHash", chosen.puzzleHash())
                                .set("shapeHash", chosen.shapeHash())
                                .set("level", chosen.level())
                                .set("letters", chosen.level().start())
                                .set("clues", chosen.clues())
                                .inc("version", 1),
                        FindAndModifyOptions.options().returnNew(true), BattleMatch.class);
                if (claimed != null) {
                    mongo.insert(new BattlePlayerHistory(UUID.randomUUID().toString(),
                            waiting.players().get(0), chosen.puzzleHash(), chosen.shapeHash(),
                            claimed.id(), now));
                }
                return claimed;
            });
            if (started != null) events.changed(started.players());
        } catch (NoFreshLevelException ignored) {
            // The waiting player's pool has no available puzzle.
        } catch (RuntimeException exception) {
            if (!transientTransactionError(exception)) throw exception;
        }
    }

    private void playBotTurn(BattleMatch match) {
        if (match.players().size() != 2 || !botId(match.id()).equals(match.players().get(1))) return;
        List<int[]> moves = new ArrayList<>();
        List<int[]> scoring = new ArrayList<>();
        for (int from = 0; from < match.letters().size(); from++) {
            for (int to = from + 1; to < match.letters().size(); to++) {
                if (!GameRules.canSwap(match.level(), match.letters(), from, to)) continue;
                int[] pair = {from, to};
                moves.add(pair);
                if (BattleRules.score(match.level(), match.letters(),
                        GameRules.applySwap(match.letters(), from, to), 1, settings).points() > 0) {
                    scoring.add(pair);
                }
            }
        }
        if (moves.isEmpty()) return;
        List<int[]> choices = !scoring.isEmpty() && ThreadLocalRandom.current().nextInt(3) != 0
                ? scoring : moves;
        int[] chosen = choices.get(ThreadLocalRandom.current().nextInt(choices.size()));
        try {
            move(botId(match.id()), match.id(), UUID.randomUUID().toString(),
                    match.version(), chosen[0], chosen[1]);
        } catch (ResponseStatusException ignored) {
            // A human move or deadline may have changed the match during selection.
        }
    }

    private BattleMatch advanceExpired(BattleMatch match) {
        for (int attempts = 0; attempts < MAX_EXPIRED_TURNS_PER_READ; attempts++) {
            match = forfeitExpired(match);
            if (!"ACTIVE".equals(match.status()) || match.deadlineAt() == null
                    || Instant.now().isBefore(match.deadlineAt())) return match;
            int turnsPlayed = match.turnsPlayed() + 1;
            int timedOutSeat = match.turnSeat();
            List<Integer> timeoutStreaks = new ArrayList<>(timeoutStreaks(match));
            timeoutStreaks.set(timedOutSeat, timeoutStreaks.get(timedOutSeat) + 1);
            BattleRules.Award award = new BattleRules.Award(timedOutSeat, 0, 0, 0, true, 0);
            BattleMatch.TurnEvent turnEvent = new BattleMatch.TurnEvent(turnsPlayed,
                    timedOutSeat, "TIMEOUT", 0, 0, List.of(), 0, null, null,
                    match.letters(), GameRules.computeStates(match.level(), match.letters()),
                    match.scores());
            BattleMatch saved = mongo.findAndModify(
                    Query.query(Criteria.where("_id").is(match.id())
                            .and("version").is(match.version())
                            .and("status").is("ACTIVE")
                            .and("deadlineAt").lte(Instant.now())),
                    new Update().set("lastAward", award)
                            .push("turnHistory").slice(-200).each(turnEvent)
                            .set("turnSeat", 1 - match.turnSeat())
                            .set("bonusTurn", false)
                            .set("turnsPlayed", turnsPlayed)
                            .set("timeoutStreaks", timeoutStreaks)
                            .set("deadlineAt", match.deadlineAt()
                                    .plusSeconds(settings.turnSeconds()))
                            .inc("version", 1),
                    FindAndModifyOptions.options().returnNew(true), BattleMatch.class);
            if (saved == null) {
                match = mongo.findById(match.id(), BattleMatch.class);
                if (match == null) throw conflict("Maç bulunamadı.");
            } else {
                match = saved;
                events.changed(saved.players());
            }
        }
        return match;
    }

    public void disconnected(String userId) {
        BattleMatch match = openFor(userId);
        if (match == null || !"ACTIVE".equals(match.status())) return;
        int seat = match.players().indexOf(userId);
        if (disconnectUntil(match, seat) != null) return;
        BattleMatch saved = mongo.findAndModify(Query.query(Criteria.where("_id")
                        .is(match.id()).and("status").is("ACTIVE")
                        .and("players").is(userId)),
                new Update().set(disconnectField(seat), Instant.now().plusSeconds(20)),
                FindAndModifyOptions.options().returnNew(true), BattleMatch.class);
        if (saved != null) events.changed(saved.players());
    }

    public void reconnected(String userId) {
        BattleMatch match = openFor(userId);
        if (match == null || !"ACTIVE".equals(match.status())) return;
        int seat = match.players().indexOf(userId);
        Instant deadline = disconnectUntil(match, seat);
        if (deadline == null) return;
        if (!Instant.now().isBefore(deadline)) {
            forfeitExpired(match);
            return;
        }
        BattleMatch saved = mongo.findAndModify(Query.query(Criteria.where("_id")
                        .is(match.id()).and("status").is("ACTIVE")
                        .and(disconnectField(seat)).ne(null)),
                new Update().unset(disconnectField(seat)),
                FindAndModifyOptions.options().returnNew(true), BattleMatch.class);
        if (saved != null) events.changed(saved.players());
    }

    private BattleMatch forfeitExpired(BattleMatch match) {
        if (!"ACTIVE".equals(match.status())) return match;
        Instant now = Instant.now();
        boolean firstExpired = match.disconnect0Until() != null
                && !now.isBefore(match.disconnect0Until());
        boolean secondExpired = match.disconnect1Until() != null
                && !now.isBefore(match.disconnect1Until());
        int seat = firstExpired && secondExpired
                ? match.disconnect0Until().isAfter(match.disconnect1Until()) ? 1 : 0
                : firstExpired ? 0 : secondExpired ? 1 : -1;
        if (seat < 0) return match;
        BattleMatch saved = mongo.findAndModify(Query.query(Criteria.where("_id")
                        .is(match.id()).and("status").is("ACTIVE")
                        .and(disconnectField(seat)).lte(now)),
                new Update().set("status", "FINISHED").set("open", false)
                        .set("deadlineAt", null).set("winnerSeat", 1 - seat)
                        .set("forfeitedSeat", seat).set("finishReason", "DISCONNECTED")
                        .inc("version", 1),
                FindAndModifyOptions.options().returnNew(true), BattleMatch.class);
        if (saved != null) {
            events.changed(saved.players());
            return saved;
        }
        BattleMatch latest = mongo.findById(match.id(), BattleMatch.class);
        return latest == null ? match : latest;
    }

    private String disconnectField(int seat) {
        return seat == 0 ? "disconnect0Until" : "disconnect1Until";
    }

    private Instant disconnectUntil(BattleMatch match, int seat) {
        return seat == 0 ? match.disconnect0Until() : match.disconnect1Until();
    }

    private BattleMatch openFor(String userId) {
        return mongo.findOne(Query.query(Criteria.where("open").is(true)
                .and("players").is(userId)), BattleMatch.class);
    }

    private BattleMatch requirePlayer(String matchId, String userId) {
        BattleMatch match = mongo.findById(matchId, BattleMatch.class);
        if (match == null || !match.players().contains(userId)) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Maç bulunamadı.");
        }
        return match;
    }

    private BattleView view(BattleMatch match, String userId) {
        boolean active = !"WAITING".equals(match.status())
                && !"CANCELLED".equals(match.status());
        String opponentUsername = null;
        if (match.players().size() == 2) {
            String opponent = match.players().get(1 - match.players().indexOf(userId));
            if (opponent.equals(botId(match.id()))) {
                opponentUsername = "Orbit Bot";
            } else {
                BattleProfile profile = mongo.findById(opponent, BattleProfile.class);
                if (profile != null) opponentUsername = profile.username();
            }
        }
        int seat = match.players().indexOf(userId);
        int hintedWord = active ? owlWordId(match, seat) : -1;
        BattleView.OwlHint hint = hintedWord < 0 ? null : new BattleView.OwlHint(
                hintedWord, match.clues() == null
                        ? BattleClues.forWord(match.level(), match.level().words().get(hintedWord))
                        : match.clues().get(hintedWord));
        return new BattleView(match.id(), match.createdAt(), match.status(),
                seat,
                opponentUsername,
                match.turnSeat(), match.version(), match.turnsPlayed(),
                match.deadlineAt(), Instant.now(), match.scores(),
                active ? match.letters() : List.of(),
                active ? GameRules.computeStates(match.level(), match.letters()) : List.of(),
                active ? new BattleView.Board(match.level().cols(), match.level().rows(),
                        match.level().cells(), match.level().words()) : null,
                match.lastAward(), match.winnerSeat(), active && hintedWord < 0,
                active && !letterUsed(match, seat), hint,
                disconnectUntil(match, seat), disconnectUntil(match, 1 - seat),
                match.forfeitedSeat(), match.finishReason(),
                Boolean.TRUE.equals(match.bonusTurn()),
                "FINISHED".equals(match.status()) && match.turnHistory() != null
                        ? match.turnHistory() : List.of());
    }

    private ResponseStatusException conflict(String message) {
        return new ResponseStatusException(HttpStatus.CONFLICT, message);
    }

    private ResponseStatusException badRequest(String message) {
        return new ResponseStatusException(HttpStatus.BAD_REQUEST, message);
    }

    private static final class NoFreshLevelException extends RuntimeException {
    }
}
