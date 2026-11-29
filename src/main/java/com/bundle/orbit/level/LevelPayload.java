package com.bundle.orbit.level;

import java.util.List;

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

    public record Cell(int id, int x, int y) {
    }

    public record Word(int id, Direction dir, List<Integer> cells) {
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