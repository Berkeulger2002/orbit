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
import com.bundle.orbit.level.LevelHistoryDocument;

class LevelDocumentReadableMappingTest {
    @Test
    void storesReadableRowsAndRetainsPlayableBoard() throws Exception {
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

        assertEquals("Dikey MASA · Yatay KALE", level.wordTexts());
        assertEquals(List.of("·M··", "KALE", "·S··", "·A··"), level.solutionRows());
        assertEquals(List.of("·A··", "EASK", "·L··", "·M··"), level.startRows());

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
        assertEquals("1,0;0,1;1,1;2,1;3,1;1,2;1,3", stored.getString("cells"));
        assertEquals("V:0,2,5,6;H:1,2,3,4", stored.getString("words"));
        assertEquals("M|K|A|L|E|S|A", stored.getString("solution"));
        assertEquals("·M·· / KALE / ·S·· / ·A··", stored.getString("solutionRows"));

        LevelDocument restored = converter.read(LevelDocument.class, stored);
        assertEquals("plus", restored.payload().templateId());
        assertEquals(level.solution(), restored.payload().solution());
        assertEquals(level.cells(), restored.cells());
        assertEquals(level.words(), restored.words());

        LevelHistoryDocument history = new LevelHistoryDocument(null, level.date(),
                level.langCode(), level.revision(), level.payload(), Instant.now());
        Document archived = new Document();
        converter.write(history, archived);
        assertFalse(archived.containsKey("payload"));
        assertEquals("V:0,2,5,6;H:1,2,3,4", archived.getString("words"));
        LevelHistoryDocument restoredHistory = converter.read(LevelHistoryDocument.class, archived);
        assertEquals(level.payload(), restoredHistory.payload());
    }
}
