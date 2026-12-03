package com.bundle.orbit.admin.levels;

import com.bundle.orbit.level.LevelDocument;
import com.bundle.orbit.level.LevelPayload;
import java.util.List;

public record CreateStandbyRequest(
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
        LevelDocument.Generation generation
) {
    public CreateStandbyRequest(String langCode, int schemaVersion,
            String templateId, int cols, int rows, List<LevelPayload.Cell> cells,
            List<LevelPayload.Word> words, List<String> solution,
            List<String> start, int par, int budget,
            LevelDocument.Difficulty difficulty, String wordListVersion, Long seed) {
        this(langCode, schemaVersion, templateId, cols, rows, cells, words,
                solution, start, par, budget, difficulty, wordListVersion, seed, null);
    }
}
