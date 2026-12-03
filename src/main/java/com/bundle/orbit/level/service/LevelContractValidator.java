package com.bundle.orbit.level.service;

import com.bundle.orbit.level.LevelPayload;

import java.time.LocalDate;
import java.time.format.DateTimeParseException;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

public final class LevelContractValidator {

    private static final String TURKISH_ALPHABET =
            "ABCÇDEFGĞHIİJKLMNOÖPRSŞTUÜVYZ";

    private LevelContractValidator() {
    }

    public static void validate(LevelPayload level) {
        require(level != null, "Bulmaca boş olamaz.");
        require(level.schemaVersion() == 1, "Desteklenmeyen şema sürümü.");
        require(level.puzzleId() > 0, "puzzleId pozitif olmalı.");
        require(level.revision() > 0, "revision pozitif olmalı.");

        require(
                level.date() != null
                        && level.date().matches("\\d{4}-\\d{2}-\\d{2}"),
                "Tarih YYYY-MM-DD biçiminde olmalı."
        );

        try {
            LocalDate.parse(level.date());
        } catch (DateTimeParseException exception) {
            throw new InvalidLevelException("Geçersiz tarih.");
        }

        require("tr".equals(level.langCode()), "Şimdilik yalnızca tr dili destekleniyor.");
        require(
                level.templateId() != null && !level.templateId().isBlank(),
                "templateId boş olamaz."
        );

        require(
                level.cols() > 0 && level.cols() <= 6
                        && level.rows() > 0 && level.rows() <= 8,
                "Tahta boyutu sınırların dışında."
        );

        require(
                level.cells() != null && !level.cells().isEmpty(),
                "Hücre listesi boş olamaz."
        );
        require(
                level.words() != null && !level.words().isEmpty(),
                "Kelime listesi boş olamaz."
        );

        int cellCount = level.cells().size();

        require(
                level.solution() != null
                        && level.start() != null
                        && level.solution().size() == cellCount
                        && level.start().size() == cellCount,
                "Hücre ve harf sayıları eşleşmiyor."
        );

        for (List<String> letters : List.of(level.start(), level.solution())) {
            require(
                    letters.stream().allMatch(letter ->
                            letter != null
                                    && letter.length() == 1
                                    && TURKISH_ALPHABET.contains(letter)
                    ),
                    "Harfler büyük Türkçe harflerden oluşmalı."
            );
        }

        require(
                letterCounts(level.start()).equals(letterCounts(level.solution())),
                "Başlangıç harfleri çözüm harflerinin yeniden sıralanmış hâli olmalı."
        );

        require(
                level.par() >= 1
                        && level.par() <= cellCount - 1
                        && level.budget() >= level.par()
                        && level.budget() <= level.par() + 10,
                "par veya budget değeri geçersiz."
        );

        Set<String> positions = new HashSet<>();
        int previousPosition = -1;

        for (int i = 0; i < cellCount; i++) {
            LevelPayload.Cell cell = level.cells().get(i);

            require(
                    cell != null && cell.id() == i,
                    "Hücre kimlikleri 0'dan başlayarak sıralı olmalı."
            );
            require(
                    cell.x() >= 0 && cell.x() < level.cols()
                            && cell.y() >= 0 && cell.y() < level.rows(),
                    "Hücre tahta sınırlarının dışında."
            );

            int position = cell.y() * level.cols() + cell.x();

            require(
                    position > previousPosition,
                    "Hücreler okuma sırasına göre dizilmeli."
            );
            previousPosition = position;

            require(
                    positions.add(cell.x() + ":" + cell.y()),
                    "Aynı konumda birden fazla hücre var."
            );
        }

        Set<Integer> coveredCells = new HashSet<>();
        Set<String> wordEdges = new HashSet<>();
        Set<String> directionalCells = new HashSet<>();
        int previousWordKey = -1;

        for (int i = 0; i < level.words().size(); i++) {
            LevelPayload.Word word = level.words().get(i);

            require(
                    word != null && word.id() == i && word.dir() != null,
                    "Kelime kimliği veya yönü geçersiz."
            );
            require(
                    word.cells() != null
                            && word.cells().size() >= 3
                            && word.cells().size() <= 7,
                    "Bir kelime 3 ile 7 hücreden oluşmalı."
            );
            require(
                    word.cells().stream().allMatch(id ->
                            id != null && id >= 0 && id < cellCount
                    ),
                    "Kelime, bulunmayan bir hücreyi kullanıyor."
            );

            int wordKey = word.cells().getFirst() * 2
                    + (word.dir() == LevelPayload.Direction.H ? 0 : 1);

            require(wordKey > previousWordKey, "Kelimeler okuma sırasına göre dizilmeli.");
            previousWordKey = wordKey;

            require(
                    word.cells().stream().anyMatch(id ->
                            !level.start().get(id).equals(level.solution().get(id))
                    ),
                    "Bir kelime başlangıçta zaten çözülmüş."
            );

            for (int j = 0; j < word.cells().size(); j++) {
                int cellId = word.cells().get(j);
                coveredCells.add(cellId);

                require(
                        directionalCells.add(word.dir() + ":" + cellId),
                        "Aynı hücre aynı yönde iki kelimede kullanılıyor."
                );

                if (j == 0) {
                    continue;
                }

                int previousCellId = word.cells().get(j - 1);
                LevelPayload.Cell previousCell = level.cells().get(previousCellId);
                LevelPayload.Cell currentCell = level.cells().get(cellId);

                boolean consecutive;

                if (word.dir() == LevelPayload.Direction.H) {
                    consecutive =
                            currentCell.x() == previousCell.x() + 1
                                    && currentCell.y() == previousCell.y();
                } else {
                    consecutive =
                            currentCell.y() == previousCell.y() + 1
                                    && currentCell.x() == previousCell.x();
                }

                require(consecutive, "Kelime hücreleri bitişik ve sıralı olmalı.");
                wordEdges.add(previousCellId + ":" + cellId);
            }
        }

        require(
                coveredCells.size() == cellCount,
                "Bazı hücreler hiçbir kelimeye ait değil."
        );

        for (int i = 0; i < cellCount; i++) {
            for (int j = i + 1; j < cellCount; j++) {
                LevelPayload.Cell first = level.cells().get(i);
                LevelPayload.Cell second = level.cells().get(j);

                boolean touching =
                        Math.abs(first.x() - second.x())
                                + Math.abs(first.y() - second.y()) == 1;

                if (touching) {
                    require(
                            wordEdges.contains(i + ":" + j),
                            "Birbirine değen hücreler ortak bir kelime oluşturmalı."
                    );
                }
            }
        }
    }

    private static Map<String, Integer> letterCounts(List<String> letters) {
        Map<String, Integer> counts = new HashMap<>();

        for (String letter : letters) {
            counts.merge(letter, 1, Integer::sum);
        }

        return counts;
    }

    private static void require(boolean condition, String message) {
        if (!condition) {
            throw new InvalidLevelException(message);
        }
    }

    public static class InvalidLevelException extends RuntimeException {
        public InvalidLevelException(String message) {
            super(message);
        }
    }
}
