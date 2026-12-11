package com.bundle.orbit.battle;

import com.bundle.orbit.game.GameRules;
import com.bundle.orbit.level.LevelPayload;
import com.mongodb.client.model.IndexOptions;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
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
import org.springframework.http.HttpStatus;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;

@Service
@ConditionalOnProperty(name = "orbit.battle.enabled", havingValue = "true")
public class BattleService {
    private static final Duration WAIT_LIMIT = Duration.ofMinutes(2);
    private final MongoTemplate mongo;
    private final LevelPayload level;
    private final BattleEvents events;
    private final BattleSettings settings;

    public BattleService(MongoTemplate mongo, BattleLevel battleLevel,
                         BattleEvents events, BattleSettings settings) {
        this.mongo = mongo;
        this.level = battleLevel.get();
        this.events = events;
        this.settings = settings;
    }

    @EventListener(ApplicationReadyEvent.class)
    public void ensureIndexes() {
        var matches = mongo.getCollection("battle-matches");
        matches.createIndex(new Document("players", 1),
                new IndexOptions().name("battle_open_player_unique").unique(true)
                        .partialFilterExpression(new Document("open", true)));
        matches.createIndex(new Document("status", 1).append("createdAt", 1),
                new IndexOptions().name("battle_status_created"));
    }

    public BattleView current(String userId) {
        BattleMatch match = openFor(userId);
        if (match == null) {
            match = mongo.findOne(Query.query(Criteria.where("players").is(userId))
                    .with(Sort.by(Sort.Direction.DESC, "createdAt")), BattleMatch.class);
        }
        return match == null ? null : view(advanceExpired(match), userId);
    }

    public BattleView join(String userId) {
        BattleMatch existing = openFor(userId);
        if (existing != null && "WAITING".equals(existing.status())
                && existing.createdAt().isBefore(Instant.now().minus(WAIT_LIMIT))) {
            cancelWaiting(userId);
            existing = openFor(userId);
        }
        if (existing != null) return view(advanceExpired(existing), userId);

        Instant now = Instant.now();
        Query waiting = Query.query(Criteria.where("status").is("WAITING")
                .and("open").is(true).and("players").ne(userId)
                .and("createdAt").gt(now.minus(WAIT_LIMIT)))
                .with(Sort.by(Sort.Direction.ASC, "createdAt"));
        int first = ThreadLocalRandom.current().nextInt(2);
        try {
            BattleMatch joined = mongo.findAndModify(waiting,
                    new Update().addToSet("players", userId)
                            .set("status", "ACTIVE").set("turnSeat", first)
                            .set("deadlineAt", now.plusSeconds(settings.turnSeconds()))
                            .inc("version", 1),
                    FindAndModifyOptions.options().returnNew(true), BattleMatch.class);
            if (joined != null) {
                events.changed(joined.players());
                return view(joined, userId);
            }
            BattleMatch created = mongo.insert(new BattleMatch(
                    UUID.randomUUID().toString(), List.of(userId), "WAITING", true,
                    level.start(), List.of(0, 0), 0, 0, 0,
                    now, null, null, null, null));
            events.changed(created.players());
            return view(created, userId);
        } catch (org.springframework.dao.DuplicateKeyException | com.mongodb.DuplicateKeyException exception) {
            BattleMatch open = openFor(userId);
            if (open != null) return view(advanceExpired(open), userId);
            throw conflict("Eşleşme aynı anda değişti. Tekrar dene.");
        }
    }

