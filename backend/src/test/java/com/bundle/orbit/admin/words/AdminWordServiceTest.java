package com.bundle.orbit.admin.words;

import com.bundle.orbit.admin.words.AdminWordService.WordPageResponse;
import com.bundle.orbit.admin.words.AdminWordService.WordUsageResponse;
import com.bundle.orbit.words.WordDocument;
import com.bundle.orbit.level.LevelDocument;
import com.bundle.orbit.level.LevelPayload;
import com.bundle.orbit.config.GameTime;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;
import org.bson.types.ObjectId;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.http.HttpStatus;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.web.server.ResponseStatusException;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.NONE)
class AdminWordServiceTest {
    private static final String DATABASE = "orbit_admin_words_test_"
            + UUID.randomUUID().toString().replace("-", "");

    @DynamicPropertySource
    static void mongo(DynamicPropertyRegistry registry) {
        registry.add("spring.mongodb.uri", () ->
                "mongodb://127.0.0.1:27019/" + DATABASE
                        + "?replicaSet=rsOrbit&directConnection=true");
    }

    @Autowired MongoTemplate mongo;
    @Autowired AdminWordService words;

    @AfterEach
    void cleanIsolatedTestDatabase() {
        mongo.getDb().drop();
    }

    @Test
    void searchesFiltersAndChangesEditorDecision() {
        String ipekId = mongo.insert(word("İPEK", 1, "pending")).id();
        mongo.insert(word("IŞIK", 2, "pending"));

        WordPageResponse found = words.list("ipek", "pending", 1, 0, 20);
        assertEquals(1, found.total());
        assertEquals("İPEK", found.items().getFirst().word());
        assertEquals(0, words.list("ipek", "blocked", null, 0, 20).total());

        WordDocument blocked = words.setStatus(ipekId,
                new AdminWordService.StatusRequest("blocked", "Editör kararı"));
        assertEquals("blocked", blocked.status());
        assertEquals("Editör kararı", blocked.blockReason());
        assertEquals(1, words.list("ipek", "blocked", null, 0, 20).total());

        WordDocument approved = words.setStatus(ipekId,
                new AdminWordService.StatusRequest("ok", "yok sayılmalı"));
        assertEquals("ok", approved.status());
        assertNull(approved.blockReason());
        assertEquals(0, words.list("ipek", "blocked", null, 0, 20).total());
    }

    @Test
    void rejectsInvalidDecisionWithoutChangingWord() {
        String kalemId = mongo.insert(word("KALEM", 1, "pending")).id();
        ResponseStatusException invalid = assertThrows(
                ResponseStatusException.class,
                () -> words.setStatus(kalemId,
                        new AdminWordService.StatusRequest("blocked", " ")));
        assertEquals(HttpStatus.BAD_REQUEST, invalid.getStatusCode());
        assertEquals("pending", mongo.findById(kalemId,
                WordDocument.class).status());

        ResponseStatusException missing = assertThrows(
                ResponseStatusException.class,
                () -> words.setStatus(new ObjectId().toHexString(),
                        new AdminWordService.StatusRequest("ok", null)));
        assertEquals(HttpStatus.NOT_FOUND, missing.getStatusCode());
    }

    @Test
    void blockingWordWarnsAboutUpcomingLevelWithoutChangingSavedBoard() {
        String anaId = mongo.insert(word("ANA", 1, "ok")).id();
        LevelDocument level = mongo.insert(new LevelDocument(null,
                LocalDate.now(GameTime.ZONE).plusDays(2).toString(), "tr",
                42, 1, 1, "cross", 3, 1,
                List.of(new LevelPayload.Cell(0, 0, 0),
                        new LevelPayload.Cell(1, 1, 0),
                        new LevelPayload.Cell(2, 2, 0)),
                List.of(new LevelPayload.Word(0, LevelPayload.Direction.H,
                        List.of(0, 1, 2))),
                List.of("A", "N", "A"), List.of("N", "A", "A"),
                2, 7, null, "fixture", 1L, LevelDocument.Status.APPROVED,
                Instant.now(), Instant.now(), "test", null,
                List.of("ANA")));
        WordUsageResponse usage = words.usage(anaId);
        assertEquals(1, usage.upcomingDates().size());
        words.setStatus(anaId,
                new AdminWordService.StatusRequest("blocked", "Uygunsuz"));
        assertEquals(List.of("A", "N", "A"),
                mongo.findById(level.id(), LevelDocument.class).solution());
    }

    private WordDocument word(String text, int tier, String status) {
        return new WordDocument(null, text, "tr", text.length(),
                100, tier, "noun", status, null, "fixture", Instant.now());
    }
}
