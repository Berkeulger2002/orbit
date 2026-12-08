package com.bundle.orbit.level.service;

import com.bundle.orbit.config.GameTime;
import com.bundle.orbit.config.GameDateWindow;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;

import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.web.bind.annotation.ResponseStatus;

import com.bundle.orbit.level.LevelDocument;
import com.bundle.orbit.level.persistence.LevelRepository;

import com.bundle.orbit.level.LevelPayload;

@Service
public class LevelService {

    private static final ZoneId GAME_ZONE = GameTime.ZONE;

    private final LevelRepository repository;

    public LevelService(LevelRepository repository) {
        this.repository = repository;
    }

    public ServedLevel today(String langCode) {
        return load(null, langCode, false);
    }

    public ServedLevel forDate(LocalDate date, String langCode) {
        return load(date, langCode, false);
    }

    public ServedLevel forArchiveDate(LocalDate date, String langCode) {
        return load(date, langCode, true);
    }

    private ServedLevel load(LocalDate requestedDate, String langCode,
            boolean archive) {
        Instant now = Instant.now();
        LocalDate today = now.atZone(GAME_ZONE).toLocalDate();

        LocalDate date = requestedDate == null ? today : requestedDate;

        if (!"tr".equals(langCode) || date.isAfter(today)
                || (!archive && !GameDateWindow.isDailyDate(date, today))) {
            throw new NoLevelException();
        }

        LevelDocument document = repository
                .findByDateAndLangCodeAndStatus(
                        date.toString(),
                        langCode,
                        LevelDocument.Status.APPROVED
                )
                .orElseThrow(NoLevelException::new);

        LevelPayload level = document.payload();
        LevelContractValidator.validate(level);

        if (!date.toString().equals(level.date())
                || !langCode.equals(level.langCode())) {
            throw new LevelContractValidator.InvalidLevelException(
                    "Bulmacanın tarih veya dil bilgisi eşleşmiyor."
            );
        }

        Instant nextMidnight = today
                .plusDays(1)
                .atStartOfDay(GAME_ZONE)
                .toInstant();

        long cacheSeconds = Math.min(
                60,
                Math.max(0, Duration.between(now, nextMidnight).getSeconds())
        );

        return new ServedLevel(level, cacheSeconds);
    }

    public record ServedLevel(LevelPayload level, long cacheSeconds) {
    }

    @ResponseStatus(HttpStatus.NOT_FOUND)
    public static class NoLevelException extends RuntimeException {
        public NoLevelException() {
            super("Bu tarih ve dil için bulmaca bulunamadı.");
        }
    }
}
