package com.bundle.orbit.level;

import org.springframework.data.annotation.Id;
import org.springframework.data.convert.ValueConverter;
import org.springframework.data.mongodb.core.index.CompoundIndex;
import org.springframework.data.mongodb.core.mapping.Document;

import java.time.Instant;
import java.util.List;

import com.bundle.orbit.level.persistence.LevelFlatCodec;
import com.bundle.orbit.level.preview.LevelPreview;

@Document(collection = "standby-levels")
@CompoundIndex(
        name = "language_created_at",
        def = "{'langCode': 1, 'createdAt': 1}"
)
public record StandbyLevelDocument(
        @Id String id,
        String langCode,
        String wordTexts,
        @ValueConverter(LevelFlatCodec.Rows.class) List<String> solutionRows,
        @ValueConverter(LevelFlatCodec.Rows.class) List<String> startRows,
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
        LevelDocument.Difficulty difficulty,
        String wordListVersion,
        Long seed,
        Instant createdAt,
        Instant approvedAt,
        String approvedBy
) {
    public StandbyLevelDocument(
            String id, String langCode, int schemaVersion, String templateId,
            int cols, int rows, List<LevelPayload.Cell> cells,
            List<LevelPayload.Word> words, List<String> solution,
            List<String> start, int par, int budget,
            LevelDocument.Difficulty difficulty, String wordListVersion,
            Long seed, Instant createdAt, Instant approvedAt,
            String approvedBy
    ) {
        this(id, langCode, LevelPreview.wordTexts(words, solution),
                LevelPreview.boardRows(cols, rows, cells, solution),
                LevelPreview.boardRows(cols, rows, cells, start),
                schemaVersion, templateId, cols, rows, cells, words,
                solution, start, par, budget, difficulty, wordListVersion,
                seed, createdAt, approvedAt, approvedBy);
    }
}
