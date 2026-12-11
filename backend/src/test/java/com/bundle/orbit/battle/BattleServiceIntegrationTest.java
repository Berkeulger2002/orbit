package com.bundle.orbit.battle;

import java.time.Instant;
import java.util.List;
import java.util.UUID;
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
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.NONE,
        properties = "orbit.battle.enabled=true")
class BattleServiceIntegrationTest {
    private static final String DATABASE = "orbit_battle_test_"
            + UUID.randomUUID().toString().replace("-", "");

    @DynamicPropertySource
    static void mongo(DynamicPropertyRegistry registry) {
        registry.add("spring.mongodb.uri", () ->
                "mongodb://127.0.0.1:27019/" + DATABASE
                        + "?replicaSet=rsOrbit&directConnection=true");
    }

    @Autowired MongoTemplate mongo;
    @Autowired BattleService battle;

    @AfterEach
    void cleanIsolatedDatabase() {
        mongo.getDb().drop();
    }

    @Test
    void twoPlayersShareBoardAndARepeatedMoveCannotScoreAgain() {
        String alice = UUID.randomUUID().toString();
        String bob = UUID.randomUUID().toString();
        BattleView waiting = battle.join(alice);
        assertEquals("WAITING", waiting.status());
        assertEquals(waiting.matchId(), battle.join(alice).matchId());

        BattleView joined = battle.join(bob);
        assertEquals("ACTIVE", joined.status());
        assertEquals(waiting.matchId(), joined.matchId());
        BattleView other = battle.current(alice);
        assertEquals(joined.letters(), other.letters());
        assertEquals(joined.states(), other.states());
        assertNotNull(joined.board());

        String actor = joined.turnSeat() == joined.yourSeat() ? bob : alice;
        String opponent = actor.equals(alice) ? bob : alice;
        String moveId = UUID.randomUUID().toString();
        BattleView moved = battle.move(actor, joined.matchId(), moveId,
                joined.version(), 0, 1);
        assertEquals(0, moved.lastAward().points());
        assertEquals(1, moved.turnsPlayed());
        assertFalse(joined.letters().equals(moved.letters()));
        assertEquals(moved.letters(), battle.current(opponent).letters());
        assertEquals(moved.version(), battle.move(actor, joined.matchId(), moveId,
                joined.version(), 0, 1).version());
        assertEquals(1, battle.current(actor).turnsPlayed());
        assertThrows(ResponseStatusException.class, () -> battle.move(actor,
                joined.matchId(), UUID.randomUUID().toString(), joined.version(), 0, 1));

        mongo.updateFirst(Query.query(Criteria.where("_id").is(joined.matchId())),
                new Update().set("deadlineAt", Instant.now().minusSeconds(1)),
                BattleMatch.class);
        BattleView timedOut = battle.current(actor);
        assertEquals(2, timedOut.turnsPlayed());
        assertTrue(timedOut.lastAward().timeout());
        assertEquals(List.of(0, 0), timedOut.scores());
    }
}
