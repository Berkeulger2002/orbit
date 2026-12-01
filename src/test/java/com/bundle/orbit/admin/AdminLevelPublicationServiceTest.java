package com.bundle.orbit.admin;

import com.bundle.orbit.admin.levels.AdminLevelPublicationService;

import com.bundle.orbit.level.LevelDocument;
import com.bundle.orbit.level.LevelHistoryDocument;
import com.bundle.orbit.level.LevelPayload;
import com.bundle.orbit.level.StandbyLevelDocument;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.query.Criteria;
import org.springframework.data.mongodb.core.query.Query;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;

import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.NONE)
@ActiveProfiles("test")
class AdminLevelPublicationServiceTest {

    private static final String TEST_DATABASE =
            "orbit_admin_test_" + UUID.randomUUID().toString().replace("-", "");

    @DynamicPropertySource
    static void mongoProperties(DynamicPropertyRegistry registry) {
        registry.add(
                "spring.mongodb.uri",
                () -> "mongodb://127.0.0.1:27019/"
                        + TEST_DATABASE
                        + "?replicaSet=rsOrbit&directConnection=true"
        );
    }

    @Autowired
    private MongoTemplate mongoTemplate;

    @Autowired
    private AdminLevelPublicationService publicationService;

    @Test
    void publishesStandbyAndArchivesPreviousRevision() {
        String date = LocalDate.now(ZoneId.of("Europe/Istanbul"))
                .plusDays(10)
                .toString();

        mongoTemplate.insert(standby(101L));

        AdminLevelPublicationService.PublicationResult first =
                publicationService.publish(date, "tr", false, "local-test");

        assertEquals(1, first.puzzleId());
        assertEquals(1, first.revision());
        assertEquals(false, first.replaced());

        mongoTemplate.insert(standby(102L));

        AdminLevelPublicationService.PublicationResult second =
                publicationService.publish(date, "tr", false, "local-test");

        assertEquals(first.puzzleId(), second.puzzleId());
        assertEquals(2, second.revision());
        assertEquals(true, second.replaced());

        Query dayQuery = new Query(
                Criteria.where("date").is(date)
                        .and("langCode").is("tr")
        );

        LevelDocument current = mongoTemplate.findOne(
                dayQuery,
                LevelDocument.class
        );

        assertNotNull(current);
        assertEquals(2, current.revision());
        assertEquals(102L, current.seed());

        Query historyQuery = new Query(
                Criteria.where("date").is(date)
                        .and("langCode").is("tr")
                        .and("revision").is(1)
        );

        LevelHistoryDocument history = mongoTemplate.findOne(
                historyQuery,
                LevelHistoryDocument.class
        );

        assertNotNull(history);
        assertEquals(1, history.revision());
        assertEquals(first.puzzleId(), history.payload().puzzleId());

        assertEquals(
                0,
                mongoTemplate.count(new Query(), StandbyLevelDocument.class)
        );
    }

    private StandbyLevelDocument standby(Long seed) {
        return new StandbyLevelDocument(
                null,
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
                8,
                new LevelDocument.Difficulty(3, 7, 1.0, 0, 0),
                "local-test",
                seed,
                Instant.now(),
                Instant.now(),
                "local-test"
        );
    }
}