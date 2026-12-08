package com.bundle.orbit.admin.levels;

import com.bundle.orbit.level.LevelPayload;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;
import tools.jackson.databind.json.JsonMapper;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

class PublicationBoardValidatorTest {
    @Test
    void acceptsReleaseBoardAndRecomputesParWithRepeatedLetters() throws Exception {
        LevelPayload level = fixture();
        PublicationBoardValidator.validate(level);
        assertEquals(11, PublicationBoardValidator.exactPar(
                level.start(), level.solution()));
        assertEquals(1, PublicationBoardValidator.exactPar(
                List.of("A", "B", "A"), List.of("B", "A", "A")));
    }

    @Test
    void rejectsWrongParAndReleaseDimensions() throws Exception {
        LevelPayload level = fixture();
        assertRejected(copy(level, level.words(), level.cells(), 10, 16));
        assertRejected(copy(level, level.words(), level.cells(), 11, 17));
        assertRejected(copy(level, level.words().subList(0, 3),
                level.cells(), 11, 16));
        assertRejected(copy(level, level.words(),
                level.cells().subList(0, 14), 11, 16));

        List<LevelPayload.Word> longWords = new ArrayList<>(level.words());
        LevelPayload.Word first = longWords.getFirst();
        longWords.set(0, new LevelPayload.Word(first.id(), first.dir(),
                List.of(0, 1, 2, 4, 9, 10, 11)));
        assertRejected(copy(level, longWords, level.cells(), 11, 16));
    }

    private static LevelPayload fixture() throws Exception {
        return JsonMapper.builder().build().readValue(Files.readString(
                Path.of("src/test/resources/release-level.json")),
                LevelPayload.class);
    }

    private static LevelPayload copy(LevelPayload level,
            List<LevelPayload.Word> words, List<LevelPayload.Cell> cells,
            int par, int budget) {
        return new LevelPayload(level.schemaVersion(), level.puzzleId(),
                level.date(), level.langCode(), level.revision(),
                level.templateId(), level.cols(), level.rows(), cells, words,
                level.solution(), level.start(), par, budget);
    }

    private static void assertRejected(LevelPayload level) {
        ResponseStatusException exception = assertThrows(
                ResponseStatusException.class,
                () -> PublicationBoardValidator.validate(level));
        assertEquals(HttpStatus.CONFLICT, exception.getStatusCode());
    }
}
