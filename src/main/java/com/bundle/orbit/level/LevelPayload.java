package com.bundle.orbit.level;

import java.util.List;
import org.springframework.data.mongodb.core.mapping.Field;

public record LevelPayload(
        int schemaVersion,
        int puzzleId,
        String date,
        String langCode,
        int revision,
        String templateId,
        int cols,
        int rows,
        List<Cell> cells,
        List<Word> words,
        List<String> solution,
        List<String> start,
        int par,
        int budget
) {

    public record Cell(@Field("id") int id, int x, int y) {
    }

    public record Word(@Field("id") int id, Direction dir, List<Integer> cells) {
    }

    public enum Direction {
        H, V
    }

    public LevelPayload withDate(String newDate) {
        return new LevelPayload(
                schemaVersion,
                puzzleId,
                newDate,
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
