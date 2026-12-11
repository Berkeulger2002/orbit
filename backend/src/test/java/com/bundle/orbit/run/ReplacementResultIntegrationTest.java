package com.bundle.orbit.run;

import com.bundle.orbit.run.RunDocument;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.bundle.orbit.run.AttemptResultService;
import com.bundle.orbit.level.LevelDocument;
import com.bundle.orbit.level.LevelPayload;
import com.bundle.orbit.stats.UserStatsDocument;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.List;
import java.util.UUID;
import org.bson.Document;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.NONE)
class ReplacementResultIntegrationTest {
    private static final String DATABASE = "orbit_replacement_test_"
            + UUID.randomUUID().toString().replace("-", "");
    private static final String USER = "replacement-test-user";

    @DynamicPropertySource
    static void mongo(DynamicPropertyRegistry registry) {
        registry.add("spring.mongodb.uri", () ->
                "mongodb://127.0.0.1:27019/" + DATABASE
                        + "?replicaSet=rsOrbit&directConnection=true");
    }

    @Autowired MongoTemplate mongo;
    @Autowired AttemptResultService results;

    @AfterEach
    void cleanTestDatabase() {
        mongo.getDb().drop();
    }

    @Test
    void newBoardResultDoesNotOverwriteRetiredBoardResult() {
        String date = LocalDate.now(ZoneId.of("Europe/Istanbul")).toString();
        mongo.insert(level(date, 14, 1, LevelDocument.Status.RETIRED));
        mongo.insert(level(date, 15, 2, LevelDocument.Status.APPROVED));
        mongo.insert(new Document("_id", USER + ":" + date + ":0")
                .append("userId", USER).append("date", date)
                .append("puzzleId", 14).append("revision", 1)
                .append("superseded", true)
                .append("result", new Document("status", "LOST")
                        .append("verified", true)), "runs");
        mongo.insert(new RunDocument(null, USER, date, 15, 2,
                RunDocument.Status.PLAYING, List.of(), 0, 8,
                0, null, "web", "test", Instant.now(), null));

        var response = results.submit(new AttemptResultService.ResultRequest(USER, date, 15, 2,
                List.of(List.of(3, 5), List.of(1, 4), List.of(0, 6)),
                0, AttemptResultService.ResultRequest.Outcome.SOLVED, 45, "web", "test"));

        assertTrue(response.accepted());
        assertTrue(response.verified());
        Document retiredRun = mongo.findById(USER + ":" + date + ":0",
                Document.class, "runs");
        Document currentRun = mongo.findById(RunDocument.key(USER, date, 2),
                Document.class, "runs");
        assertNotNull(retiredRun);
        assertNotNull(currentRun);
        assertEquals("LOST", retiredRun.get("result", Document.class)
                .getString("status"));
        assertEquals("SOLVED", currentRun.get("result", Document.class)
                .getString("status"));
        UserStatsDocument stats = mongo.findOne(
                new org.springframework.data.mongodb.core.query.Query(
                        org.springframework.data.mongodb.core.query.Criteria
                                .where("_id").is(USER)), UserStatsDocument.class);
        assertNotNull(stats);
        assertEquals(1, stats.played());
        assertEquals(1, stats.solved());
    }

    private LevelDocument level(String date, int puzzleId, int revision,
                                LevelDocument.Status status) {
        List<LevelPayload.Cell> cells = List.of(
                new LevelPayload.Cell(0, 1, 0),
                new LevelPayload.Cell(1, 0, 1),
                new LevelPayload.Cell(2, 1, 1),
                new LevelPayload.Cell(3, 2, 1),
                new LevelPayload.Cell(4, 3, 1),
                new LevelPayload.Cell(5, 1, 2),
                new LevelPayload.Cell(6, 1, 3));
        List<LevelPayload.Word> words = List.of(
                new LevelPayload.Word(0, LevelPayload.Direction.V,
                        List.of(0, 2, 5, 6)),
                new LevelPayload.Word(1, LevelPayload.Direction.H,
                        List.of(1, 2, 3, 4)));
        return new LevelDocument(null, date, "tr", puzzleId, revision, 1, "plus",
                4, 4, cells, words,
                List.of("M", "K", "A", "L", "E", "S", "A"),
                List.of("A", "E", "A", "S", "K", "L", "M"),
                3, 8, null, "test", null, status,
                Instant.now(), Instant.now(), "test");
    }
}
