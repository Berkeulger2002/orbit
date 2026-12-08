package com.bundle.orbit.admin;

import com.bundle.orbit.admin.levels.AdminLevelPublicationService;

import com.bundle.orbit.level.LevelDocument;
import com.bundle.orbit.level.LevelPayload;
import com.bundle.orbit.words.WordDocument;
import tools.jackson.databind.json.JsonMapper;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.AfterEach;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.query.Criteria;
import org.springframework.data.mongodb.core.query.Query;
import org.springframework.data.mongodb.core.query.Update;
import org.springframework.http.HttpStatus;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;

import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.UUID;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import org.springframework.web.server.ResponseStatusException;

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

    @AfterEach
    void cleanIsolatedTestDatabase() {
        mongoTemplate.getDb().drop();
    }

    @Test
    void publishesStandbyAndArchivesPreviousRevision() {
        String date = LocalDate.now(ZoneId.of("Europe/Istanbul"))
                .plusDays(10)
                .toString();

        LevelDocument firstStandby = standby(101L);
        approveFixtureWords(firstStandby);
        mongoTemplate.insert(firstStandby);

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
                new Query(Criteria.where("date").is(date)
                        .and("langCode").is("tr")
                        .and("status").is(LevelDocument.Status.APPROVED)),
                LevelDocument.class
        );

        assertNotNull(current);
        assertEquals(2, current.revision());
        assertEquals(102L, current.seed());
        assertEquals("shuffle", current.generation().method());
        assertEquals("mixed-v4", current.generation().generatorVersion());
        assertNotNull(current.usedWords());
        assertEquals(current.words().size(), current.usedWords().size());

        Query historyQuery = new Query(
                Criteria.where("date").is(date)
                        .and("langCode").is("tr")
                        .and("revision").is(1)
                        .and("status").is(LevelDocument.Status.RETIRED)
        );

        LevelDocument history = mongoTemplate.findOne(
                historyQuery,
                LevelDocument.class
        );

        assertNotNull(history);
        assertEquals(1, history.revision());
        assertEquals(first.puzzleId(), history.payload().puzzleId());
        assertEquals(2, mongoTemplate.count(dayQuery, LevelDocument.class));

        assertEquals(
                0,
                mongoTemplate.count(new Query(Criteria.where("date").is(null)),
                        LevelDocument.class)
        );

        mongoTemplate.insert(standby(103L));
        AdminLevelPublicationService.PublicationResult third =
                publicationService.publish(date, "tr", false, "local-test");
        assertEquals(first.puzzleId(), third.puzzleId());
        assertEquals(3, third.revision());
        assertEquals(3, mongoTemplate.count(dayQuery, LevelDocument.class));
        LevelDocument newest = mongoTemplate.findOne(
                new Query(Criteria.where("date").is(date)
                        .and("langCode").is("tr")
                        .and("status").is(LevelDocument.Status.APPROVED)),
                LevelDocument.class);
        assertNotNull(newest);
        assertEquals(103L, newest.seed());

        LevelDocument invalid = mongoTemplate.insert(standby(104L));
        mongoTemplate.updateFirst(new Query(Criteria.where("_id").is(invalid.id())),
                new Update().set("par", 10), LevelDocument.class);
        String nextDate = LocalDate.parse(date).plusDays(1).toString();
        ResponseStatusException rejected = assertThrows(
                ResponseStatusException.class,
                () -> publicationService.publish(nextDate, "tr", false,
                        "local-test"));
        assertEquals(HttpStatus.CONFLICT, rejected.getStatusCode());
        assertEquals(0, mongoTemplate.count(new Query(
                Criteria.where("date").is(nextDate)), LevelDocument.class));
        assertNotNull(mongoTemplate.findById(invalid.id(), LevelDocument.class));
    }

    @Test
    void rejectsStandbyContainingBlockedWord() {
        LevelDocument candidate = standby(201L);
        approveFixtureWords(candidate);
        mongoTemplate.insert(candidate);
        String blockedWord = usedWords(candidate).getFirst();
        mongoTemplate.updateFirst(Query.query(Criteria.where("word").is(blockedWord)),
                new Update().set("status", "blocked"), WordDocument.class);
        String date = LocalDate.now(ZoneId.of("Europe/Istanbul"))
                .plusDays(2).toString();
        ResponseStatusException rejected = assertThrows(ResponseStatusException.class,
                () -> publicationService.publish(date, "tr", false, "local-test"));
        assertEquals(HttpStatus.CONFLICT, rejected.getStatusCode());
        assertEquals(0, mongoTemplate.count(Query.query(Criteria.where("date").is(date)),
                LevelDocument.class));
    }

    private List<String> usedWords(LevelDocument level) {
        return level.words().stream().map(word -> word.cells().stream()
                .map(level.solution()::get).reduce("", String::concat)).toList();
    }

    private void approveFixtureWords(LevelDocument level) {
        for (String word : usedWords(level)) {
            mongoTemplate.insert(new WordDocument("tr:" + word, word, "tr",
                    word.length(), null, 1, null, "ok", null, "fixture",
                    Instant.now()));
        }
    }

    private LevelDocument standby(Long seed) {
        LevelPayload board;
        try {
            board = JsonMapper.builder().build().readValue(
                    Files.readString(Path.of("src/test/resources/release-level.json")),
                    LevelPayload.class);
        } catch (Exception exception) {
            throw new IllegalStateException("Test bölümü okunamadı.", exception);
        }
        return new LevelDocument(
                null,
                null,
                "tr",
                0,
                0,
                1,
                board.templateId(),
                board.cols(),
                board.rows(),
                board.cells(),
                board.words(),
                board.solution(),
                board.start(),
                board.par(),
                board.budget(),
                new LevelDocument.Difficulty(3, board.cells().size(), 1.0, 0, 0),
                "local-test",
                seed,
                LevelDocument.Status.APPROVED,
                Instant.now(),
                Instant.now(),
                "local-test",
                new LevelDocument.Generation("shuffle", "mixed-v4", 2,
                        Instant.parse("2026-12-03T00:00:00Z"))
        );
    }
}
