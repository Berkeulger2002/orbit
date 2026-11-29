package com.bundle.orbit.level;

import java.time.Instant;
import java.util.List;

import org.springframework.data.annotation.Id;
import org.springframework.data.mongodb.core.index.CompoundIndex;
import org.springframework.data.mongodb.core.mapping.Document;

@Document("level-list")
@CompoundIndex(
        name = "day_language_unique",
        def = "{'date': 1, 'langCode': 1}",
        unique = true
)
public record LevelDocument(
        @Id String id,

        String date,
        String langCode,
        int puzzleId,
        int revision,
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
        Difficulty difficulty,

        String wordListVersion,
        Long seed,

        Status status,
        Instant createdAt,
        Instant approvedAt,
        String approvedBy
) {

    public enum Status {
        DRAFT,
        APPROVED
    }

    public record Difficulty(
            int par,
            int cells,
            double avgTier,
            int elsewhereAtStart,
            int repeatedLetters
    ) {
    }

    public LevelPayload payload() {
        return new LevelPayload(
                schemaVersion,
                puzzleId,
                date,
                langCode,
                revision,
                templateId,
                cols,
                rows,
                cells,
                words,
                solution,
                start,
                par,
                budget
        );
    }
}