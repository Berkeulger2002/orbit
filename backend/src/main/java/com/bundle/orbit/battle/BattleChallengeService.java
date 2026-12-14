package com.bundle.orbit.battle;

import com.mongodb.MongoException;
import com.mongodb.client.model.IndexOptions;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Locale;
import java.util.UUID;
import org.bson.Document;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.data.annotation.Id;
import org.springframework.data.domain.Sort;
import org.springframework.data.mongodb.MongoTransactionManager;
import org.springframework.data.mongodb.core.FindAndModifyOptions;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.query.Criteria;
import org.springframework.data.mongodb.core.query.Query;
import org.springframework.data.mongodb.core.query.Update;
import org.springframework.http.HttpStatus;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.server.ResponseStatusException;

@Service
@ConditionalOnProperty(name = "orbit.battle.enabled", havingValue = "true")
public class BattleChallengeService {
    private static final Duration INVITE_LIFETIME = Duration.ofMinutes(5);
    private static final Locale TURKISH = Locale.forLanguageTag("tr-TR");
    private final MongoTemplate mongo;
    private final BattleService battle;
    private final BattleEvents events;
    private final TransactionTemplate transaction;

    public BattleChallengeService(MongoTemplate mongo, BattleService battle,
            BattleEvents events, MongoTransactionManager transactionManager) {
        this.mongo = mongo;
        this.battle = battle;
        this.events = events;
        this.transaction = new TransactionTemplate(transactionManager);
    }

    @EventListener(ApplicationReadyEvent.class)
    public void ensureIndexes() {
        mongo.getCollection("battle-profiles").createIndex(new Document("username", 1),
                new IndexOptions().name("battle_username_unique").unique(true));
        var invites = mongo.getCollection("battle-invites");
        invites.createIndex(new Document("fromUserId", 1),
                new IndexOptions().name("battle_pending_sender_unique").unique(true)
                        .partialFilterExpression(new Document("status", "PENDING")));
        invites.createIndex(new Document("toUserId", 1).append("status", 1)
                .append("expiresAt", 1), new IndexOptions().name("battle_incoming"));
    }

    public NameView setUsername(String userId, String input) {
        String username = normalize(input);
        try {
            mongo.save(new BattleProfile(userId, username, Instant.now()));
        } catch (org.springframework.dao.DuplicateKeyException
                | com.mongodb.DuplicateKeyException exception) {
            throw conflict("Bu kullanıcı adı alınmış.");
        }
        return new NameView(username);
    }

    public LobbyView lobby(String userId) {
        Instant now = Instant.now();
        BattleProfile profile = mongo.findById(userId, BattleProfile.class);
        List<InviteView> incoming = mongo.find(Query.query(Criteria.where("toUserId")
                .is(userId).and("status").is("PENDING").and("expiresAt").gt(now))
                .with(Sort.by(Sort.Direction.DESC, "createdAt")).limit(20),
                BattleInvite.class).stream().map(this::view).toList();
        List<InviteView> outgoing = mongo.find(Query.query(Criteria.where("fromUserId")
                .is(userId).and("status").is("PENDING").and("expiresAt").gt(now))
                .with(Sort.by(Sort.Direction.DESC, "createdAt")).limit(1),
                BattleInvite.class).stream().map(this::view).toList();
        return new LobbyView(profile == null ? null : profile.username(), incoming, outgoing);
    }

    public InviteView invite(String userId, String opponentName) {
        BattleProfile sender = requireProfile(userId);
        BattleProfile opponent = mongo.findOne(Query.query(Criteria.where("username")
                .is(normalize(opponentName))), BattleProfile.class);
        if (opponent == null) throw new ResponseStatusException(HttpStatus.NOT_FOUND,
                "Bu kullanıcı adı bulunamadı.");
        return createInvite(userId, opponent.userId(), sender.username(),
                opponent.username(), null);
    }

