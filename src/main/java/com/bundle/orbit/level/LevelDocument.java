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
        List<String> usedWords,
        String wordTexts,
        List<String> solutionRows,
        List<String> startRows
) {

    public LevelDocument {
        if (wordTexts == null) wordTexts = renderWords(words, solution);
        if (solutionRows == null) solutionRows = renderRows(cols, rows, cells, solution);
        if (startRows == null) startRows = renderRows(cols, rows, cells, start);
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

    public record Difficulty(
            int par,
            int cells,
            double avgTier,
            int elsewhereAtStart,
            int repeatedLetters
    ) {
    }

    public record Generation(String method, String generatorVersion,
            int recentWordsExcluded, Instant generatedAt, String targetDate) {
        public Generation(String method, String generatorVersion,
                int recentWordsExcluded, Instant generatedAt) {
            this(method, generatorVersion, recentWordsExcluded, generatedAt, null);
        }
    }

    private static List<String> renderRows(int cols, int rows,
            List<LevelPayload.Cell> cells, List<String> letters) {
        if (cols < 1 || rows < 1 || cols * rows > 1000 || cells == null
                || letters == null || cells.size() != letters.size()) return null;
        String[][] grid = new String[rows][cols];
        for (int y = 0; y < rows; y++) {
            java.util.Arrays.fill(grid[y], "·");
        }
        for (LevelPayload.Cell cell : cells) {
            if (cell == null || cell.id() < 0 || cell.id() >= letters.size()
                    || cell.x() < 0 || cell.x() >= cols || cell.y() < 0
                    || cell.y() >= rows || letters.get(cell.id()) == null) return null;
            grid[cell.y()][cell.x()] = letters.get(cell.id());
        }
        return java.util.Arrays.stream(grid)
                .map(line -> String.join("", line))
                .toList();
    }

    private static String renderWords(List<LevelPayload.Word> words,
            List<String> solution) {
        if (words == null || solution == null) return null;
        List<String> texts = new java.util.ArrayList<>();
        for (LevelPayload.Word word : words) {
            if (word == null || word.dir() == null || word.cells() == null) return null;
            StringBuilder letters = new StringBuilder();
            for (Integer id : word.cells()) {
                if (id == null || id < 0 || id >= solution.size()
                        || solution.get(id) == null) return null;
                letters.append(solution.get(id));
            }
            texts.add((word.dir() == LevelPayload.Direction.H ? "Yatay " : "Dikey ")
                    + letters);
        }
        return String.join(" · ", texts);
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
