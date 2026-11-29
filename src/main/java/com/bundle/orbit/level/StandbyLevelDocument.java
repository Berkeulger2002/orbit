package com.bundle.orbit.level;

import org.springframework.data.annotation.Id;
import org.springframework.data.mongodb.core.index.CompoundIndex;
import org.springframework.data.mongodb.core.mapping.Document;

import java.time.Instant;
import java.util.List;

@Document(collection = "standby-levels")
@CompoundIndex(
        name = "language_created_at",
        def = "{'langCode': 1, 'createdAt': 1}"
)
public record StandbyLevelDocument(
        @Id String id,
        String langCode,
        int schemaVersion,
        String templateId,
        int cols,
        int rows,
        List<LevelPayload.Cell> cells,
        List<LevelPayload.Word> words,
        List<String> solution,
        List<String> start,
        int par,
        int budget,
        LevelDocument.Difficulty difficulty,
        String wordListVersion,
        Long seed,
        Instant createdAt,
        Instant approvedAt,
        String approvedBy
) {
}