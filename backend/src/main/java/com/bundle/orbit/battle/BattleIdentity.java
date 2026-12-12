package com.bundle.orbit.battle;

import com.bundle.orbit.level.LevelPayload;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.Comparator;
import java.util.HexFormat;

/** Stable board identities independent of the starting scramble. */
final class BattleIdentity {
    private BattleIdentity() { }

    static String puzzle(LevelPayload level) {
        int left = level.cells().stream().mapToInt(LevelPayload.Cell::x).min().orElse(0);
        int top = level.cells().stream().mapToInt(LevelPayload.Cell::y).min().orElse(0);
        String cells = level.cells().stream()
                .map(cell -> (cell.x() - left) + ":" + (cell.y() - top)
                        + ":" + level.solution().get(cell.id()))
                .sorted().collect(java.util.stream.Collectors.joining(";"));
        String words = level.words().stream().map(word -> word.dir() + ":"
                        + word.cells().stream().map(id -> {
                            var cell = level.cells().get(id);
                            return (cell.x() - left) + ":" + (cell.y() - top);
                        }).collect(java.util.stream.Collectors.joining(",")))
                .sorted().collect(java.util.stream.Collectors.joining(";"));
        return digest(level.langCode() + "|" + cells + "|" + words);
    }

    static String shape(LevelPayload level) {
        String best = null;
        for (boolean swap : new boolean[] {false, true}) {
            for (int xSign : new int[] {-1, 1}) {
                for (int ySign : new int[] {-1, 1}) {
                    boolean rotated = swap;
                    var points = level.cells().stream().map(cell -> new int[] {
                            xSign * (rotated ? cell.y() : cell.x()),
                            ySign * (rotated ? cell.x() : cell.y())}).toList();
                    int minX = points.stream().mapToInt(point -> point[0]).min().orElse(0);
                    int minY = points.stream().mapToInt(point -> point[1]).min().orElse(0);
                    String candidate = points.stream().map(point ->
                            (point[0] - minX) + ":" + (point[1] - minY))
                            .sorted(Comparator.naturalOrder())
                            .collect(java.util.stream.Collectors.joining(";"));
                    if (best == null || candidate.compareTo(best) < 0) best = candidate;
                }
            }
        }
        return digest(best);
    }

    private static String digest(String value) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256")
                    .digest(value.getBytes(StandardCharsets.UTF_8)));
        } catch (NoSuchAlgorithmException exception) {
            throw new IllegalStateException(exception);
        }
    }
}
