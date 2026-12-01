package com.bundle.orbit.admin.levels;

import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;
import org.springframework.web.server.ResponseStatusException;

import java.time.LocalDate;
import java.time.ZoneId;
import java.time.format.DateTimeParseException;

@Component
public class AdminLevelPublicationPolicy {

    private static final ZoneId ISTANBUL = ZoneId.of("Europe/Istanbul");

    public Action decide(
            String date,
            boolean levelAlreadyExists,
            boolean emergency
    ) {
        LocalDate targetDate = parseDate(date);
        LocalDate today = LocalDate.now(ISTANBUL);

        if (targetDate.isBefore(today)) {
            throw new ResponseStatusException(
                    HttpStatus.CONFLICT,
                    "Geçmiş bir günün seviyesi değiştirilemez."
            );
        }

        if (!levelAlreadyExists) {
            return Action.CREATE;
        }

        if (targetDate.equals(today)) {
            return Action.REPLACE_LIVE_EMERGENCY;
        }

        return Action.REPLACE_FUTURE;
    }

    private LocalDate parseDate(String date) {
        if (date == null || date.isBlank()) {
            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST,
                    "Tarih zorunludur."
            );
        }

        try {
            LocalDate parsed = LocalDate.parse(date);

            if (!parsed.toString().equals(date)) {
                throw new DateTimeParseException(
                        "Tarih YYYY-MM-DD biçiminde olmalıdır.",
                        date,
                        0
                );
            }

            return parsed;
        } catch (DateTimeParseException exception) {
            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST,
                    "Tarih YYYY-MM-DD biçiminde olmalıdır."
            );
        }
    }

    public enum Action {
        CREATE,
        REPLACE_FUTURE,
        REPLACE_LIVE_EMERGENCY
    }
}