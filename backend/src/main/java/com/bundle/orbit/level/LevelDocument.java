package com.bundle.orbit.level;

import java.time.Instant;
import java.util.ArrayList;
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
        List<String> usedWords,
        String wordTexts,
        List<String> solutionRows,
        List<String> startRows
) {

    public LevelDocument {
        if (cells != null && words != null && solution != null && start != null) {
            wordTexts = previewWords(words, solution);
            solutionRows = previewRows(cols, rows, cells, solution);
            startRows = previewRows(cols, rows, cells, start);
        }
    }

    public LevelDocument(String id, String date, String langCode, int puzzleId,
                         int revision, int schemaVersion, String templateId, int cols, int rows,
                         List<LevelPayload.Cell> cells, List<LevelPayload.Word> words,
                         List<String> solution, List<String> start, int par, int budget,
                         Difficulty difficulty, String wordListVersion, Long seed, Status status,
                         Instant createdAt, Instant approvedAt, String approvedBy,
                         Generation generation, List<String> usedWords) {
        this(id, date, langCode, puzzleId, revision, schemaVersion, templateId,
                cols, rows, cells, words, solution, start, par, budget, difficulty,
                wordListVersion, seed, status, createdAt, approvedAt, approvedBy,
                generation, usedWords, null, null, null);
    }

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

    private static String previewWords(List<LevelPayload.Word> words, List<String> solution) {
        List<String> labels = new ArrayList<>();
        for (LevelPayload.Word word : words) {
            StringBuilder text = new StringBuilder();
            for (int cellId : word.cells()) text.append(solution.get(cellId));
            labels.add((word.dir() == LevelPayload.Direction.V ? "Dikey " : "Yatay ") + text);
        }
        return String.join(" · ", labels);
    }

    private static List<String> previewRows(int cols, int rows,
            List<LevelPayload.Cell> cells, List<String> letters) {
        List<char[]> grid = new ArrayList<>();
        for (int row = 0; row < rows; row++) {
            char[] line = new char[cols];
            java.util.Arrays.fill(line, '·');
            grid.add(line);
        }
        for (LevelPayload.Cell cell : cells) {
            grid.get(cell.y())[cell.x()] = letters.get(cell.id()).charAt(0);
        }
        return grid.stream().map(String::new).toList();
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
