package com.bundle.orbit.attempt;

import com.bundle.orbit.attempt.persistence.RunRepository;
import com.bundle.orbit.attempt.play.AttemptResultService;
import com.bundle.orbit.attempt.play.ResultRequest;
import com.bundle.orbit.level.LevelDocument;
import com.bundle.orbit.level.LevelPayload;
import com.bundle.orbit.level.persistence.LevelRepository;
import com.bundle.orbit.stats.daily.DailyStatsService;
import com.bundle.orbit.stats.user.UserStatsService;
import com.mongodb.client.result.UpdateResult;
import org.junit.jupiter.api.Test;
import org.springframework.data.mongodb.MongoTransactionManager;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.query.Query;
import org.springframework.data.mongodb.core.query.Update;
import org.springframework.transaction.support.SimpleTransactionStatus;

import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.verifyNoMoreInteractions;
import static org.mockito.Mockito.when;

class AttemptResultServiceTest {

    private static final String USER_ID = "test-user";

    private final RunRepository attempts = mock(RunRepository.class);
    private final LevelRepository levels = mock(LevelRepository.class);
    private final MongoTemplate mongo = mock(MongoTemplate.class);
    private final DailyStatsService dailyStats = mock(DailyStatsService.class);
    private final UserStatsService userStats = mock(UserStatsService.class);
    private final MongoTransactionManager transactionManager =
            mock(MongoTransactionManager.class);

    @Test
    void aCompletedResultWinsOverAConflictingSubmission() {
        String date = today();
        RunDocument first = completed(date, RunDocument.Status.SOLVED,
                true, 5);
        AttemptResultService service = serviceWith(date, first);

        AttemptResultService.ResultResponse response = service.submit(
                request(date, List.of(), ResultRequest.Outcome.LOST)
        );

        assertEquals(new AttemptResultService.ResultResponse(false, true, 5),
                response);
        verifyNoWrites(date);
    }

    @Test
    void anUnverifiedFirstResultCannotBeReplacedByAValidSolve() {
        String date = today();
        RunDocument first = completed(date, RunDocument.Status.LOST,
                false, 0);
        AttemptResultService service = serviceWith(date, first);

        AttemptResultService.ResultResponse response = service.submit(
                request(date,
                        List.of(List.of(3, 5), List.of(1, 4), List.of(0, 6)),
                        ResultRequest.Outcome.SOLVED)
        );

        assertEquals(new AttemptResultService.ResultResponse(false, false, 0),
                response);
        verifyNoWrites(date);
    }

    @Test
    void aConcurrentWinnerIsReturnedWhenFinishingThePlayingRunLosesTheRace() {
        String date = today();
        LevelDocument active = mock(LevelDocument.class);
        when(active.puzzleId()).thenReturn(1);
        when(active.revision()).thenReturn(1);
        when(active.payload()).thenReturn(demoLevel(date));
        when(levels.findByDateAndLangCodeAndStatus(date, "tr",
                LevelDocument.Status.APPROVED)).thenReturn(Optional.of(active));

        RunDocument playing = new RunDocument(null, USER_ID, date,
                1, 1, RunDocument.Status.PLAYING, List.of(), 0, 8,
                0, null, "web", "test", Instant.now(), null);
        when(attempts.findByUserIdAndDateAndPuzzleIdAndRevisionAndRetryNumber(USER_ID, date, 1, 1, 0))
                .thenReturn(Optional.of(playing),
                        Optional.of(completed(date, RunDocument.Status.LOST,
                                true, 0)));
        when(mongo.updateFirst(any(Query.class), any(Update.class),
                eq(RunDocument.class)))
                .thenReturn(UpdateResult.acknowledged(1, 0L, null));
        when(transactionManager.getTransaction(any()))
                .thenReturn(new SimpleTransactionStatus());

        AttemptResultService service = new AttemptResultService(attempts,
                levels, mongo, dailyStats, userStats,
                transactionManager);
        AttemptResultService.ResultResponse response = service.submit(
                request(date,
                        List.of(List.of(3, 5), List.of(1, 4), List.of(0, 6)),
                        ResultRequest.Outcome.SOLVED)
        );

        assertEquals(new AttemptResultService.ResultResponse(false, true, 0),
                response);
        verify(attempts, times(2)).findByUserIdAndDateAndPuzzleIdAndRevisionAndRetryNumber(USER_ID, date, 1, 1, 0);
        verifyNoMoreInteractions(attempts);
        verify(mongo).updateFirst(any(Query.class), any(Update.class),
                eq(RunDocument.class));
        verifyNoMoreInteractions(mongo);
        verifyNoInteractions(dailyStats, userStats);
    }

    private AttemptResultService serviceWith(String date, RunDocument first) {
        LevelDocument active = mock(LevelDocument.class);
        when(active.puzzleId()).thenReturn(1);
        when(active.revision()).thenReturn(1);
        when(levels.findByDateAndLangCodeAndStatus(date, "tr",
                LevelDocument.Status.APPROVED)).thenReturn(Optional.of(active));
        when(attempts.findByUserIdAndDateAndPuzzleIdAndRevisionAndRetryNumber(USER_ID, date, 1, 1, 0))
                .thenReturn(Optional.of(first));
        when(transactionManager.getTransaction(any()))
                .thenReturn(new SimpleTransactionStatus());

        return new AttemptResultService(attempts, levels, mongo,
                dailyStats, userStats, transactionManager);
    }

    private RunDocument completed(String date, RunDocument.Status status,
            boolean verified, int movesLeft) {
        return new RunDocument(null, USER_ID, date, 1, 1, status,
                List.of(), 0, movesLeft, 45, verified, "web", "test",
                Instant.now(), Instant.now());
    }

    private ResultRequest request(String date, List<List<Integer>> swaps,
            ResultRequest.Outcome outcome) {
        return new ResultRequest(USER_ID, date, 1, 1, swaps, 0, outcome,
                45, "web", "test");
    }

    private String today() {
        return LocalDate.now(ZoneId.of("Europe/Istanbul")).toString();
    }

    private LevelPayload demoLevel(String date) {
        return new LevelPayload(1, 1, date, "tr", 1, "plus", 4, 4,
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
                        new LevelPayload.Word(0, LevelPayload.Direction.V,
                                List.of(0, 2, 5, 6)),
                        new LevelPayload.Word(1, LevelPayload.Direction.H,
                                List.of(1, 2, 3, 4))
                ),
                List.of("M", "K", "A", "L", "E", "S", "A"),
                List.of("A", "E", "A", "S", "K", "L", "M"),
                3, 8);
    }

    private void verifyNoWrites(String date) {
        verify(attempts).findByUserIdAndDateAndPuzzleIdAndRevisionAndRetryNumber(USER_ID, date, 1, 1, 0);
        verifyNoMoreInteractions(attempts);
        verifyNoInteractions(mongo, dailyStats, userStats);
    }
}
