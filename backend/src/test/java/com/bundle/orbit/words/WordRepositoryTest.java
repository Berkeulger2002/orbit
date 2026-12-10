package com.bundle.orbit.words;

import com.bundle.orbit.words.persistence.WordRepository;
import java.time.Instant;
import java.util.UUID;
import org.bson.types.ObjectId;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.NONE)
class WordRepositoryTest {
    private static final String DATABASE = "orbit_words_test_"
            + UUID.randomUUID().toString().replace("-", "");

    @DynamicPropertySource
    static void mongo(DynamicPropertyRegistry registry) {
        registry.add("spring.mongodb.uri", () ->
                "mongodb://127.0.0.1:27019/" + DATABASE
                        + "?replicaSet=rsOrbit&directConnection=true");
    }

    @Autowired MongoTemplate mongo;
    @Autowired WordRepository words;

    @AfterEach
    void cleanIsolatedTestDatabase() {
        mongo.getDb().drop();
    }

    @Test
    void readsWordAndEditorFields() {
        WordDocument word = new WordDocument(null, "İPEK", "tr",
                4, 123, 1, "noun", "blocked", "editor decision",
                "fixture", Instant.now());
        WordDocument inserted = mongo.insert(word);

        WordDocument saved = words.find(inserted.id());
        assertEquals(inserted.id(), saved.id());
        assertTrue(ObjectId.isValid(saved.id()));
        assertTrue(mongo.getCollection("words").find().first().get("_id") instanceof ObjectId);
        assertEquals(4, saved.length());
        assertEquals(123, saved.rank());
        assertEquals("blocked", saved.status());
        assertEquals("editor decision", saved.blockReason());
        assertNull(words.find(new ObjectId().toHexString()));
    }
}
