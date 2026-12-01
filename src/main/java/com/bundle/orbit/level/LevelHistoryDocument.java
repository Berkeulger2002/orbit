package com.bundle.orbit.level;

import org.springframework.data.annotation.Id;
import org.springframework.data.convert.ValueConverter;
import org.springframework.data.mongodb.core.index.CompoundIndex;
import org.springframework.data.mongodb.core.mapping.Document;

import java.time.Instant;
import java.util.List;

import com.bundle.orbit.level.persistence.LevelFlatCodec;
import com.bundle.orbit.level.preview.LevelPreview;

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
        String wordTexts,
        @ValueConverter(LevelFlatCodec.Rows.class) List<String> solutionRows,
        @ValueConverter(LevelFlatCodec.Rows.class) List<String> startRows,
        int revision,
        int schemaVersion,
        int puzzleId,
        String templateId,
        int cols,
        int rows,
        @ValueConverter(LevelFlatCodec.Cells.class) List<LevelPayload.Cell> cells,
        @ValueConverter(LevelFlatCodec.Words.class) List<LevelPayload.Word> words,
        @ValueConverter(LevelFlatCodec.Letters.class) List<String> solution,
        @ValueConverter(LevelFlatCodec.Letters.class) List<String> start,
        int par,
        int budget,
        Instant archivedAt
) {
    public LevelHistoryDocument(String id, String date, String langCode,
                                int revision, LevelPayload payload,
                                Instant archivedAt) {
        this(id, date, langCode, LevelPreview.wordTexts(payload),
                LevelPreview.boardRows(payload.cols(), payload.rows(), payload.cells(), payload.solution()),
                LevelPreview.boardRows(payload.cols(), payload.rows(), payload.cells(), payload.start()),
                revision, payload.schemaVersion(), payload.puzzleId(),
                payload.templateId(), payload.cols(), payload.rows(),
                payload.cells(), payload.words(), payload.solution(), payload.start(),
                payload.par(), payload.budget(), archivedAt);
    }

    public LevelPayload payload() {
        return new LevelPayload(schemaVersion, puzzleId, date, langCode, revision,
                templateId, cols, rows, cells, words, solution, start, par, budget);
    }
}
