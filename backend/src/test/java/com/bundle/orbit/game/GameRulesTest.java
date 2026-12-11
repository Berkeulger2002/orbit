package com.bundle.orbit.game;

import com.bundle.orbit.level.LevelPayload;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class GameRulesTest {

    private static final ObjectMapper JSON = new ObjectMapper();

    @Test
    void colorsMatchTheFrontendFixturesIncludingRepeatedLettersAtCrossings() throws Exception {
        JsonNode cases = JSON.readTree(Files.readString(
                Path.of("test-fixtures", "state-cases.json")));
        for (JsonNode fixture : cases) {
            LevelPayload level = level(fixture);
            List<String> states = GameRules.computeStates(level, level.start()).stream()
                    .map(Enum::name).toList();
            assertEquals(strings(fixture.get("states")), states, fixture.get("name").asText());
        }
    }

    @Test
    void legalWrongSwapChangesTheBoardWithoutUnlockingOrMutatingTheOriginal() throws Exception {
        LevelPayload level = level(firstFixture());
        List<String> start = new ArrayList<>(level.start());

        assertTrue(GameRules.canSwap(level, start, 0, 1));
        List<String> next = GameRules.applySwap(start, 0, 1);

        assertEquals(level.start(), start);
        assertNotEquals(start, next);
        assertEquals(start.get(0), next.get(1));
        assertEquals(start.get(1), next.get(0));
        assertEquals(GameRules.computeStates(level, start).stream()
                        .filter(state -> state == GameRules.CellState.IN_PLACE).count(),
                GameRules.computeStates(level, next).stream()
                        .filter(state -> state == GameRules.CellState.IN_PLACE).count());
    }

    @Test
    void lockedEqualAndOutOfRangeCellsCannotBeSwapped() throws Exception {
        LevelPayload level = level(firstFixture());
        List<String> letters = level.start();

        assertFalse(GameRules.canSwap(level, letters, 2, 3));
        assertFalse(GameRules.canSwap(level, letters, 3, 3));
        assertFalse(GameRules.canSwap(level, letters, -1, 3));
        assertFalse(GameRules.canSwap(level, letters, 3, letters.size()));
        List<String> equalLetters = new ArrayList<>(letters);
        equalLetters.set(3, equalLetters.get(0));
        assertFalse(GameRules.canSwap(level, equalLetters, 0, 3));
    }

    private static JsonNode firstFixture() throws Exception {
        return JSON.readTree(Files.readString(
                Path.of("test-fixtures", "state-cases.json"))).get(0);
    }

    private static LevelPayload level(JsonNode fixture) {
        List<LevelPayload.Cell> cells = new ArrayList<>();
        for (JsonNode cell : fixture.get("cells")) {
            cells.add(new LevelPayload.Cell(cell.get("id").asInt(),
                    cell.get("x").asInt(), cell.get("y").asInt()));
        }
        List<LevelPayload.Word> words = new ArrayList<>();
        for (JsonNode word : fixture.get("words")) {
            List<Integer> ids = new ArrayList<>();
            for (JsonNode id : word.get("cells")) {
                ids.add(id.asInt());
            }
            words.add(new LevelPayload.Word(word.get("id").asInt(),
                    LevelPayload.Direction.valueOf(word.get("dir").asText()), ids));
        }
        return new LevelPayload(1, 1, "2026-12-11", "tr", 1, "test",
                fixture.get("cols").asInt(), fixture.get("rows").asInt(),
                cells, words, strings(fixture.get("solution")),
                strings(fixture.get("start")), 3, 8);
    }

    private static List<String> strings(JsonNode values) {
        List<String> result = new ArrayList<>();
        for (JsonNode value : values) {
            result.add(value.asText());
        }
        return result;
    }
}
