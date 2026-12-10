package com.bundle.orbit.config;

import com.mongodb.client.AggregateIterable;
import com.mongodb.client.FindIterable;
import com.mongodb.client.ListIndexesIterable;
import com.mongodb.client.MongoCollection;
import com.mongodb.client.MongoCursor;
import com.mongodb.client.model.ReplaceOptions;
import org.bson.Document;
import org.bson.conversions.Bson;
import org.junit.jupiter.api.Test;
import org.mockito.InOrder;
import org.springframework.data.mongodb.core.MongoTemplate;

import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class DatabaseIndexesTest {
    @Test
    void archivesOldReplayBeforeReplacingTheUniqueIndex() {
        Fixture fixture = new Fixture();
        Document replay = new Document("_id", "player:day:revision:1")
                .append("userId", "player").append("date", "2026-12-01")
                .append("revision", 1).append("retryNumber", 1);
        when(fixture.runCursor.hasNext()).thenReturn(true, false);
        when(fixture.runCursor.next()).thenReturn(replay);
        when(fixture.indexCursor.hasNext()).thenReturn(true, false);
        when(fixture.indexCursor.next()).thenReturn(
                new Document("name", "run_game_retry_unique"));

        new DatabaseIndexes(fixture.mongo).ensureIndexes();

        InOrder order = inOrder(fixture.legacyReplays, fixture.runs);
        order.verify(fixture.legacyReplays).replaceOne(any(Bson.class), eq(replay),
                any(ReplaceOptions.class));
        order.verify(fixture.runs).deleteOne(any(Bson.class));
        order.verify(fixture.runs).dropIndex("run_game_retry_unique");
        order.verify(fixture.runs).createIndex(
                eq(new Document("userId", 1).append("date", 1)
                        .append("revision", 1)),
                argThat(options -> Boolean.TRUE.equals(options.isUnique())
                        && "run_user_day_revision_unique".equals(options.getName())));
    }

    @Test
    void duplicateFirstRunsStopTheMigrationBeforeDroppingTheOldIndex() {
        Fixture fixture = new Fixture();
        when(fixture.duplicates.first()).thenReturn(
                new Document("_id", new Document("userId", "player"))
                        .append("count", 2));

        IllegalStateException error = assertThrows(IllegalStateException.class,
                () -> new DatabaseIndexes(fixture.mongo).ensureIndexes());

        assertTrue(error.getMessage().contains("userId/date/revision"));
        verify(fixture.runs, never()).dropIndex(any(String.class));
    }

    private static final class Fixture {
        final MongoTemplate mongo = mock(MongoTemplate.class);
        final MongoCollection<Document> levels = collection();
        final MongoCollection<Document> runs = collection();
        final MongoCollection<Document> legacyReplays = collection();
        final MongoCollection<Document> dailyStats = collection();
        final MongoCollection<Document> words = collection();
        final FindIterable<Document> runFind = iterable();
        final MongoCursor<Document> runCursor = cursor();
        final AggregateIterable<Document> duplicates = aggregate();
        final ListIndexesIterable<Document> indexes = indexes();
        final MongoCursor<Document> indexCursor = cursor();

        Fixture() {
            when(mongo.getCollection("levels")).thenReturn(levels);
            when(mongo.getCollection("runs")).thenReturn(runs);
            when(mongo.getCollection("legacy-replay-runs")).thenReturn(legacyReplays);
            when(mongo.getCollection("daily-stats")).thenReturn(dailyStats);
            when(mongo.getCollection("words")).thenReturn(words);
            when(runs.find(any(Bson.class))).thenReturn(runFind);
            when(runFind.iterator()).thenReturn(runCursor);
            when(runs.aggregate(anyList())).thenReturn(duplicates);
            when(runs.listIndexes()).thenReturn(indexes);
            when(indexes.iterator()).thenReturn(indexCursor);
        }

        @SuppressWarnings("unchecked")
        static MongoCollection<Document> collection() {
            return mock(MongoCollection.class);
        }

        @SuppressWarnings("unchecked")
        static FindIterable<Document> iterable() {
            return mock(FindIterable.class);
        }

        @SuppressWarnings("unchecked")
        static AggregateIterable<Document> aggregate() {
            return mock(AggregateIterable.class);
        }

        @SuppressWarnings("unchecked")
        static ListIndexesIterable<Document> indexes() {
            return mock(ListIndexesIterable.class);
        }

        @SuppressWarnings("unchecked")
        static MongoCursor<Document> cursor() {
            return mock(MongoCursor.class);
        }
    }
}
