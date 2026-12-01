package com.bundle.orbit.level;

import java.time.Instant;
import java.util.List;

import org.springframework.data.annotation.Id;
import org.springframework.data.convert.ValueConverter;
import org.springframework.data.mongodb.core.index.CompoundIndex;
import org.springframework.data.mongodb.core.mapping.Document;

import com.bundle.orbit.level.persistence.LevelFlatCodec;
import com.bundle.orbit.level.preview.LevelPreview;

@Document("level-list")
@CompoundIndex(
        name = "day_language_unique",
        def = "{'date': 1, 'langCode': 1}",
        unique = true
)
public record LevelDocument(
        @Id String id,

        String date,
        String wordTexts,
        @ValueConverter(LevelFlatCodec.Rows.class) List<String> solutionRows,
        @ValueConverter(LevelFlatCodec.Rows.class) List<String> startRows,
        String langCode,
        int puzzleId,
        int revision,
        int schemaVersion,

        String templateId,
        int cols,
        int rows,
        @ValueConverter(LevelFlatCodec.Cells.class) List<LevelPayload.Cell> cells,
        @ValueConverter(LevelFlatCodec.Words.class) List<LevelPayload.Word> words,
        @ValueConverter(LevelFlatCodec.Letters.class) List<String> solution,
        @ValueConverter(LevelFlatCodec.Letters.class) List<String> start,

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

    public LevelDocument(
            String id, String date, String langCode, int puzzleId,
            int revision, int schemaVersion, String templateId,
            int cols, int rows, List<LevelPayload.Cell> cells,
            List<LevelPayload.Word> words, List<String> solution,
            List<String> start, int par, int budget, Difficulty difficulty,
            String wordListVersion, Long seed, Status status,
            Instant createdAt, Instant approvedAt, String approvedBy
    ) {
        this(id, date, LevelPreview.wordTexts(words, solution),
                LevelPreview.boardRows(cols, rows, cells, solution),
                LevelPreview.boardRows(cols, rows, cells, start),
                langCode, puzzleId, revision, schemaVersion, templateId,
                cols, rows, cells, words, solution, start, par, budget,
                difficulty, wordListVersion, seed, status, createdAt,
                approvedAt, approvedBy);
    }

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
