package com.bundle.orbit.admin.levels;

import com.bundle.orbit.level.LevelDocument;
import com.bundle.orbit.level.LevelPayload;
import com.bundle.orbit.level.service.LevelContractValidator;
import java.time.LocalDate;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.List;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;

public final class AdminLevelValidationHelper {

    public static final String ADMIN_ACTOR = "admin-panel";

    private AdminLevelValidationHelper() {
    }

    public static void requireNonBlank(String value, String message) {
        if (value == null || value.isBlank()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, message);
        }
    }

    public static void requireTurkish(String lang) {
        if (!"tr".equals(lang)) {
            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST,
                    "Şu anda yalnızca tr dili destekleniyor."
            );
        }
    }

    public static LocalDate parseIsoDate(String date) {
        requireNonBlank(date, "Tarih zorunludur.");
        try {
            LocalDate parsed = LocalDate.parse(date);
            if (!parsed.toString().equals(date)) {
                throw new DateTimeParseException("Tarih YYYY-MM-DD biçiminde olmalıdır.", date, 0);
            }
            return parsed;
        } catch (DateTimeParseException exception) {
            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST,
                    "Tarih YYYY-MM-DD biçiminde olmalıdır."
            );
        }
    }

    public static void validateContract(LevelPayload payload) {
        try {
            LevelContractValidator.validate(payload);
        } catch (LevelContractValidator.InvalidLevelException exception) {
            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST,
                    exception.getMessage(),
                    exception
            );
        }
    }

    public static void requireMatchingTargetDate(LevelDocument.Generation generation, String date) {
        if (generation != null
                && generation.targetDate() != null
                && !generation.targetDate().equals(date)) {
            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST,
                    "Adayın hedef tarihi yayın tarihiyle eşleşmiyor."
            );
        }
    }

    public static List<String> usedWords(List<LevelPayload.Word> words, List<String> solution) {
        if (words == null || solution == null) return List.of();
        List<String> result = new ArrayList<>();
        for (LevelPayload.Word word : words) {
            StringBuilder text = new StringBuilder();
            for (Integer id : word.cells()) {
                if (id == null || id < 0 || id >= solution.size()) {
                    return List.of();
                }
                text.append(solution.get(id));
            }
            result.add(text.toString());
        }
        return List.copyOf(result);
    }
}