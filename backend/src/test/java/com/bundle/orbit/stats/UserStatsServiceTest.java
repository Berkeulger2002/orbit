package com.bundle.orbit.stats;

import com.bundle.orbit.run.persistence.RunDocument;
import org.bson.Document;
import com.bundle.orbit.stats.user.UserStatsService;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.AfterEach;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;

import java.time.LocalDate;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.NONE)
class UserStatsServiceTest {
    private static final String TEST_DATABASE = "orbit_user_stats_test_"
            + UUID.randomUUID().toString().replace("-", "");

    @DynamicPropertySource
    static void mongoProperties(DynamicPropertyRegistry registry) {
        registry.add("spring.mongodb.uri",
                () -> "mongodb://127.0.0.1:27019/" + TEST_DATABASE
                        + "?replicaSet=rsOrbit&directConnection=true");
    }

    @Autowired
    private UserStatsService stats;
    @Autowired
    private MongoTemplate mongo;

    @AfterEach
    void cleanIsolatedTestDatabase() {
        mongo.getDb().drop();
    }

    @Test
    void consecutiveVerifiedResultsUpdateCountsAndStreak() {
        String user = "user-" + UUID.randomUUID();
        LocalDate second = LocalDate.now();
        stats.recordVerifiedResult(user, second.minusDays(1).toString(),
                RunDocument.Status.SOLVED, 4);
        stats.recordVerifiedResult(user, second.toString(),
                RunDocument.Status.SOLVED_EXTRA, 0);

        UserStatsDocument saved = stats.getForUser(user);
        assertEquals(2, saved.played());
        assertEquals(2, saved.solved());
        assertEquals(2, saved.currentStreak());
        assertEquals(2, saved.bestStreak());
        assertEquals(1, saved.distribution().get("4"));
        assertEquals(1, saved.distribution().get("extra"));

        Document stored = mongo.getDb().getCollection("users")
                .find(new Document("_id", user)).first();
        assertInstanceOf(Integer.class, stored.get("played"));
        assertInstanceOf(Integer.class, stored.get("solved"));
        assertInstanceOf(Integer.class, stored.get("currentStreak"));
        assertInstanceOf(Integer.class, stored.get("bestStreak"));
        assertInstanceOf(Integer.class, stored.get("distribution", Document.class).get("4"));
    }

    @Test
    void rebuildingSummaryWritesInt32Counters() {
        String user = "user-" + UUID.randomUUID();
        stats.rebuild(user);

        Document stored = mongo.getDb().getCollection("users")
                .find(new Document("_id", user)).first();
        assertInstanceOf(Integer.class, stored.get("played"));
        assertInstanceOf(Integer.class, stored.get("solved"));
        assertInstanceOf(Integer.class, stored.get("currentStreak"));
        assertInstanceOf(Integer.class, stored.get("bestStreak"));
        stored.get("distribution", Document.class).values()
                .forEach(value -> assertInstanceOf(Integer.class, value));
    }
}
