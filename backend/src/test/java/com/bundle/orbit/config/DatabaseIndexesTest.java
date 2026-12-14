package com.bundle.orbit.config;

import com.mongodb.client.MongoCollection;
import org.bson.Document;
import org.junit.jupiter.api.Test;
import org.springframework.data.mongodb.core.MongoTemplate;

import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class DatabaseIndexesTest {
    @Test
    void startupOnlyCreatesIndexes() {
        MongoTemplate mongo = mock(MongoTemplate.class);
        @SuppressWarnings("unchecked")
        MongoCollection<Document> runs = mock(MongoCollection.class);
        @SuppressWarnings("unchecked")
        MongoCollection<Document> other = mock(MongoCollection.class);
        when(mongo.getCollection(anyString())).thenReturn(other);
        when(mongo.getCollection("runs")).thenReturn(runs);

        new DatabaseIndexes(mongo).ensureIndexes();

        verify(runs).createIndex(
                eq(new Document("userId", 1).append("date", 1)
                        .append("revision", 1)),
                argThat(options -> Boolean.TRUE.equals(options.isUnique())
                        && "run_user_day_revision_unique".equals(options.getName())));
        verify(mongo, never()).getCollection("legacy-replay-runs");
        verify(runs, never()).find();
        verify(runs, never()).listIndexes();
        verify(runs, never()).dropIndex("run_game_retry_unique");
    }
}
