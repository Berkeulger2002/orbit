package com.bundle.orbit.battle;

import java.util.List;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.query.Criteria;
import org.springframework.data.mongodb.core.query.Query;
import org.springframework.data.mongodb.core.query.Update;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.web.server.ResponseStatusException;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.NONE,
        properties = "orbit.battle.enabled=true")
class BattleChallengeIntegrationTest {
    private static final String DATABASE = "orbit_battle_challenge_"
            + UUID.randomUUID().toString().replace("-", "");

    @DynamicPropertySource
    static void mongo(DynamicPropertyRegistry registry) {
        registry.add("spring.mongodb.uri", () ->
                "mongodb://127.0.0.1:27019/" + DATABASE
                        + "?replicaSet=rsOrbit&directConnection=true");
    }

    @Autowired BattleChallengeService challenges;
    @Autowired BattleService battle;
    @Autowired MongoTemplate mongo;

    @AfterEach
    void cleanIsolatedCollections() {
        mongo.remove(new Query(), BattleInvite.class);
        mongo.remove(new Query(), BattleProfile.class);
        mongo.remove(new Query(), BattleMatch.class);
        mongo.remove(new Query(), BattlePlayerHistory.class);
    }

    @Test
    void usernamesAreUniqueAndTurkishCaseIsNormalized() {
        String alice = UUID.randomUUID().toString();
        String bob = UUID.randomUUID().toString();
        assertEquals("ipek", challenges.setUsername(alice, "İPEK").username());
        assertEquals("ipek", challenges.lobby(alice).username());
        ResponseStatusException duplicate = assertThrows(ResponseStatusException.class,
                () -> challenges.setUsername(bob, "ipek"));
        assertEquals(409, duplicate.getStatusCode().value());
        assertNull(challenges.lobby(bob).username());
    }

    @Test
    void onlyTheInvitedPlayerCanAcceptAndBothGetTheSameBoard() {
        String alice = UUID.randomUUID().toString();
        String bob = UUID.randomUUID().toString();
        String stranger = UUID.randomUUID().toString();
        challenges.setUsername(alice, "alice");
        challenges.setUsername(bob, "bob");
        var invite = challenges.invite(alice, "BOB");
        assertEquals(invite.id(), challenges.lobby(bob).incoming().get(0).id());
        assertEquals(invite.id(), challenges.lobby(alice).outgoing().get(0).id());
        ResponseStatusException denied = assertThrows(ResponseStatusException.class,
                () -> challenges.accept(stranger, invite.id()));
        assertEquals(403, denied.getStatusCode().value());

        BattleView accepted = challenges.accept(bob, invite.id());
        BattleView forAlice = battle.current(alice);
        assertEquals("ACTIVE", accepted.status());
        assertEquals(accepted.matchId(), forAlice.matchId());
        assertEquals(accepted.letters(), forAlice.letters());
        assertEquals(accepted.states(), forAlice.states());
        assertEquals(accepted.matchId(), challenges.accept(bob, invite.id()).matchId());
        assertEquals(2, mongo.count(Query.query(Criteria.where("matchId")
                .is(accepted.matchId())), BattlePlayerHistory.class));
        assertEquals(List.of(), challenges.lobby(bob).incoming());
    }

    @Test
    void rematchByTheSameTwoPlayersUsesANewPuzzle() {
        String alice = UUID.randomUUID().toString();
        String bob = UUID.randomUUID().toString();
        challenges.setUsername(alice, "alice");
        challenges.setUsername(bob, "bob");
        BattleView first = challenges.accept(bob, challenges.invite(alice, "bob").id());
        BattleMatch firstMatch = mongo.findById(first.matchId(), BattleMatch.class);
        mongo.updateFirst(Query.query(Criteria.where("_id").is(first.matchId())),
                new Update().set("status", "FINISHED").set("open", false),
                BattleMatch.class);

        var request = challenges.rematch(alice, first.matchId());
        assertNotNull(request.invite());
        assertNull(request.match());
        assertEquals(first.matchId(), request.invite().rematchOf());
        var secondRequest = challenges.rematch(bob, first.matchId());
        assertNotNull(secondRequest.match());
        BattleView rematch = secondRequest.match();
        BattleMatch secondMatch = mongo.findById(rematch.matchId(), BattleMatch.class);
        assertEquals("ACTIVE", rematch.status());
        assertFalse(firstMatch.puzzleHash().equals(secondMatch.puzzleHash()));
        assertEquals(rematch.matchId(), battle.current(alice).matchId());
        assertEquals(2, mongo.count(Query.query(Criteria.where("matchId")
                .is(rematch.matchId())), BattlePlayerHistory.class));
    }

    @Test
    void declinedAndCancelledInvitesCannotStartMatches() {
        String alice = UUID.randomUUID().toString();
        String bob = UUID.randomUUID().toString();
        challenges.setUsername(alice, "alice");
        challenges.setUsername(bob, "bob");
        String declined = challenges.invite(alice, "bob").id();
        challenges.decline(bob, declined);
        assertThrows(ResponseStatusException.class, () -> challenges.accept(bob, declined));
        String cancelled = challenges.invite(alice, "bob").id();
        challenges.cancel(alice, cancelled);
        assertThrows(ResponseStatusException.class, () -> challenges.accept(bob, cancelled));
        assertNull(battle.current(alice));
        assertNull(battle.current(bob));
    }

    @Test
    void concurrentAcceptsCreateOnlyOneMatch() throws Exception {
        String alice = UUID.randomUUID().toString();
        String bob = UUID.randomUUID().toString();
        challenges.setUsername(alice, "alice");
        challenges.setUsername(bob, "bob");
        String inviteId = challenges.invite(alice, "bob").id();
        CountDownLatch gate = new CountDownLatch(1);
        try (var executor = Executors.newFixedThreadPool(2)) {
            var first = executor.submit(() -> {
                gate.await();
                return challenges.accept(bob, inviteId);
            });
            var second = executor.submit(() -> {
                gate.await();
                return challenges.accept(bob, inviteId);
            });
            gate.countDown();
            BattleView one = first.get(10, TimeUnit.SECONDS);
            BattleView two = second.get(10, TimeUnit.SECONDS);
            assertEquals(one.matchId(), two.matchId());
            assertEquals(1, mongo.count(new Query(), BattleMatch.class));
            assertEquals(2, mongo.count(new Query(), BattlePlayerHistory.class));
        }
    }

    @Test
    void expiredInviteCanBeReplacedButNotAccepted() {
        String alice = UUID.randomUUID().toString();
        String bob = UUID.randomUUID().toString();
        challenges.setUsername(alice, "alice");
        challenges.setUsername(bob, "bob");
        String oldId = challenges.invite(alice, "bob").id();
        mongo.updateFirst(Query.query(Criteria.where("_id").is(oldId)),
                new Update().set("expiresAt", java.time.Instant.now().minusSeconds(1)),
                BattleInvite.class);
        assertThrows(ResponseStatusException.class, () -> challenges.accept(bob, oldId));
        String newId = challenges.invite(alice, "bob").id();
        assertFalse(oldId.equals(newId));
        assertEquals("ACTIVE", challenges.accept(bob, newId).status());
    }
}
