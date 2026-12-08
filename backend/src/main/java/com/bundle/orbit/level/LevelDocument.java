package com.bundle.orbit.level;

import java.time.Instant;
import java.util.List;
import org.springframework.data.annotation.Id;
import org.springframework.data.mongodb.core.mapping.Document;

@Document("levels")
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
        String approvedBy,
        Generation generation,
        List<String> usedWords
) {

    public LevelDocument(String id, String date, String langCode, int puzzleId,
                         int revision, int schemaVersion, String templateId, int cols, int rows,
                         List<LevelPayload.Cell> cells, List<LevelPayload.Word> words,
                         List<String> solution, List<String> start, int par, int budget,
                         Difficulty difficulty, String wordListVersion, Long seed, Status status,
                         Instant createdAt, Instant approvedAt, String approvedBy,
                         Generation generation) {
        this(id, date, langCode, puzzleId, revision, schemaVersion, templateId,
                cols, rows, cells, words, solution, start, par, budget, difficulty,
                wordListVersion, seed, status, createdAt, approvedAt, approvedBy,
                generation, null);
    }

    public LevelDocument(String id, String date, String langCode, int puzzleId,
                         int revision, int schemaVersion, String templateId, int cols, int rows,
                         List<LevelPayload.Cell> cells, List<LevelPayload.Word> words,
                         List<String> solution, List<String> start, int par, int budget,
                         Difficulty difficulty, String wordListVersion, Long seed, Status status,
                         Instant createdAt, Instant approvedAt, String approvedBy) {
        this(id, date, langCode, puzzleId, revision, schemaVersion, templateId,
                cols, rows, cells, words, solution, start, par, budget, difficulty,
                wordListVersion, seed, status, createdAt, approvedAt, approvedBy,
                null, null);
    }

    public enum Status {
        DRAFT,
        APPROVED,
        RETIRED
    }

    public record Difficulty(
            int par,
            int cells,
            double avgTier,
            int elsewhereAtStart,
            int repeatedLetters
    ) {}

    public record Generation(String method, String generatorVersion,
                             int recentWordsExcluded, Instant generatedAt, String targetDate) {
        public Generation(String method, String generatorVersion,
                          int recentWordsExcluded, Instant generatedAt) {
            this(method, generatorVersion, recentWordsExcluded, generatedAt, null);
        }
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