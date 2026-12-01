package com.bundle.orbit.level.preview;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

import com.bundle.orbit.level.LevelPayload;

/** Compass'ta hücre koordinatlarını açmadan tahtayı satır satır gösterir. */
public final class LevelPreview {
    private LevelPreview() {}

    public static List<String> boardRows(int cols, int rows,
                                    List<LevelPayload.Cell> cells,
                                    List<String> letters) {
        if (cols < 1 || rows < 1 || cells == null || letters == null) return null;
        List<String[]> grid = new ArrayList<>(rows);
        for (int y = 0; y < rows; y++) {
            String[] line = new String[cols];
            Arrays.fill(line, "·");
            grid.add(line);
        }
        for (LevelPayload.Cell cell : cells) {
            if (cell == null || cell.id() < 0 || cell.id() >= letters.size()
                    || cell.x() < 0 || cell.x() >= cols
                    || cell.y() < 0 || cell.y() >= rows
                    || letters.get(cell.id()) == null) return null;
            grid.get(cell.y())[cell.x()] = letters.get(cell.id());
        }
        return grid.stream().map(line -> String.join("", line)).toList();
    }

    public static String wordTexts(LevelPayload level) {
        return level == null ? null : wordTexts(level.words(), level.solution());
    }

    public static String wordTexts(List<LevelPayload.Word> words, List<String> solution) {
        if (words == null || solution == null) {
            return null;
        }
        List<String> result = new ArrayList<>();
        for (LevelPayload.Word word : words) {
            if (word == null || word.cells() == null || word.dir() == null) {
                return null;
            }
            StringBuilder text = new StringBuilder();
            for (Integer id : word.cells()) {
                if (id == null || id < 0 || id >= solution.size()) {
                    return null;
                }
                String letter = solution.get(id);
                if (letter == null) return null;
                text.append(letter);
            }
            result.add((word.dir() == LevelPayload.Direction.H ? "Yatay " : "Dikey ") + text);
        }
        return String.join(" · ", result);
    }
}
