package com.bundle.orbit.level;

import java.time.Instant;
import java.util.List;
import org.bson.Document;
import org.junit.jupiter.api.Test;
import org.springframework.data.mongodb.core.convert.MappingMongoConverter;
import org.springframework.data.mongodb.core.convert.MongoCustomConversions;
import org.springframework.data.mongodb.core.convert.NoOpDbRefResolver;
import org.springframework.data.mongodb.core.mapping.MongoMappingContext;

import static org.junit.jupiter.api.Assertions.*;

import com.bundle.orbit.level.LevelDocument;

class LevelDocumentReadableMappingTest {
    @Test
    void storesReadableBoardRowsBesidePlayableFields() throws Exception {
        List<LevelPayload.Cell> cells = List.of(
                new LevelPayload.Cell(0, 1, 0),
                new LevelPayload.Cell(1, 0, 1),
                new LevelPayload.Cell(2, 1, 1),
                new LevelPayload.Cell(3, 2, 1),
                new LevelPayload.Cell(4, 3, 1),
                new LevelPayload.Cell(5, 1, 2),
                new LevelPayload.Cell(6, 1, 3));
        List<LevelPayload.Word> words = List.of(
                new LevelPayload.Word(0, LevelPayload.Direction.V, List.of(0, 2, 5, 6)),
                new LevelPayload.Word(1, LevelPayload.Direction.H, List.of(1, 2, 3, 4)));
        LevelDocument level = new LevelDocument(null, "2026-11-16", "tr",
                1, 1, 1, "plus", 4, 4, cells, words,
                List.of("M", "K", "A", "L", "E", "S", "A"),
                List.of("A", "E", "A", "S", "K", "L", "M"),
                3, 8, null, "local-demo", null,
                LevelDocument.Status.APPROVED, Instant.now(), Instant.now(), "demo");


        MongoMappingContext context = new MongoMappingContext();
        MongoCustomConversions conversions = new MongoCustomConversions(List.of());
        context.setSimpleTypeHolder(conversions.getSimpleTypeHolder());
        context.afterPropertiesSet();
        MappingMongoConverter converter = new MappingMongoConverter(
                NoOpDbRefResolver.INSTANCE, context);
        converter.setCustomConversions(conversions);
        converter.afterPropertiesSet();
        Document stored = new Document();
        converter.write(level, stored);
        assertFalse(stored.containsKey("board"));
        assertEquals("Dikey MASA · Yatay KALE", stored.getString("wordTexts"));
        assertEquals(List.of("·M··", "KALE", "·S··", "·A··"),
                stored.getList("solutionRows", String.class));
        assertEquals(List.of("·A··", "EASK", "·L··", "·M··"),
                stored.getList("startRows", String.class));
        assertEquals(7, stored.getList("cells", Document.class).size());
        assertEquals(2, stored.getList("words", Document.class).size());
        assertEquals(0, stored.getList("cells", Document.class).get(0).get("id"));
        assertEquals(0, stored.getList("words", Document.class).get(0).get("id"));
        assertEquals(List.of("M", "K", "A", "L", "E", "S", "A"),
                stored.getList("solution", String.class));

        LevelDocument restored = converter.read(LevelDocument.class, stored);
        assertEquals("plus", restored.payload().templateId());
        assertEquals(level.solution(), restored.payload().solution());
        assertEquals(level.cells(), restored.cells());
        assertEquals(level.words(), restored.words());

        Document older = new Document(stored);
        older.remove("wordTexts");
        older.remove("solutionRows");
        older.remove("startRows");
        LevelDocument restoredOlder = converter.read(LevelDocument.class, older);
        assertEquals(List.of("·M··", "KALE", "·S··", "·A··"),
                restoredOlder.solutionRows());

        Document retired = new Document(stored);
        retired.put("status", "RETIRED");
        LevelDocument restoredRetired = converter.read(LevelDocument.class, retired);
        assertEquals(LevelDocument.Status.RETIRED, restoredRetired.status());
        assertEquals(level.payload(), restoredRetired.payload());
    }
}