    public RematchView rematch(String userId, String matchId) {
        BattleMatch previous = mongo.findById(matchId, BattleMatch.class);
        if (previous == null || !previous.players().contains(userId)) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Maç bulunamadı.");
        }
        if (!"FINISHED".equals(previous.status())) throw conflict("Rövanş için maç bitmeli.");
        String opponent = previous.players().get(1 - previous.players().indexOf(userId));
        BattleInvite incoming = mongo.findOne(Query.query(Criteria.where("fromUserId")
                .is(opponent).and("toUserId").is(userId).and("rematchOf").is(matchId)
                .and("status").is("PENDING").and("expiresAt").gt(Instant.now())),
                BattleInvite.class);
        if (incoming != null) {
            return new RematchView(null, accept(userId, incoming.id()));
        }
        BattleProfile sender = mongo.findById(userId, BattleProfile.class);
        BattleProfile target = mongo.findById(opponent, BattleProfile.class);
        return new RematchView(createInvite(userId, opponent,
                sender == null ? "Oyuncu" : sender.username(),
                target == null ? "Oyuncu" : target.username(), matchId), null);
    }

    private InviteView createInvite(String from, String to, String fromName,
            String toName, String rematchOf) {
        if (from.equals(to)) throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                "Kendine maç daveti gönderemezsin.");
        if (mongo.exists(Query.query(Criteria.where("open").is(true)
                .and("players").is(from)), BattleMatch.class)) {
            throw conflict("Önce mevcut maçını veya rakip aramanı bitir.");
        }
        expireOwnInvites(from);
        BattleInvite existing = mongo.findOne(Query.query(Criteria.where("fromUserId")
                .is(from).and("status").is("PENDING")), BattleInvite.class);
        if (existing != null) {
            if (existing.toUserId().equals(to)
                    && java.util.Objects.equals(existing.rematchOf(), rematchOf)) {
                return view(existing);
            }
            throw conflict("Önce bekleyen maç isteğini iptal et.");
        }
        Instant now = Instant.now();
        BattleInvite invite = new BattleInvite(UUID.randomUUID().toString(), from, to,
                fromName, toName, "PENDING", rematchOf, now,
                now.plus(INVITE_LIFETIME), null);
        try {
            mongo.insert(invite);
        } catch (org.springframework.dao.DuplicateKeyException
                | com.mongodb.DuplicateKeyException exception) {
            throw conflict("Bekleyen başka bir maç isteğin var.");
        }
        events.changed(List.of(from, to));
        return view(invite);
    }

    public BattleView accept(String userId, String inviteId) {
        for (int attempt = 0; attempt < 3; attempt++) {
            try {
                return acceptOnce(userId, inviteId);
            } catch (RuntimeException exception) {
                BattleInvite latest = mongo.findById(inviteId, BattleInvite.class);
                if (latest != null && latest.toUserId().equals(userId)
                        && "ACCEPTED".equals(latest.status()) && latest.matchId() != null) {
                    return battle.viewFor(latest.matchId(), userId);
                }
                if (!transientTransactionError(exception)) throw exception;
            }
        }
        throw conflict("Maç isteği aynı anda değişti. Tekrar dene.");
    }

    private BattleView acceptOnce(String userId, String inviteId) {
        BattleInvite invite = requireInvite(inviteId);
        if (!invite.toUserId().equals(userId)) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Bu davet sana ait değil.");
        }
        if ("ACCEPTED".equals(invite.status()) && invite.matchId() != null) {
            return battle.viewFor(invite.matchId(), userId);
        }
        Instant now = Instant.now();
        if (!"PENDING".equals(invite.status()) || !invite.expiresAt().isAfter(now)) {
            throw conflict("Maç isteğinin süresi doldu veya yanıtlandı.");
        }
        BattleMatch match;
        try {
            match = transaction.execute(ignored -> {
                BattleInvite claimed = mongo.findAndModify(Query.query(Criteria.where("_id")
                                .is(inviteId).and("toUserId").is(userId)
                                .and("status").is("PENDING").and("expiresAt").gt(now)),
                        new Update().set("status", "ACCEPTED"),
                        FindAndModifyOptions.options().returnNew(true), BattleInvite.class);
                if (claimed == null) throw conflict("Maç isteği zaten yanıtlandı.");
                BattleMatch created = battle.createDirectMatch(
                        List.of(claimed.fromUserId(), claimed.toUserId()), now);
                mongo.updateFirst(Query.query(Criteria.where("_id").is(inviteId)),
                        new Update().set("matchId", created.id()), BattleInvite.class);
                Criteria involved = new Criteria().orOperator(
                        Criteria.where("fromUserId").in(created.players()),
                        Criteria.where("toUserId").in(created.players()));
                mongo.updateMulti(Query.query(Criteria.where("status").is("PENDING")
                                .andOperator(involved)),
                        new Update().set("status", "CANCELLED"), BattleInvite.class);
                return created;
            });
        } catch (org.springframework.dao.DuplicateKeyException
                | com.mongodb.DuplicateKeyException exception) {
            throw conflict("Oyunculardan biri başka bir maça girdi. Yenile.");
        }
        events.changed(match.players());
        return battle.viewFor(match.id(), userId);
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

    public void decline(String userId, String inviteId) {
        changeStatus(inviteId, "toUserId", userId, "DECLINED");
    }

    public void cancel(String userId, String inviteId) {
        changeStatus(inviteId, "fromUserId", userId, "CANCELLED");
    }

    private void changeStatus(String inviteId, String ownerField, String userId,
            String status) {
        BattleInvite updated = mongo.findAndModify(Query.query(Criteria.where("_id")
                        .is(inviteId).and(ownerField).is(userId).and("status").is("PENDING")),
                new Update().set("status", status),
                FindAndModifyOptions.options().returnNew(true), BattleInvite.class);
        if (updated == null) throw conflict("Bekleyen maç isteği bulunamadı.");
        events.changed(List.of(updated.fromUserId(), updated.toUserId()));
    }

    @Scheduled(fixedDelay = 5000)
    public void expireInvites() {
        List<BattleInvite> expired = mongo.find(Query.query(Criteria.where("status")
                .is("PENDING").and("expiresAt").lte(Instant.now())).limit(100),
                BattleInvite.class);
        for (BattleInvite invite : expired) {
            if (expire(invite) != null) {
                events.changed(List.of(invite.fromUserId(), invite.toUserId()));
            }
        }
    }

    private void expireOwnInvites(String userId) {
        List<BattleInvite> expired = mongo.find(Query.query(Criteria.where("fromUserId")
                .is(userId).and("status").is("PENDING")
                .and("expiresAt").lte(Instant.now())), BattleInvite.class);
        for (BattleInvite invite : expired) expire(invite);
    }

    private BattleInvite expire(BattleInvite invite) {
        return mongo.findAndModify(Query.query(Criteria.where("_id").is(invite.id())
                        .and("status").is("PENDING").and("expiresAt").lte(Instant.now())),
                new Update().set("status", "EXPIRED"),
                FindAndModifyOptions.options().returnNew(true), BattleInvite.class);
    }

    private BattleProfile requireProfile(String userId) {
        BattleProfile profile = mongo.findById(userId, BattleProfile.class);
        if (profile == null) throw conflict("Önce bir kullanıcı adı belirle.");
        return profile;
    }

    private BattleInvite requireInvite(String inviteId) {
        BattleInvite invite = mongo.findById(inviteId, BattleInvite.class);
        if (invite == null) throw new ResponseStatusException(HttpStatus.NOT_FOUND,
                "Maç isteği bulunamadı.");
        return invite;
    }

    private InviteView view(BattleInvite invite) {
        return new InviteView(invite.id(), invite.fromUsername(), invite.toUsername(),
                invite.rematchOf(), invite.expiresAt());
    }

    private String normalize(String input) {
        String username = input == null ? "" : input.trim();
        if (username.startsWith("@")) username = username.substring(1);
        username = username.toLowerCase(TURKISH);
        if (!username.matches("[a-zçğıöşü][a-zçğıöşü0-9_]{2,19}")) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                    "Kullanıcı adı 3-20 karakter olmalı; harf, sayı ve _ kullanılabilir.");
        }
        return username;
    }

    private ResponseStatusException conflict(String message) {
        return new ResponseStatusException(HttpStatus.CONFLICT, message);
    }

    public record NameView(String username) { }
    public record LobbyView(String username, List<InviteView> incoming,
                            List<InviteView> outgoing) { }
    public record InviteView(String id, String fromUsername, String toUsername,
                             String rematchOf, Instant expiresAt) { }
    public record RematchView(InviteView invite, BattleView match) { }
}

@org.springframework.data.mongodb.core.mapping.Document("battle-profiles")
record BattleProfile(@Id String userId, String username, Instant updatedAt) { }

@org.springframework.data.mongodb.core.mapping.Document("battle-invites")
record BattleInvite(@Id String id, String fromUserId, String toUserId,
                    String fromUsername, String toUsername, String status,
                    String rematchOf, Instant createdAt, Instant expiresAt,
                    String matchId) { }
