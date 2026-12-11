package com.bundle.orbit.admin;

import com.bundle.orbit.admin.levels.AdminLevelPublicationService;
import com.bundle.orbit.run.RunDocument;
import com.bundle.orbit.run.AttemptResultService;
import com.bundle.orbit.run.AttemptStartService;
import com.bundle.orbit.config.GameTime;
import com.bundle.orbit.level.LevelDocument;
import com.bundle.orbit.level.LevelPayload;
import com.bundle.orbit.words.WordDocument;
import com.bundle.orbit.stats.daily.DailyStatsService;
import com.bundle.orbit.stats.user.UserStatsService;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.AfterEach;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.query.Criteria;
import org.springframework.data.mongodb.core.query.Query;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import tools.jackson.databind.json.JsonMapper;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.NONE)
class AdminLevelEmergencyReplacementTest {
    private static final String TEST_DATABASE = "orbit_emergency_test_"
            + UUID.randomUUID().toString().replace("-", "");

    @DynamicPropertySource
    static void mongoProperties(DynamicPropertyRegistry registry) {
        registry.add("spring.mongodb.uri",
                () -> "mongodb://127.0.0.1:27019/" + TEST_DATABASE
                        + "?replicaSet=rsOrbit&directConnection=true");
    }

    @Autowired MongoTemplate mongo;
    @Autowired AdminLevelPublicationService publication;
    @Autowired AttemptStartService startService;
    @Autowired AttemptResultService resultService;
    @Autowired DailyStatsService dailyStats;
    @Autowired UserStatsService userStats;

    @AfterEach
    void cleanIsolatedTestDatabase() {
        mongo.getDb().drop();
    }

    @Test
    void preservesOldRunsAndCountsOnlyNewRevision() throws Exception {
        String date = LocalDate.now(GameTime.ZONE).toString();
        LevelDocument firstStandby = standby(1L);
        for (LevelPayload.Word entry : firstStandby.words()) {
            String word = entry.cells().stream().map(firstStandby.solution()::get)
                    .reduce("", String::concat);
            mongo.insert(new WordDocument(null, word, "tr", word.length(),
                    null, 1, null, "ok", null, "fixture", Instant.now()));
        }
        mongo.insert(firstStandby);
        var first = publication.publish(date, "tr", false, "admin-panel");

        String userId = "affected-player";
        mongo.insert(new RunDocument(null, userId, date,
                first.puzzleId(), first.revision(), RunDocument.Status.SOLVED,
                List.of(), 0, 5, 60, true, "test", "test",
                Instant.now(), Instant.now()));
        mongo.insert(new RunDocument(null, "unfinished-player", date,
                first.puzzleId(), first.revision(), RunDocument.Status.PLAYING,
                List.of(), 0, 16, 0, null, "test", "test",
                Instant.now(), null));
        dailyStats.recordStart(date, "tr");
        dailyStats.recordStart(date, "tr");
        dailyStats.recordVerifiedResult(date, "tr", RunDocument.Status.SOLVED, 5);
        userStats.recordVerifiedResult(userId, date, RunDocument.Status.SOLVED, 5);
        assertEquals(1, userStats.getForUser(userId).played());

        mongo.insert(standby(2L));
        var second = publication.publish(date, "tr", true, "admin-panel");
        assertEquals(first.puzzleId(), second.puzzleId());
        assertEquals(2, second.revision());

        Query oldRuns = new Query(Criteria.where("date").is(date)
                .and("revision").is(1));
        assertEquals(2, mongo.count(oldRuns, RunDocument.class));
        assertEquals(2, mongo.count(new Query(Criteria.where("date").is(date)
                .and("revision").is(1).and("superseded").is(true)),
                RunDocument.class));
        assertNotNull(mongo.findOne(new Query(Criteria.where("date").is(date)
                .and("revision").is(1)
                .and("status").is(LevelDocument.Status.RETIRED)),
                LevelDocument.class));
        assertEquals(0, dailyStats.getForDate(date, "tr").started());
        assertEquals(0, dailyStats.getForDate(date, "tr").finished());
        assertEquals(0, userStats.getForUser(userId).played());

        List<List<Integer>> swaps = List.of(
                List.of(0, 12), List.of(1, 3), List.of(2, 4),
                List.of(3, 4), List.of(6, 13), List.of(7, 10),
                List.of(8, 13), List.of(10, 11), List.of(11, 12),
                List.of(12, 13), List.of(13, 16));
        AttemptResultService.ResultRequest stale = new AttemptResultService.ResultRequest(userId, date,
                first.puzzleId(), first.revision(), swaps, 0,
                AttemptResultService.ResultRequest.Outcome.SOLVED, 70, "test", "test");
        assertFalse(resultService.submit(stale).accepted());
        assertEquals(0, dailyStats.getForDate(date, "tr").finished());

        startService.start(new AttemptStartService.StartRequest(userId, date,
                second.puzzleId(), "test", "test"));
        assertEquals(1, dailyStats.getForDate(date, "tr").started());
        AttemptResultService.ResultRequest result = new AttemptResultService.ResultRequest(userId, date,
                second.puzzleId(), second.revision(), swaps, 0,
                AttemptResultService.ResultRequest.Outcome.SOLVED, 70, "test", "test");
        assertTrue(resultService.submit(result).accepted());
        assertFalse(resultService.submit(result).accepted());
        assertEquals(1, dailyStats.getForDate(date, "tr").finished());
        assertEquals(1, userStats.getForUser(userId).played());
        assertEquals(3, mongo.count(new Query(Criteria.where("date").is(date)),
                RunDocument.class));
    }

    private static LevelDocument standby(long seed) throws Exception {
        LevelPayload board = JsonMapper.builder().build().readValue(
                Files.readString(Path.of("src/test/resources/release-level.json")),
                LevelPayload.class);
        Instant now = Instant.now();
        return new LevelDocument(null, null, "tr", 0, 0,
                board.schemaVersion(), board.templateId(), board.cols(),
                board.rows(), board.cells(), board.words(), board.solution(),
                board.start(), board.par(), board.budget(), null, "test", seed,
                LevelDocument.Status.APPROVED, now, now, "admin-panel");
    }
}
