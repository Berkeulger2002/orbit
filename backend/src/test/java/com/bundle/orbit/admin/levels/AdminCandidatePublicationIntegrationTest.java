package com.bundle.orbit.admin.levels;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;

import com.bundle.orbit.config.GameTime;
import com.bundle.orbit.level.LevelDocument;
import com.bundle.orbit.level.LevelPayload;
import com.bundle.orbit.words.WordDocument;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.core.io.ClassPathResource;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.web.server.ResponseStatusException;
import tools.jackson.databind.json.JsonMapper;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.NONE)
class AdminCandidatePublicationIntegrationTest {
    private static final String DATABASE = "orbit_candidate_test_"
            + UUID.randomUUID().toString().replace("-", "");
    @DynamicPropertySource
    static void mongoProperties(DynamicPropertyRegistry registry) {
        registry.add("spring.mongodb.uri", () -> "mongodb://127.0.0.1:27019/"
                + DATABASE + "?replicaSet=rsOrbit&directConnection=true");
    }

    @Autowired AdminLevelPublicationService service;
    @Autowired AdminStandbyLevelService standbyService;
    @Autowired MongoTemplate mongo;

    @AfterEach
    void clean() { mongo.getDb().drop(); }

    @Test
    void publishesCandidateWithoutLeavingSpare() throws Exception {
        LevelPayload board = fixture();
        seedWords(board);
        String date = LocalDate.now(GameTime.ZONE).plusDays(1).toString();
        var result = service.publishCandidate(date, false, request(board, board.par(), date));
        assertEquals(date, result.date());
        List<LevelDocument> levels = mongo.findAll(LevelDocument.class);
        assertEquals(1, levels.size());
        assertEquals(LevelDocument.Status.APPROVED, levels.get(0).status());
        assertEquals(date, levels.get(0).date());
    }

    @Test
    void rejectedParRollsBackDraftAndApproval() throws Exception {
        LevelPayload board = fixture();
        seedWords(board);
        String date = LocalDate.now(GameTime.ZONE).plusDays(1).toString();
        assertThrows(ResponseStatusException.class,
                () -> service.publishCandidate(date, false, request(board, board.par() + 1, date)));
        assertEquals(0, mongo.findAll(LevelDocument.class).size());
    }

    @Test
    void savedSpareCanBePublishedOnAnotherDay() throws Exception {
        LevelPayload board = fixture();
        seedWords(board);
        String today = LocalDate.now(GameTime.ZONE).toString();
        String originallyPlanned = LocalDate.now(GameTime.ZONE).plusDays(1).toString();
        LevelDocument spare = standbyService.create(request(board, board.par(), originallyPlanned));

        var result = service.publishStandby(today, false, spare.id());

        assertEquals(today, result.date());
        LevelDocument published = mongo.findById(spare.id(), LevelDocument.class);
        assertEquals(today, published.date());
        assertEquals(originallyPlanned, published.generation().targetDate());
    }

    @Test
    void retargetedSpareCannotReuseARecentlyPublishedWord() throws Exception {
        LevelPayload board = fixture();
        seedWords(board);
        String today = LocalDate.now(GameTime.ZONE).toString();
        String yesterday = LocalDate.now(GameTime.ZONE).minusDays(1).toString();
        mongo.insert(new LevelDocument(null, yesterday, "tr", 99, 1,
                board.schemaVersion(), board.templateId(), board.cols(), board.rows(),
                board.cells(), board.words(), board.solution(), board.start(),
                board.par(), board.budget(), null, "test", 99L,
                LevelDocument.Status.APPROVED, Instant.now(), Instant.now(), "test",
                new LevelDocument.Generation("test", "test", 0, Instant.now(), yesterday),
                AdminStandbyLevelService.usedWords(board.words(), board.solution())));
        LevelDocument spare = standbyService.create(request(board, board.par(),
                LocalDate.now(GameTime.ZONE).plusDays(1).toString()));

        ResponseStatusException rejected = assertThrows(ResponseStatusException.class,
                () -> service.publishStandby(today, false, spare.id()));

        assertEquals(409, rejected.getStatusCode().value());
        assertNull(mongo.findById(spare.id(), LevelDocument.class).date());
    }

    private LevelPayload fixture() throws Exception {
        String json = new String(new ClassPathResource("panel-candidate.json")
                .getInputStream().readAllBytes(), StandardCharsets.UTF_8);
        return JsonMapper.builder().build().readValue(json, LevelPayload.class);
    }

    private void seedWords(LevelPayload board) {
        for (LevelPayload.Word word : board.words()) {
            StringBuilder value = new StringBuilder();
            for (int id : word.cells()) value.append(board.solution().get(id));
            mongo.insert(new WordDocument(null, value.toString(), "tr",
                    value.length(), null, 1, null, "ok", null,
                    "test", Instant.now()));
        }
    }

    private CreateStandbyRequest request(LevelPayload board, int par, String date) {
        return new CreateStandbyRequest("tr", board.schemaVersion(),
                board.templateId(), board.cols(), board.rows(), board.cells(),
                board.words(), board.solution(), board.start(), par,
                par + 5, new LevelDocument.Difficulty(par,
                board.cells().size(), 1, 0, 0), "test", 1L,
                new LevelDocument.Generation("test", "test", 0, Instant.now(), date));
    }
}
