package com.bundle.orbit.level;

import com.bundle.orbit.attempt.persistence.RunRepository;
import com.bundle.orbit.attempt.play.AttemptResultService;
import com.bundle.orbit.attempt.play.AttemptStartService;
import com.bundle.orbit.attempt.play.ResultRequest;
import com.bundle.orbit.attempt.play.StartRequest;
import com.bundle.orbit.config.GameDateWindow;
import com.bundle.orbit.level.persistence.LevelRepository;
import com.bundle.orbit.level.service.LevelService;
import com.bundle.orbit.stats.daily.DailyStatsService;
import com.bundle.orbit.stats.user.UserStatsService;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.Test;
import org.springframework.data.mongodb.MongoTransactionManager;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;
import tools.jackson.databind.json.JsonMapper;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class GameDateWindowTest {
    @Test
    void dailyWindowIncludesTodayAndYesterdayAcrossYearBoundary() {
        LocalDate today = LocalDate.of(2027, 1, 1);
        assertTrue(GameDateWindow.isDailyDate(today, today));
        assertTrue(GameDateWindow.isDailyDate(today.minusDays(1), today));
        assertFalse(GameDateWindow.isDailyDate(today.minusDays(2), today));
        assertFalse(GameDateWindow.isDailyDate(today.plusDays(1), today));
    }

    @Test
    void oldDayNeedsExplicitArchivePath() throws Exception {
        LocalDate old = GameDateWindow.today().minusDays(7);
        LevelRepository levels = mock(LevelRepository.class);
        LevelService levelService = new LevelService(levels);
        assertThrows(LevelService.NoLevelException.class,
                () -> levelService.forDate(old, "tr"));

        LevelPayload fixture = JsonMapper.builder().build().readValue(
                Files.readString(Path.of("src/test/resources/release-level.json")),
                LevelPayload.class);
        LevelDocument document = mock(LevelDocument.class);
        when(document.payload()).thenReturn(fixture.withDate(old.toString()));
        when(levels.findByDateAndLangCodeAndStatus(old.toString(), "tr",
                LevelDocument.Status.APPROVED)).thenReturn(Optional.of(document));
        assertEquals(old.toString(), levelService.forArchiveDate(old, "tr")
                .level().date());

        MongoTransactionManager transactions = mock(MongoTransactionManager.class);
        AttemptStartService starts = new AttemptStartService(
                mock(RunRepository.class), levels,
                mock(DailyStatsService.class), transactions);
        ResponseStatusException startError = assertThrows(
                ResponseStatusException.class,
                () -> starts.start(new StartRequest("player", old.toString(),
                        1, "test", "test")));
        assertEquals(HttpStatus.NOT_FOUND, startError.getStatusCode());

        AttemptResultService results = new AttemptResultService(
                mock(RunRepository.class), levels, mock(MongoTemplate.class),
                mock(DailyStatsService.class), mock(UserStatsService.class),
                transactions);
        ResponseStatusException resultError = assertThrows(
                ResponseStatusException.class,
                () -> results.submit(new ResultRequest("player",
                        old.toString(), 1, 1, List.of(), 0,
                        ResultRequest.Outcome.LOST, 0, "test", "test")));
        assertEquals(HttpStatus.NOT_FOUND, resultError.getStatusCode());
    }
}
