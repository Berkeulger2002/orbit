package com.bundle.orbit.attempt;

import com.bundle.orbit.attempt.play.AttemptResultService;
import com.bundle.orbit.attempt.play.AttemptStartService;
import com.bundle.orbit.attempt.play.ResultRequest;
import com.bundle.orbit.attempt.play.StartRequest;
import com.bundle.orbit.config.GameDateWindow;
import com.bundle.orbit.level.LevelDocument;
import com.bundle.orbit.level.LevelPayload;
import com.bundle.orbit.stats.daily.DailyStatsService;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.http.HttpStatus;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.web.server.ResponseStatusException;
import tools.jackson.databind.json.JsonMapper;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.NONE)
class ArchivePastPlayIntegrationTest {
    private static final String DATABASE = "orbit_archive_window_test_"
            + UUID.randomUUID().toString().replace("-", "");

    @DynamicPropertySource
    static void mongo(DynamicPropertyRegistry registry) {
        registry.add("spring.mongodb.uri", () ->
                "mongodb://127.0.0.1:27019/" + DATABASE
                        + "?replicaSet=rsOrbit&directConnection=true");
    }

    @Autowired MongoTemplate mongo;
    @Autowired AttemptStartService starts;
    @Autowired AttemptResultService results;
    @Autowired DailyStatsService dailyStats;

    @AfterEach
    void cleanIsolatedTestDatabase() {
        mongo.getDb().drop();
    }

    @Test
    void oldDayPlaysThroughArchiveWithoutOpeningDailyEndpoints()
            throws Exception {
        LocalDate old = GameDateWindow.today().minusDays(7);
        LevelPayload board = JsonMapper.builder().build().readValue(
                Files.readString(Path.of("src/test/resources/release-level.json")),
                LevelPayload.class);
        Instant now = Instant.now();
        mongo.insert(new LevelDocument(null, old.toString(), "tr", 1, 1,
                board.schemaVersion(), board.templateId(), board.cols(),
                board.rows(), board.cells(), board.words(), board.solution(),
                board.start(), board.par(), board.budget(), null, "test", 42L,
                LevelDocument.Status.APPROVED, now, now, "test"));

        StartRequest start = new StartRequest("archive-player",
                old.toString(), 1, "test", "test");
        assertEquals(HttpStatus.NOT_FOUND,
                assertThrows(ResponseStatusException.class,
                        () -> starts.start(start)).getStatusCode());
        starts.startArchive(start);

        List<List<Integer>> swaps = List.of(
                List.of(0, 12), List.of(1, 3), List.of(2, 4),
                List.of(3, 4), List.of(6, 13), List.of(7, 10),
                List.of(8, 13), List.of(10, 11), List.of(11, 12),
                List.of(12, 13), List.of(13, 16));
        ResultRequest result = new ResultRequest("archive-player",
                old.toString(), 1, 1, swaps, 0,
                ResultRequest.Outcome.SOLVED, 60, "test", "test");
        assertEquals(HttpStatus.NOT_FOUND,
                assertThrows(ResponseStatusException.class,
                        () -> results.submit(result)).getStatusCode());
        assertTrue(results.submitArchive(result).accepted());
        assertFalse(results.submitArchive(result).accepted());
        assertEquals(1, dailyStats.getForDate(old.toString(), "tr").finished());
    }
}
