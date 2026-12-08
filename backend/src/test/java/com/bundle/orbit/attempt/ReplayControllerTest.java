package com.bundle.orbit.attempt;

import com.bundle.orbit.attempt.retry.ReplayController;
import com.bundle.orbit.attempt.retry.ReplayRunRepository;
import com.bundle.orbit.attempt.retry.ReplayService;
import com.bundle.orbit.auth.GuestAuthorizationService;
import com.bundle.orbit.level.LevelDocument;
import com.bundle.orbit.level.LevelPayload;
import com.bundle.orbit.level.persistence.LevelRepository;
import org.bson.Document;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.ArgumentCaptor;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;

import java.time.LocalDate;
import java.time.ZoneId;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class ReplayControllerTest {

    private static final String USER_ID = "test-user";
    private final ReplayRunRepository runs = mock(ReplayRunRepository.class);
    private final LevelRepository levels = mock(LevelRepository.class);
    private final GuestAuthorizationService authorization =
            mock(GuestAuthorizationService.class);

    @ParameterizedTest
    @ValueSource(strings = {"SOLVED", "SOLVED_EXTRA", "LOST"})
    void aCompletedFirstRunCanStartAReplay(String firstStatus) {
        String date = today();
        ReplayController controller = controllerFor(date);
        Document first = run(date, 0, firstStatus, 2);
        when(runs.findRun(USER_ID, date, 7, 2, 0)).thenReturn(first);

        ReplayService.Run replay = controller.start(null, request(date));

        assertEquals(1, replay.retryNumber());
        assertEquals("PLAYING", replay.status());
        ArgumentCaptor<Document> inserted = ArgumentCaptor.forClass(Document.class);
        verify(runs).insert(inserted.capture());
        assertEquals(RunIds.key(USER_ID, date, 7, 2, 1),
                inserted.getValue().getString("_id"));
        assertEquals(1, inserted.getValue().getInteger("retryNumber"));
        assertEquals(firstStatus,
                first.get("result", Document.class).getString("status"));
    }

    @Test
    void aSolvedReplayDoesNotBlockAnotherReplay() {
        String date = today();
        ReplayController controller = controllerFor(date);
        when(runs.findRun(USER_ID, date, 7, 2, 0))
                .thenReturn(run(date, 0, "LOST", 2));
        when(runs.latest(USER_ID, date, 7, 2))
                .thenReturn(run(date, 1, "SOLVED", 2));

        ReplayService.Run replay = controller.start(null, request(date));

        assertEquals(2, replay.retryNumber());
        ArgumentCaptor<Document> inserted = ArgumentCaptor.forClass(Document.class);
        verify(runs).insert(inserted.capture());
        assertEquals(2, inserted.getValue().getInteger("retryNumber"));
    }

    @Test
    void reopeningTheArchiveResumesThePlayingReplay() {
        String date = today();
        ReplayController controller = controllerFor(date);
        when(runs.findRun(USER_ID, date, 7, 2, 0))
                .thenReturn(run(date, 0, "SOLVED", 2));
        when(runs.latest(USER_ID, date, 7, 2))
                .thenReturn(run(date, 1, "PLAYING", 2));

        ReplayService.Run replay = controller.start(null, request(date));

        assertEquals(1, replay.retryNumber());
        assertEquals("PLAYING", replay.status());
        verify(runs, never()).insert(org.mockito.ArgumentMatchers.any(Document.class));
    }

    @Test
    void aPlayingFirstRunCannotStartAReplay() {
        String date = today();
        ReplayController controller = controllerFor(date);
        when(runs.findRun(USER_ID, date, 7, 2, 0))
                .thenReturn(run(date, 0, "PLAYING", 2));

        ResponseStatusException error = assertThrows(
                ResponseStatusException.class,
                () -> controller.start(null, request(date))
        );

        assertEquals(HttpStatus.CONFLICT, error.getStatusCode());
        verify(runs, never()).insert(org.mockito.ArgumentMatchers.any(Document.class));
    }

    @Test
    void anOldRevisionCannotStartAReplayOfTheCurrentLevel() {
        String date = today();
        ReplayController controller = controllerFor(date);
        when(runs.findRun(USER_ID, date, 7, 2, 0))
                .thenReturn(run(date, 0, "SOLVED", 1));

        ResponseStatusException error = assertThrows(
                ResponseStatusException.class,
                () -> controller.start(null, request(date))
        );

        assertEquals(HttpStatus.CONFLICT, error.getStatusCode());
        verify(runs, never()).insert(org.mockito.ArgumentMatchers.any(Document.class));
    }

    private ReplayController controllerFor(String date) {
        LevelDocument active = mock(LevelDocument.class);
        LevelPayload payload = mock(LevelPayload.class);
        when(payload.puzzleId()).thenReturn(7);
        when(payload.revision()).thenReturn(2);
        when(active.payload()).thenReturn(payload);
        when(levels.findByDateAndLangCodeAndStatus(date, "tr",
                LevelDocument.Status.APPROVED)).thenReturn(Optional.of(active));
        return new ReplayController(new ReplayService(runs, levels, authorization));
    }

    private ReplayService.StartRequest request(String date) {
        return new ReplayService.StartRequest(USER_ID, date, 7, 2);
    }

    private Document run(String date, int retryNumber, String status,
            int revision) {
        return new Document("_id", USER_ID + ":" + date + ":" + retryNumber)
                .append("userId", USER_ID)
                .append("date", date)
                .append("puzzleId", 7)
                .append("revision", revision)
                .append("retryNumber", retryNumber)
                .append("result", new Document("status", status)
                        .append("verified", true));
    }

    private String today() {
        return LocalDate.now(ZoneId.of("Europe/Istanbul")).toString();
    }
}
