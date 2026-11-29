package com.bundle.orbit.level;

import org.springframework.data.annotation.Id;
import org.springframework.data.mongodb.core.index.CompoundIndex;
import org.springframework.data.mongodb.core.mapping.Document;

import java.time.Instant;

@Document(collection = "level-history")
@CompoundIndex(
        name = "date_lang_revision_unique",
        def = "{'date': 1, 'langCode': 1, 'revision': 1}",
        unique = true
)
public record LevelHistoryDocument(
        @Id String id,
        String date,
        String langCode,
        int revision,
        LevelPayload payload,
        Instant archivedAt
) {
}