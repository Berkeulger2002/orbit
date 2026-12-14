package com.bundle.orbit.game;

import com.bundle.orbit.level.LevelPayload;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/** Shared board rules for completed single-player runs and live Battle moves. */
public final class GameRules {

    private GameRules() {
    }

    public enum CellState {
        IN_PLACE, IN_WORD, ELSEWHERE
    }

    public static boolean canSwap(LevelPayload level, List<String> letters, int first, int second) {
        return first != second
                && first >= 0 && second >= 0
                && first < letters.size() && second < letters.size()
                && !letters.get(first).equals(letters.get(second))
                && !letters.get(first).equals(level.solution().get(first))
                && !letters.get(second).equals(level.solution().get(second));
    }

    public static List<String> applySwap(List<String> letters, int first, int second) {
        List<String> next = new ArrayList<>(letters);
        Collections.swap(next, first, second);
        return next;
    }

    /** Mirrors frontend game.ts computeStates, including repeated letters at crossings. */
    public static List<CellState> computeStates(LevelPayload level, List<String> letters) {
        List<CellState> states = new ArrayList<>(letters.size());
        for (int id = 0; id < letters.size(); id++) {
            states.add(letters.get(id).equals(level.solution().get(id))
                    ? CellState.IN_PLACE : CellState.ELSEWHERE);
        }

        Map<Integer, List<String>> missing = new HashMap<>();
        for (LevelPayload.Word word : level.words()) {
            List<String> remaining = new ArrayList<>();
            for (int id : word.cells()) {
                if (states.get(id) != CellState.IN_PLACE) {
                    remaining.add(level.solution().get(id));
                }
            }
            missing.put(word.id(), remaining);
        }

        List<LevelPayload.Cell> readingOrder = new ArrayList<>(level.cells());
        readingOrder.sort(Comparator.comparingInt(LevelPayload.Cell::y)
                .thenComparingInt(LevelPayload.Cell::x));
        for (LevelPayload.Cell cell : readingOrder) {
            if (states.get(cell.id()) == CellState.IN_PLACE) {
                continue;
            }
            List<LevelPayload.Word> containing = level.words().stream()
                    .filter(word -> word.cells().contains(cell.id()))
                    .sorted(Comparator.comparingInt(word ->
                            word.dir() == LevelPayload.Direction.H ? 0 : 1))
                    .toList();
            for (LevelPayload.Word word : containing) {
                List<String> remaining = missing.get(word.id());
                int index = remaining.indexOf(letters.get(cell.id()));
                if (index >= 0) {
                    states.set(cell.id(), CellState.IN_WORD);
                    remaining.remove(index);
                    break;
                }
            }
        }
        return states;
    }
}
