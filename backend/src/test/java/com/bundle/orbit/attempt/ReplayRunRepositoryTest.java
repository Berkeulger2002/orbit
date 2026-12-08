package com.bundle.orbit.attempt;

import com.bundle.orbit.attempt.retry.ReplayRunRepository;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.bson.Document;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.AfterEach;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.NONE)
class ReplayRunRepositoryTest {
    private static final String TEST_DATABASE = "orbit_replay_repo_test_"
            + UUID.randomUUID().toString().replace("-", "");

    @DynamicPropertySource
    static void mongoProperties(DynamicPropertyRegistry registry) {
        registry.add("spring.mongodb.uri",
                () -> "mongodb://127.0.0.1:27019/" + TEST_DATABASE
                        + "?replicaSet=rsOrbit&directConnection=true");
    }

    @Autowired private ReplayRunRepository runs;
    @Autowired private MongoTemplate mongo;

    @AfterEach
    void cleanIsolatedTestDatabase() {
        mongo.getDb().drop();
    }

    @Test
    void firstCompletedReplayResultCannotBeOverwritten() {
        String user = "replay-" + UUID.randomUUID();
        String date = "2026-11-16";
        String id = RunIds.key(user, date, 7, 2, 1);
        runs.insert(new Document("_id", id)
                .append("userId", user).append("date", date)
                .append("puzzleId", 7).append("revision", 2)
                .append("retryNumber", 1)
                .append("result", new Document("status", "PLAYING")));

        assertNotNull(runs.findRun(user, date, 7, 2, 1));
        assertEquals(id, runs.latest(user, date, 7, 2).getString("_id"));
        assertNotNull(runs.completeIfPlaying(id, "SOLVED", List.of(List.of(1, 2)),
                0, 4, 12, Instant.now()));
        assertNull(runs.completeIfPlaying(id, "LOST", List.of(),
                0, 0, 13, Instant.now()));
        assertEquals("SOLVED", runs.findById(id).get("result", Document.class)
                .getString("status"));
        assertEquals(1, runs.countCompleted(user));
        assertEquals(1, runs.countSolved(user));
    }
}
