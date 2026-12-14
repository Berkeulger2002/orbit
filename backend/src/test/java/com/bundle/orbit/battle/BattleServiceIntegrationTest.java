package com.bundle.orbit.battle;

import com.bundle.orbit.game.GameRules;
import java.time.Duration;
import java.time.Instant;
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
    @Autowired BattleLevel pool;

    @AfterEach
    void cleanIsolatedDatabase() {
        mongo.remove(new Query(), BattleMatch.class);
        mongo.remove(new Query(), BattlePlayerHistory.class);
    }

    @Test
    void disconnectedPlayerCanReturnWithinGraceButLosesAfterTwentySeconds() {
        String alice = UUID.randomUUID().toString();
        String bob = UUID.randomUUID().toString();
        battle.join(alice);
        BattleView started = battle.join(bob);
        battle.disconnected(alice);
        BattleView forBob = battle.current(bob);
        assertNotNull(forBob.opponentReconnectDeadline());
        assertEquals("ACTIVE", forBob.status());

        battle.reconnected(alice);
        assertEquals(null, battle.current(bob).opponentReconnectDeadline());
        battle.disconnected(alice);
        int aliceSeat = 1 - started.yourSeat();
        mongo.updateFirst(Query.query(Criteria.where("_id").is(started.matchId())),
                new Update().set(aliceSeat == 0 ? "disconnect0Until" : "disconnect1Until",
                        Instant.now().minusSeconds(1)), BattleMatch.class);
        battle.reconnected(alice);
        battle.expireTurns();

        BattleView winner = battle.current(bob);
        assertEquals("FINISHED", winner.status());
        assertEquals(1 - aliceSeat, winner.winnerSeat());
        assertEquals(aliceSeat, winner.forfeitedSeat());
        assertEquals(null, winner.deadlineAt());
        assertEquals("FINISHED", battle.current(alice).status());
    }

    @Test
    void owlClueIsPrivateAndEachPlayerHasOneUse() {
        String alice = UUID.randomUUID().toString();
        String bob = UUID.randomUUID().toString();
        battle.join(alice);
        BattleView started = battle.join(bob);
        BattleView forAlice = battle.current(alice);
        BattleView hinted = battle.owl(alice, started.matchId(), 0, forAlice.version());
        assertFalse(hinted.owlAvailable());
        assertNotNull(hinted.owlHint());
        assertEquals(0, hinted.owlHint().wordId());
        assertFalse(hinted.owlHint().clue().isBlank());
        assertEquals(started.turnsPlayed(), hinted.turnsPlayed());
        assertEquals(started.letters(), hinted.letters());
        BattleView forBob = battle.current(bob);
        assertTrue(forBob.owlAvailable());
        assertEquals(null, forBob.owlHint());
        assertThrows(ResponseStatusException.class,
                () -> battle.owl(alice, started.matchId(), 1, hinted.version()));
        BattleView bobHint = battle.owl(bob, started.matchId(), 1, forBob.version());
        assertEquals(1, bobHint.owlHint().wordId());
        assertFalse(bobHint.owlAvailable());
        assertEquals(0, battle.current(alice).owlHint().wordId());
    }

    @Test
    void letterJokerCorrectsSelectedCellWithoutSpendingTurnAndIsPerPlayer() {
        String alice = UUID.randomUUID().toString();
        String bob = UUID.randomUUID().toString();
        battle.join(alice);
        BattleView started = battle.join(bob);
        BattleMatch stored = mongo.findById(started.matchId(), BattleMatch.class);
        String actor = started.turnSeat() == started.yourSeat() ? bob : alice;
        String opponent = actor.equals(alice) ? bob : alice;
        BattleView before = battle.current(actor);
        int target = 0;
        while (before.letters().get(target).equals(stored.level().solution().get(target))) target++;
        int chosen = target;
        ResponseStatusException invalid = assertThrows(ResponseStatusException.class,
                () -> battle.letterJoker(actor, started.matchId(), -1, before.version()));
        assertEquals(400, invalid.getStatusCode().value());

        BattleView after = battle.letterJoker(actor, started.matchId(), chosen, before.version());
        assertEquals(stored.level().solution().get(chosen), after.letters().get(chosen));
        assertEquals(before.turnsPlayed(), after.turnsPlayed());
        assertEquals(before.turnSeat(), after.turnSeat());
        assertEquals(before.deadlineAt(), after.deadlineAt());
        assertEquals(1, after.version() - before.version());
        assertFalse(after.letterJokerAvailable());
        assertTrue(battle.current(opponent).letterJokerAvailable());
        assertEquals(BattleRules.score(stored.level(), before.letters(), after.letters(),
                before.yourSeat(), new BattleSettings(15, 2, 10)).points(),
                after.scores().get(before.yourSeat()));
        assertThrows(ResponseStatusException.class,
                () -> battle.letterJoker(actor, started.matchId(), chosen, after.version()));

        mongo.updateFirst(Query.query(Criteria.where("_id").is(started.matchId())),
                new Update().set("deadlineAt", Instant.now().minusSeconds(1)), BattleMatch.class);
        BattleView opponentTurn = battle.current(opponent);
        assertEquals(opponentTurn.yourSeat(), opponentTurn.turnSeat());
        int otherTarget = 0;
        while (opponentTurn.letters().get(otherTarget)
                .equals(stored.level().solution().get(otherTarget))) otherTarget++;
        BattleView afterOpponent = battle.letterJoker(opponent, started.matchId(),
                otherTarget, opponentTurn.version());
        assertFalse(afterOpponent.letterJokerAvailable());
        assertFalse(battle.current(actor).letterJokerAvailable());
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
        BattleMatch stored = mongo.findById(joined.matchId(), BattleMatch.class);
        assertNotNull(stored);
        int from = -1;
        int to = -1;
        for (int a = 0; a < joined.letters().size() && from < 0; a++) {
            for (int b = a + 1; b < joined.letters().size(); b++) {
                if (!GameRules.canSwap(stored.level(), joined.letters(), a, b)) continue;
                var after = GameRules.applySwap(joined.letters(), a, b);
                if (BattleRules.score(stored.level(), joined.letters(), after, 0,
                        new BattleSettings(15, 2, 10)).points() == 0) {
                    from = a;
                    to = b;
                    break;
                }
            }
        }
        assertTrue(from >= 0);
        final int moveFrom = from;
        final int moveTo = to;
        BattleView moved = battle.move(actor, joined.matchId(), moveId,
                joined.version(), moveFrom, moveTo);
        assertEquals(0, moved.lastAward().points());
        assertEquals(1, moved.turnsPlayed());
        assertFalse(joined.letters().equals(moved.letters()));
        assertEquals(moved.letters(), battle.current(opponent).letters());
        assertEquals(moved.version(), battle.move(actor, joined.matchId(), moveId,
                joined.version(), moveFrom, moveTo).version());
        assertEquals(1, battle.current(actor).turnsPlayed());
        assertThrows(ResponseStatusException.class, () -> battle.move(actor,
                joined.matchId(), UUID.randomUUID().toString(), joined.version(),
                moveFrom, moveTo));

        mongo.updateFirst(Query.query(Criteria.where("_id").is(joined.matchId())),
                new Update().set("deadlineAt", Instant.now().minusSeconds(1)),
                BattleMatch.class);
        BattleView timedOut = battle.current(actor);
        assertEquals(2, timedOut.turnsPlayed());
        assertTrue(timedOut.lastAward().timeout());
        assertEquals(List.of(0, 0), timedOut.scores());
    }

    @Test
    void rematchUsesFreshPuzzleForBothPlayersAndHistoryPrecedesBoard() {
        String alice = UUID.randomUUID().toString();
        String bob = UUID.randomUUID().toString();
        String firstId = battle.join(alice).matchId();
        BattleView first = battle.join(bob);
        BattleMatch firstMatch = mongo.findById(firstId, BattleMatch.class);
        assertNotNull(firstMatch);
        assertEquals(2, mongo.count(Query.query(Criteria.where("matchId").is(firstId)),
                BattlePlayerHistory.class));
        mongo.updateFirst(Query.query(Criteria.where("_id").is(firstId)),
                new Update().set("status", "FINISHED").set("open", false),
                BattleMatch.class);

        String secondId = battle.join(alice).matchId();
        BattleView second = battle.join(bob);
        BattleMatch secondMatch = mongo.findById(secondId, BattleMatch.class);
        assertNotNull(secondMatch);
        assertEquals("ACTIVE", second.status());
        assertFalse(firstMatch.puzzleHash().equals(secondMatch.puzzleHash()));
        assertEquals(2, mongo.count(Query.query(Criteria.where("matchId").is(secondId)),
                BattlePlayerHistory.class));
        assertEquals(second.letters(), battle.current(alice).letters());
        assertEquals(first.matchId(), firstId);
    }

    @Test
    void exhaustedPoolNeverRepeatsOrRevealsAnOldBoard() {
        String alice = UUID.randomUUID().toString();
        String bob = UUID.randomUUID().toString();
        for (int i = 0; i < pool.all().size(); i++) {
            String id = battle.join(alice).matchId();
            BattleView view = battle.join(bob);
            assertNotNull(view.board());
            assertEquals(2, mongo.count(Query.query(Criteria.where("matchId").is(id)),
                    BattlePlayerHistory.class));
            mongo.updateFirst(Query.query(Criteria.where("_id").is(id)),
                    new Update().set("status", "FINISHED").set("open", false),
                    BattleMatch.class);
        }
        assertThrows(ResponseStatusException.class, () -> battle.join(alice));
        assertEquals(pool.all().size() * 2L, mongo.count(new Query(),
                BattlePlayerHistory.class));
    }

    @Test
    void incompatibleWaitingPlayerDoesNotBlockAnotherPair() {
        String alice = UUID.randomUUID().toString();
        String bob = UUID.randomUUID().toString();
        String charlie = UUID.randomUUID().toString();
        int midpoint = pool.all().size() / 2;
        for (int i = 0; i < pool.all().size(); i++) {
            var entry = pool.all().get(i);
            mongo.insert(new BattlePlayerHistory(UUID.randomUUID().toString(),
                    i < midpoint ? alice : bob, entry.puzzleHash(),
                    entry.shapeHash(), "past-" + i, Instant.now().minusSeconds(60)));
        }
        String aliceWaiting = battle.join(alice).matchId();
        BattleView bobWaiting = battle.join(bob);
        assertEquals("WAITING", bobWaiting.status());
        assertEquals(bobWaiting.matchId(), battle.current(bob).matchId());
        assertEquals("WAITING", battle.current(bob).status());
        assertFalse(aliceWaiting.equals(bobWaiting.matchId()));
        BattleView charlieMatch = battle.join(charlie);
        assertEquals("ACTIVE", charlieMatch.status());
        assertEquals(aliceWaiting, charlieMatch.matchId());
        assertEquals("WAITING", battle.current(bob).status());
    }

    @Test
    void separateWaitingSearchesConvergeOnTheNextStatusRead() {
        String alice = UUID.randomUUID().toString();
        String bob = UUID.randomUUID().toString();
        BattleView aliceWaiting = battle.join(alice);
        BattleMatch bobWaiting = mongo.insert(new BattleMatch(
                UUID.randomUUID().toString(), List.of(bob), "WAITING", true,
                null, null, null, List.of(), List.of(0, 0), 0, 0, 0,
                aliceWaiting.createdAt().plusMillis(1), null, null, List.of(), null, null,
                List.of(-1, -1), List.of(false, false), null,
                null, null, null));

        BattleView bobJoined = battle.current(bob);

        assertEquals("ACTIVE", bobJoined.status());
        assertEquals(aliceWaiting.matchId(), bobJoined.matchId());
        assertEquals(bobJoined.matchId(), battle.current(alice).matchId());
        assertEquals(2, mongo.count(Query.query(Criteria.where("matchId")
                .is(bobJoined.matchId())), BattlePlayerHistory.class));
        assertEquals("CANCELLED", mongo.findById(bobWaiting.id(), BattleMatch.class).status());
    }

    @Test
    void aMoveIdCannotBeReusedAfterAnotherPlayersTurn() {
        String alice = UUID.randomUUID().toString();
        String bob = UUID.randomUUID().toString();
        battle.join(alice);
        BattleView started = battle.join(bob);
        BattleMatch stored = mongo.findById(started.matchId(), BattleMatch.class);
        String actor = started.turnSeat() == started.yourSeat() ? bob : alice;
        String opponent = actor.equals(alice) ? bob : alice;
        int[] firstSwap = legalSwap(stored, started.letters(), true);
        String originalId = UUID.randomUUID().toString();

        BattleView first = battle.move(actor, started.matchId(), originalId,
                started.version(), firstSwap[0], firstSwap[1]);
        int[] secondSwap = legalSwap(stored, first.letters(), false);
        BattleView second = battle.move(opponent, first.matchId(), UUID.randomUUID().toString(),
                first.version(), secondSwap[0], secondSwap[1]);
        BattleView replay = battle.move(actor, second.matchId(), originalId,
                second.version(), firstSwap[0], firstSwap[1]);

        assertEquals(second.version(), replay.version());
        assertEquals(second.turnsPlayed(), replay.turnsPlayed());
        assertEquals(second.scores(), replay.scores());
        assertEquals(second.letters(), replay.letters());
    }

    private int[] legalSwap(BattleMatch match, List<String> letters, boolean leaveUnsolved) {
        for (int from = 0; from < letters.size(); from++) {
            for (int to = from + 1; to < letters.size(); to++) {
                if (GameRules.canSwap(match.level(), letters, from, to)
                        && (!leaveUnsolved || !BattleRules.solved(match.level(),
                                GameRules.applySwap(letters, from, to)))) {
                    return new int[] {from, to};
                }
            }
        }
        throw new AssertionError("Test tahtasında yasal takas bulunamadı.");
    }

    @Test
    void nineteenthMoveDoesNotFinishAnUnsolvedMatch() {
        String alice = UUID.randomUUID().toString();
        String bob = UUID.randomUUID().toString();
        battle.join(alice);
        BattleView started = battle.join(bob);
        BattleMatch stored = mongo.findById(started.matchId(), BattleMatch.class);
        mongo.updateFirst(Query.query(Criteria.where("_id").is(started.matchId())),
                new Update().set("turnsPlayed", 18), BattleMatch.class);
        String actor = started.turnSeat() == started.yourSeat() ? bob : alice;
        int[] swap = legalSwap(stored, started.letters(), true);
        BattleView moved = battle.move(actor, started.matchId(), UUID.randomUUID().toString(),
                started.version(), swap[0], swap[1]);
        assertEquals(19, moved.turnsPlayed());
        assertEquals("ACTIVE", moved.status());
        assertNotNull(moved.deadlineAt());
    }

    @Test
    void expiredTurnsContinueBeyondTheOldMoveLimit() {
        String alice = UUID.randomUUID().toString();
        String bob = UUID.randomUUID().toString();
        String matchId = battle.join(alice).matchId();
        BattleView started = battle.join(bob);
        long turnMillis = Duration.between(started.serverNow(), started.deadlineAt())
                .toMillis();
        assertTrue(turnMillis > 14_000 && turnMillis <= 15_000);
        for (int turn = 0; turn < 25; turn++) {
            mongo.updateFirst(Query.query(Criteria.where("_id").is(matchId)),
                    new Update().set("deadlineAt", Instant.now().minusSeconds(1)),
                    BattleMatch.class);
            battle.current(alice);
        }
        BattleView forAlice = battle.current(alice);
        BattleView forBob = battle.current(bob);
        assertEquals("ACTIVE", forAlice.status());
        assertEquals(forAlice.matchId(), forBob.matchId());
        assertEquals(forAlice.letters(), forBob.letters());
        assertEquals(25, forAlice.turnsPlayed());
        assertEquals(null, forAlice.winnerSeat());
        assertEquals(List.of(0, 0), forAlice.scores());
    }

    @Test
    void concurrentSearchesCannotTakeTheSameWaitingSeat() throws Exception {
        String alice = UUID.randomUUID().toString();
        String firstId = battle.join(alice).matchId();
        String bob = UUID.randomUUID().toString();
        String charlie = UUID.randomUUID().toString();
        CountDownLatch gate = new CountDownLatch(1);
        try (var executor = Executors.newFixedThreadPool(2)) {
            var first = executor.submit(() -> {
                gate.await();
                return battle.join(bob);
            });
            var second = executor.submit(() -> {
                gate.await();
                return battle.join(charlie);
            });
            gate.countDown();
            BattleView one = first.get(10, TimeUnit.SECONDS);
            BattleView two = second.get(10, TimeUnit.SECONDS);
            assertEquals(1, List.of(one, two).stream()
                    .filter(view -> firstId.equals(view.matchId())).count());
            assertEquals(1, List.of(one, two).stream()
                    .filter(view -> "WAITING".equals(view.status())).count());
            assertEquals(2, mongo.count(Query.query(Criteria.where("matchId").is(firstId)),
                    BattlePlayerHistory.class));
        }
    }

    @Test
    void concurrentSearchesFromAnEmptyQueueFindEachOther() throws Exception {
        String alice = UUID.randomUUID().toString();
        String bob = UUID.randomUUID().toString();
        CountDownLatch gate = new CountDownLatch(1);
        try (var executor = Executors.newFixedThreadPool(2)) {
            var first = executor.submit(() -> {
                gate.await();
                return battle.join(alice);
            });
            var second = executor.submit(() -> {
                gate.await();
                return battle.join(bob);
            });
            gate.countDown();
            first.get(10, TimeUnit.SECONDS);
            second.get(10, TimeUnit.SECONDS);
        }

        battle.current(alice);
        battle.current(bob);
        BattleView forAlice = battle.current(alice);
        BattleView forBob = battle.current(bob);
        assertEquals("ACTIVE", forAlice.status());
        assertEquals(forAlice.matchId(), forBob.matchId());
        assertEquals(forAlice.letters(), forBob.letters());
    }
}