    public BattleView move(String userId, String matchId, String moveId,
                           int expectedVersion, int from, int to) {
        if (moveId == null || !moveId.matches("[0-9a-fA-F-]{36}")) {
            throw badRequest("Geçerli bir moveId gerekli.");
        }
        BattleMatch match = requirePlayer(matchId, userId);
        if (moveId.equals(match.lastMoveId())) return view(match, userId);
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
        if (!GameRules.canSwap(level, match.letters(), from, to)) {
            throw badRequest("Bu iki harf takas edilemez.");
        }

        List<String> letters = GameRules.applySwap(match.letters(), from, to);
        BattleRules.Award award = BattleRules.score(level, match.letters(), letters, seat,
                settings);
        List<Integer> scores = new ArrayList<>(match.scores());
        scores.set(seat, scores.get(seat) + award.points());
        int turnsPlayed = match.turnsPlayed() + 1;
        boolean finished = BattleRules.solved(level, letters)
                || turnsPlayed >= settings.maxTurns();
        Query guard = Query.query(Criteria.where("_id").is(matchId)
                .and("version").is(match.version())
                .and("status").is("ACTIVE")
                .and("deadlineAt").gt(now));
        Update update = new Update().set("letters", letters).set("scores", scores)
                .set("lastAward", award).set("lastMoveId", moveId)
                .set("turnsPlayed", turnsPlayed)
                .set("turnSeat", 1 - seat)
                .set("deadlineAt", finished ? null : now.plusSeconds(settings.turnSeconds()))
                .set("status", finished ? "FINISHED" : "ACTIVE")
                .set("open", !finished)
                .set("winnerSeat", finished ? BattleRules.winner(scores) : null)
                .inc("version", 1);
        BattleMatch saved = mongo.findAndModify(guard, update,
                FindAndModifyOptions.options().returnNew(true), BattleMatch.class);
        if (saved == null) {
            BattleMatch latest = requirePlayer(matchId, userId);
            if (moveId.equals(latest.lastMoveId())) return view(latest, userId);
            throw conflict("Hamle yarışa girdi veya süre doldu. Yenile.");
        }
        events.changed(saved.players());
        return view(saved, userId);
    }

    public void cancelWaiting(String userId) {
        BattleMatch waiting = openFor(userId);
        if (waiting == null || !"WAITING".equals(waiting.status())) return;
        BattleMatch saved = mongo.findAndModify(Query.query(Criteria.where("_id").is(waiting.id())
                        .and("status").is("WAITING").and("version").is(waiting.version())),
                new Update().set("status", "CANCELLED").set("open", false)
                        .inc("version", 1),
                FindAndModifyOptions.options().returnNew(true), BattleMatch.class);
        if (saved != null) events.changed(saved.players());
    }

    @Scheduled(fixedDelay = 1000)
    public void expireTurns() {
        List<BattleMatch> expired = mongo.find(Query.query(Criteria.where("status").is("ACTIVE")
                .and("deadlineAt").lte(Instant.now())).limit(100), BattleMatch.class);
        for (BattleMatch match : expired) advanceExpired(match);
        List<BattleMatch> waiting = mongo.find(Query.query(Criteria.where("status").is("WAITING")
                .and("createdAt").lte(Instant.now().minus(WAIT_LIMIT))).limit(100), BattleMatch.class);
        for (BattleMatch match : waiting) cancelWaiting(match.players().get(0));
    }

    private BattleMatch advanceExpired(BattleMatch match) {
        for (int attempts = 0; attempts < settings.maxTurns(); attempts++) {
            if (!"ACTIVE".equals(match.status()) || match.deadlineAt() == null
                    || Instant.now().isBefore(match.deadlineAt())) return match;
            int turnsPlayed = match.turnsPlayed() + 1;
            boolean finished = turnsPlayed >= settings.maxTurns();
            BattleRules.Award award = new BattleRules.Award(match.turnSeat(), 0, 0, 0, true);
            BattleMatch saved = mongo.findAndModify(
                    Query.query(Criteria.where("_id").is(match.id())
                            .and("version").is(match.version())
                            .and("status").is("ACTIVE")
                            .and("deadlineAt").lte(Instant.now())),
                    new Update().set("lastAward", award)
                            .set("turnSeat", 1 - match.turnSeat())
                            .set("turnsPlayed", turnsPlayed)
                            .set("deadlineAt", finished ? null
                                    : match.deadlineAt().plusSeconds(settings.turnSeconds()))
                            .set("status", finished ? "FINISHED" : "ACTIVE")
                            .set("open", !finished)
                            .set("winnerSeat", finished ? BattleRules.winner(match.scores()) : null)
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
        return new BattleView(match.id(), match.status(), match.players().indexOf(userId),
                match.turnSeat(), match.version(), match.turnsPlayed(), settings.maxTurns(),
                match.deadlineAt(), match.scores(), active ? match.letters() : List.of(),
                active ? GameRules.computeStates(level, match.letters()) : List.of(),
                active ? new BattleView.Board(level.cols(), level.rows(), level.cells(), level.words()) : null,
                match.lastAward(), match.winnerSeat());
    }

    private ResponseStatusException conflict(String message) {
        return new ResponseStatusException(HttpStatus.CONFLICT, message);
    }

    private ResponseStatusException badRequest(String message) {
        return new ResponseStatusException(HttpStatus.BAD_REQUEST, message);
    }
}
