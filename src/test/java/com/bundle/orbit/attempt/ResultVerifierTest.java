package com.bundle.orbit.attempt;

import com.bundle.orbit.level.LevelPayload;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.bundle.orbit.attempt.play.ResultRequest;
import com.bundle.orbit.attempt.play.ResultVerifier;

class ResultVerifierTest {

    private static final String DATE = "2026-11-16";

    private final LevelPayload level = new LevelPayload(
            1,
            1,
            DATE,
            "tr",
            1,
            "plus",
            4,
            4,
            List.of(
                    new LevelPayload.Cell(0, 1, 0),
                    new LevelPayload.Cell(1, 0, 1),
                    new LevelPayload.Cell(2, 1, 1),
                    new LevelPayload.Cell(3, 2, 1),
                    new LevelPayload.Cell(4, 3, 1),
                    new LevelPayload.Cell(5, 1, 2),
                    new LevelPayload.Cell(6, 1, 3)
            ),
            List.of(
                    new LevelPayload.Word(
                            0,
                            LevelPayload.Direction.V,
                            List.of(0, 2, 5, 6)
                    ),
                    new LevelPayload.Word(
                            1,
                            LevelPayload.Direction.H,
                            List.of(1, 2, 3, 4)
                    )
            ),
            List.of("M", "K", "A", "L", "E", "S", "A"),
            List.of("A", "E", "A", "S", "K", "L", "M"),
            3,
            8
    );

    @Test
    void validThreeSwapsSolveThePuzzle() {
        ResultRequest request = request(
                List.of(
                        List.of(3, 5),
                        List.of(1, 4),
                        List.of(0, 6)
                ),
                ResultRequest.Outcome.SOLVED
        );

        ResultVerifier.Verification result =
                ResultVerifier.verify(level, request);

        assertTrue(result.verified());
        assertEquals(5, result.movesLeft());
    }

    @Test
    void cannotSwapALetterThatIsAlreadyInPlace() {
        // Hücre 2'deki A başlangıçta zaten doğru yerindedir.
        ResultRequest request = request(
                List.of(List.of(2, 3)),
                ResultRequest.Outcome.SOLVED
        );

        assertFalse(ResultVerifier.verify(level, request).verified());
    }

    @Test
    void cannotClaimSolvedWithoutSolvingTheBoard() {
        ResultRequest request = request(
                List.of(),
                ResultRequest.Outcome.SOLVED
        );

        assertFalse(ResultVerifier.verify(level, request).verified());
    }

    @Test
    void cannotClaimLostBeforeUsingAllMoves() {
        ResultRequest request = request(
                List.of(),
                ResultRequest.Outcome.LOST
        );

        assertFalse(ResultVerifier.verify(level, request).verified());
    }

    @Test
    void identicalWrongLettersCannotBeSwappedEvenIfLaterMovesSolveTheBoard() {
        List<String> start = new ArrayList<>(level.start());
        Collections.swap(start, 2, 5);
        LevelPayload withTwoMovableAs = new LevelPayload(
                level.schemaVersion(), level.puzzleId(), level.date(),
                level.langCode(), level.revision(), level.templateId(),
                level.cols(), level.rows(), level.cells(), level.words(),
                level.solution(), start, level.par(), level.budget()
        );

        ResultRequest result = request(List.of(
                List.of(0, 5),
                List.of(0, 6),
                List.of(1, 4),
                List.of(2, 3),
                List.of(2, 5)
        ), ResultRequest.Outcome.SOLVED);

        assertFalse(ResultVerifier.verify(withTwoMovableAs, result).verified());
    }

    @Test
    void lossIsValidOnlyAfterTheFullBudget() {
        List<List<Integer>> swaps = Collections.nCopies(
                level.budget(), List.of(0, 1)
        );

        ResultVerifier.Verification result = ResultVerifier.verify(
                level, request(swaps, ResultRequest.Outcome.LOST)
        );

        assertTrue(result.verified());
        assertEquals(0, result.movesLeft());
        assertFalse(ResultVerifier.verify(level, request(
                swaps.subList(0, swaps.size() - 1),
                ResultRequest.Outcome.LOST
        )).verified());
    }

    @Test
    void extraMovesCanSolveOnlyAfterTheNormalBudgetIsExhausted() {
        List<List<Integer>> winningSwaps = List.of(
                List.of(3, 5), List.of(1, 4), List.of(0, 6)
        );
        List<List<Integer>> extendedSwaps = new ArrayList<>(
                Collections.nCopies(6, List.of(0, 1))
        );
        extendedSwaps.addAll(winningSwaps);

        ResultVerifier.Verification result = ResultVerifier.verify(
                level, request(extendedSwaps,
                        ResultRequest.Outcome.SOLVED_EXTRA, 3)
        );

        assertTrue(result.verified());
        assertEquals(0, result.movesLeft());
        assertFalse(ResultVerifier.verify(level, request(
                winningSwaps, ResultRequest.Outcome.SOLVED_EXTRA, 3
        )).verified());
        assertFalse(ResultVerifier.verify(level, request(
                extendedSwaps, ResultRequest.Outcome.SOLVED, 3
        )).verified());
    }

    @Test
    void rejectsUnsupportedExtraMovesAndOverBudgetResults() {
        List<List<Integer>> winningSwaps = List.of(
                List.of(3, 5), List.of(1, 4), List.of(0, 6)
        );

        assertFalse(ResultVerifier.verify(level, request(
                winningSwaps, ResultRequest.Outcome.SOLVED, 1
        )).verified());
        assertFalse(ResultVerifier.verify(level, request(
                Collections.nCopies(level.budget() + 1, List.of(0, 1)),
                ResultRequest.Outcome.LOST
        )).verified());
    }

    @Test
    void rejectsAResultForAnotherPuzzleRevision() {
        ResultRequest request = new ResultRequest(
                "test-user", DATE, 1, 2,
                List.of(List.of(3, 5), List.of(1, 4), List.of(0, 6)),
                0, ResultRequest.Outcome.SOLVED, 45, "web", "0.1.0"
        );

        assertFalse(ResultVerifier.verify(level, request).verified());
    }

    private ResultRequest request(
            List<List<Integer>> swaps,
            ResultRequest.Outcome outcome
    ) {
        return request(swaps, outcome, 0);
    }

    private ResultRequest request(
            List<List<Integer>> swaps,
            ResultRequest.Outcome outcome,
            int extraMoves
    ) {
        return new ResultRequest(
                "test-user",
                DATE,
                1,
                1,
                swaps,
                extraMoves,
                outcome,
                45,
                "web",
                "0.1.0"
        );
    }
}
