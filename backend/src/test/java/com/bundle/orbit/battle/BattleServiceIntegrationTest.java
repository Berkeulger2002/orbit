package com.bundle.orbit.battle;

import com.bundle.orbit.game.GameRules;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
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
        mongo.remove(new Query(), BattleChatMessage.class);
    }

    @Test
    void presetChatPersistsOnlyForMatchPlayersAndSharesEmoteCooldown() {
        String alice = UUID.randomUUID().toString();
        String bob = UUID.randomUUID().toString();
        String outsider = UUID.randomUUID().toString();
        battle.join(alice);
        BattleView started = battle.join(bob);
        String matchId = started.matchId();

        battle.sendChat(outsider, matchId, "hello");
        battle.sendChat(alice, matchId, "unlisted");
        assertEquals(0, mongo.count(new Query(), BattleChatMessage.class));

        battle.sendChat(alice, matchId, "hello");
        BattleChatMessage saved = mongo.findOne(new Query(), BattleChatMessage.class);
        assertNotNull(saved);
        assertEquals(matchId, saved.matchId());
        assertEquals(alice, saved.userId());
        assertEquals("Merhaba!", saved.text());

        battle.sendChat(alice, matchId, "nice_move");
        battle.sendEmote(alice, matchId, "clap");
        assertEquals(1, mongo.count(new Query(), BattleChatMessage.class));
        battle.sendChat(bob, matchId, "repeat");
        assertEquals(2, mongo.count(new Query(), BattleChatMessage.class));
        BattleChatMessage rematchMessage = mongo.findOne(
                Query.query(Criteria.where("userId").is(bob)), BattleChatMessage.class);
        assertNotNull(rematchMessage);
        assertEquals("Rövanş isterim", rematchMessage.text());
    }

    @Test
    void waitingPlayerGetsBotAfterTenSecondsAndBotTakesItsTurn() {
        String player = UUID.randomUUID().toString();
        BattleView waiting = battle.join(player);
        assertEquals("WAITING", waiting.status());
        mongo.updateFirst(Query.query(Criteria.where("_id").is(waiting.matchId())),
                new Update().set("createdAt", Instant.now().minusSeconds(11)),
                BattleMatch.class);

        battle.expireTurns();
        BattleView started = battle.current(player);
        assertEquals("ACTIVE", started.status());
        assertEquals("Orbit Bot", started.opponentUsername());
        assertNotNull(started.board());
        assertEquals(2, mongo.findById(started.matchId(), BattleMatch.class).players().size());

        mongo.updateFirst(Query.query(Criteria.where("_id").is(started.matchId())),
                new Update().set("turnSeat", 1)
                        .set("deadlineAt", Instant.now().plusSeconds(12)),
                BattleMatch.class);
        battle.expireTurns();
        assertEquals(1, battle.current(player).turnsPlayed());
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
                before.yourSeat(), new BattleSettings(15, 2, 6)).points(),
                after.scores().get(before.yourSeat()));
        BattleMatch.TurnEvent jokerEvent = mongo.findById(started.matchId(), BattleMatch.class)
                .turnHistory().get(0);
        assertEquals("LETTER_JOKER", jokerEvent.kind());
        assertEquals(after.letters(), jokerEvent.lettersAfter());
        assertEquals(after.scores(), jokerEvent.scoresAfter());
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
                        new BattleSettings(15, 2, 6)).points() == 0) {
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
                null, null, null, List.of(0, 0), null, false, List.of()));

        BattleView bobJoined = battle.current(bob);

        assertEquals("ACTIVE", bobJoined.status());
        assertEquals(aliceWaiting.matchId(), bobJoined.matchId());
        assertEquals(bobJoined.matchId(), battle.current(alice).matchId());
        assertEquals(2, mongo.count(Query.query(Criteria.where("matchId")
                .is(bobJoined.matchId())), BattlePlayerHistory.class));
        assertEquals("CANCELLED", mongo.findById(bobWaiting.id(), BattleMatch.class).status());
    }

    @Test
    void correctLetterGrantsExactlyOneExtraTurn() {
        String alice = UUID.randomUUID().toString();
        String bob = UUID.randomUUID().toString();
        battle.join(alice);
        BattleView started = battle.join(bob);
        BattleMatch stored = mongo.findById(started.matchId(), BattleMatch.class);
        String actor = started.turnSeat() == started.yourSeat() ? bob : alice;
        String opponent = actor.equals(alice) ? bob : alice;
        int[][] swaps = twoScoringSwaps(stored);

        BattleView first = battle.move(actor, started.matchId(), UUID.randomUUID().toString(),
                started.version(), swaps[0][0], swaps[0][1]);
        assertTrue(first.lastAward().letters() > 0);
        assertEquals(started.turnSeat(), first.turnSeat());
        assertTrue(first.bonusTurn());
        assertTrue(battle.current(opponent).bonusTurn());

        BattleView second = battle.move(actor, started.matchId(), UUID.randomUUID().toString(),
                first.version(), swaps[1][0], swaps[1][1]);
        assertTrue(second.lastAward().letters() > 0);
        assertEquals(1 - started.turnSeat(), second.turnSeat());
        assertFalse(second.bonusTurn());
        assertEquals(second.turnSeat(), battle.current(opponent).yourSeat());
    }

    private int[][] twoScoringSwaps(BattleMatch match) {
        List<String> initial = match.letters();
        for (int first = 0; first < initial.size(); first++) {
            for (int second = first + 1; second < initial.size(); second++) {
                if (!GameRules.canSwap(match.level(), initial, first, second)) continue;
                List<String> afterFirst = GameRules.applySwap(initial, first, second);
                if (BattleRules.solved(match.level(), afterFirst)
                        || BattleRules.score(match.level(), initial, afterFirst, 0,
                                new BattleSettings(15, 2, 6)).letters() == 0) continue;
                for (int third = 0; third < afterFirst.size(); third++) {
                    for (int fourth = third + 1; fourth < afterFirst.size(); fourth++) {
                        if (!GameRules.canSwap(match.level(), afterFirst, third, fourth)) continue;
                        List<String> afterSecond = GameRules.applySwap(afterFirst, third, fourth);
                        if (!BattleRules.solved(match.level(), afterSecond)
                                && BattleRules.score(match.level(), afterFirst, afterSecond, 0,
                                        new BattleSettings(15, 2, 6)).letters() > 0) {
                            return new int[][] {{first, second}, {third, fourth}};
                        }
                    }
                }
            }
        }
        throw new AssertionError("Test tahtasında art arda iki doğru takas bulunamadı.");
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

    @Test
    void moveIdHistoryKeepsOnlyTheLatestHundredIds() {
        String alice = UUID.randomUUID().toString();
        String bob = UUID.randomUUID().toString();
        battle.join(alice);
        BattleView started = battle.join(bob);
        List<String> oldIds = new ArrayList<>();
        for (int id = 0; id < 100; id++) oldIds.add(UUID.randomUUID().toString());
        mongo.updateFirst(Query.query(Criteria.where("_id").is(started.matchId())),
                new Update().set("usedMoveIds", oldIds), BattleMatch.class);
        BattleMatch stored = mongo.findById(started.matchId(), BattleMatch.class);
        int[] swap = legalSwap(stored, started.letters(), true);
        String actor = started.turnSeat() == started.yourSeat() ? bob : alice;
        String moveId = UUID.randomUUID().toString();
        battle.move(actor, started.matchId(), moveId,
                started.version(), swap[0], swap[1]);
        List<String> kept = mongo.findById(started.matchId(), BattleMatch.class).usedMoveIds();
        assertEquals(100, kept.size());
        assertFalse(kept.contains(oldIds.get(0)));
        assertEquals(moveId, kept.get(99));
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

    private int[] legalSwapWithoutNewCorrectLetter(BattleMatch match, List<String> letters) {
        List<String> solution = match.level().solution();
        for (int from = 0; from < letters.size(); from++) {
            for (int to = from + 1; to < letters.size(); to++) {
                if (GameRules.canSwap(match.level(), letters, from, to)
                        && !letters.get(to).equals(solution.get(from))
                        && !letters.get(from).equals(solution.get(to))) {
                    return new int[] {from, to};
                }
            }
        }
        throw new AssertionError("Test tahtasında puansız yasal takas bulunamadı.");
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
    void threeMissedTurnsByOnePlayerDoNotFinishTheMatchWhenTheOpponentMoves() {
        String alice = UUID.randomUUID().toString();
        String bob = UUID.randomUUID().toString();
        String matchId = battle.join(alice).matchId();
        BattleView started = battle.join(bob);
        long turnMillis = Duration.between(started.serverNow(), started.deadlineAt())
                .toMillis();
        assertTrue(turnMillis > 14_000 && turnMillis <= 15_000);
        // Matches created before the new field was introduced must still advance.
        mongo.updateFirst(Query.query(Criteria.where("_id").is(matchId)),
                new Update().unset("timeoutStreaks"), BattleMatch.class);
        int idleSeat = started.turnSeat();
        for (int turn = 0; turn < 3; turn++) {
            mongo.updateFirst(Query.query(Criteria.where("_id").is(matchId)),
                    new Update().set("deadlineAt", Instant.now().minusSeconds(1)),
                    BattleMatch.class);
            BattleView afterTimeout = battle.current(alice);
            List<BattleMatch.TurnEvent> history = mongo.findById(matchId, BattleMatch.class)
                    .turnHistory();
            BattleMatch.TurnEvent timeoutEvent = history.get(history.size() - 1);
            assertEquals("TIMEOUT", timeoutEvent.kind());
            assertEquals(afterTimeout.letters(), timeoutEvent.lettersAfter());
            if (turn == 2) break;
            assertEquals("ACTIVE", afterTimeout.status());
            BattleMatch stored = mongo.findById(matchId, BattleMatch.class);
            int[] swap = legalSwapWithoutNewCorrectLetter(stored, afterTimeout.letters());
            String actor = afterTimeout.turnSeat() == afterTimeout.yourSeat() ? alice : bob;
            assertEquals(1 - idleSeat, afterTimeout.turnSeat());
            battle.move(actor, matchId, UUID.randomUUID().toString(),
                    afterTimeout.version(), swap[0], swap[1]);
        }
        BattleView forAlice = battle.current(alice);
        BattleView forBob = battle.current(bob);
        assertEquals("ACTIVE", forAlice.status());
        assertEquals(forAlice.matchId(), forBob.matchId());
        assertEquals(forAlice.letters(), forBob.letters());
        assertEquals(5, forAlice.turnsPlayed());
        assertNull(forAlice.finishReason());
        assertNull(forAlice.winnerSeat());
        assertNull(forAlice.forfeitedSeat());
        assertTrue(mongo.findById(matchId, BattleMatch.class).open());
        assertEquals("ACTIVE", battle.join(alice).status());
    }

    @Test
    void aLegalMoveResetsTheTimeoutStreak() {
        String alice = UUID.randomUUID().toString();
        String bob = UUID.randomUUID().toString();
        String matchId = battle.join(alice).matchId();
        BattleView started = battle.join(bob);
        for (int turn = 0; turn < 2; turn++) {
            mongo.updateFirst(Query.query(Criteria.where("_id").is(matchId)),
                    new Update().set("deadlineAt", Instant.now().minusSeconds(1)),
                    BattleMatch.class);
            battle.current(alice);
        }
        BattleView before = battle.current(alice);
        BattleMatch stored = mongo.findById(matchId, BattleMatch.class);
        int actorSeat = before.turnSeat();
        int[] swap = legalSwapWithoutNewCorrectLetter(stored, before.letters());
        String actor = before.turnSeat() == before.yourSeat() ? alice : bob;
        BattleView moved = battle.move(actor, matchId, UUID.randomUUID().toString(),
                before.version(), swap[0], swap[1]);
        assertEquals("ACTIVE", moved.status());
        assertEquals(0, mongo.findById(matchId, BattleMatch.class)
                .timeoutStreaks().get(actorSeat));
        mongo.updateFirst(Query.query(Criteria.where("_id").is(matchId)),
                new Update().set("deadlineAt", Instant.now().minusSeconds(1)),
                BattleMatch.class);
        assertEquals("ACTIVE", battle.current(alice).status());
        assertEquals(2, mongo.findById(matchId, BattleMatch.class)
                .timeoutStreaks().get(1 - actorSeat));
    }

    @Test
    void resignEndsTheMatchAsAnOpponentWinAndIsSafeToRetry() {
        String alice = UUID.randomUUID().toString();
        String bob = UUID.randomUUID().toString();
        String matchId = battle.join(alice).matchId();
        BattleView started = battle.join(bob);
        BattleView resigned = battle.resign(alice, matchId);
        assertEquals("FINISHED", resigned.status());
        assertEquals("RESIGNED", resigned.finishReason());
        assertEquals(1 - resigned.yourSeat(), resigned.winnerSeat());
        assertEquals(resigned.yourSeat(), resigned.forfeitedSeat());
        assertEquals(resigned.version(), battle.resign(alice, matchId).version());
        assertEquals("FINISHED", battle.current(bob).status());
        assertFalse(mongo.findById(started.matchId(), BattleMatch.class).open());
        assertThrows(ResponseStatusException.class,
                () -> battle.resign(UUID.randomUUID().toString(), matchId));
        assertEquals("WAITING", battle.join(bob).status());
    }

    @Test
    void finishedMatchShowsRecordedMovesWithoutChangingScores() {
        String alice = UUID.randomUUID().toString();
        String bob = UUID.randomUUID().toString();
        String matchId = battle.join(alice).matchId();
        BattleView started = battle.join(bob);
        BattleMatch stored = mongo.findById(matchId, BattleMatch.class);
        int[] swap = legalSwap(stored, started.letters(), true);
        String actor = started.turnSeat() == started.yourSeat() ? bob : alice;

        BattleView moved = battle.move(actor, matchId, UUID.randomUUID().toString(),
                started.version(), swap[0], swap[1]);
        assertTrue(moved.turnHistory().isEmpty());
        BattleMatch afterMove = mongo.findById(matchId, BattleMatch.class);
        assertEquals(1, afterMove.turnHistory().size());
        BattleMatch.TurnEvent event = afterMove.turnHistory().get(0);
        assertEquals("MOVE", event.kind());
        assertEquals(1, event.turn());
        assertEquals(moved.lastAward().seat(), event.seat());
        assertEquals(moved.lastAward().points(), event.points());
        assertEquals(moved.lastAward().words(), event.completedWords().size());
        assertEquals(swap[0], event.from());
        assertEquals(swap[1], event.to());
        assertEquals(moved.letters(), event.lettersAfter());
        assertEquals(moved.states(), event.statesAfter());
        assertEquals(moved.scores(), event.scoresAfter());

        BattleView finished = battle.resign(alice, matchId);
        assertEquals(List.of(event), finished.turnHistory());
        assertEquals(moved.scores(), finished.scores());
        assertEquals(List.of(event), battle.current(bob).turnHistory());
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
