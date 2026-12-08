package com.bundle.orbit.attempt;

import java.util.List;
import org.bson.Document;
import org.junit.jupiter.api.Test;
import org.springframework.data.mongodb.core.convert.MappingMongoConverter;
import org.springframework.data.mongodb.core.convert.MongoCustomConversions;
import org.springframework.data.mongodb.core.convert.NoOpDbRefResolver;
import org.springframework.data.mongodb.core.mapping.MongoMappingContext;

import static org.junit.jupiter.api.Assertions.*;

import com.bundle.orbit.attempt.RunDocument;

class RunDocumentMappingTest {
    @Test
    void firstRunHasCompositeIdAndNestedResult() throws Exception {
        MongoMappingContext context = new MongoMappingContext();
        MongoCustomConversions conversions = new MongoCustomConversions(List.of());
        context.setSimpleTypeHolder(conversions.getSimpleTypeHolder());
        context.afterPropertiesSet();
        MappingMongoConverter converter = new MappingMongoConverter(
                NoOpDbRefResolver.INSTANCE, context);
        converter.setCustomConversions(conversions);
        converter.afterPropertiesSet();

        RunDocument attempt = new RunDocument(null, "guest-1",
                "2026-11-29", 9, 1, RunDocument.Status.SOLVED,
                List.of(List.of(0, 1)), 0, 3, 45, true,
                "web", "test", null, null);
        Document stored = new Document();
        converter.write(attempt, stored);

        assertEquals("guest-1:2026-11-29:9:1:0", stored.getString("_id"));
        assertEquals(0, stored.getInteger("retryNumber"));
        assertFalse(stored.containsKey("status"));
        assertEquals("SOLVED", stored.get("result", Document.class).getString("status"));
        assertEquals(3, stored.get("result", Document.class).getInteger("movesLeft"));

        RunDocument restored = converter.read(RunDocument.class, stored);
        assertEquals(RunDocument.Status.SOLVED, restored.status());
        assertEquals(3, restored.movesLeft());
        assertEquals(List.of(List.of(0, 1)), restored.swaps());
        assertEquals("guest-1", restored.userId());
        assertEquals(0, restored.retryNumber());
    }
}
