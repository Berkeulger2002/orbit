package com.bundle.orbit.config;

import java.time.LocalDate;

public final class GameDateWindow {
    // Oyunun yayına çıktığı tarihe göre güncelleyebilirsin.
    public static final LocalDate ARCHIVE_START_DATE = LocalDate.of(2026, 1, 1);

    private GameDateWindow() {}

    public static LocalDate today() {
        return LocalDate.now(GameTime.ZONE);
    }

    public static boolean isDailyDate(LocalDate date, LocalDate today) {
        return date != null
                && !date.isAfter(today)
                && !date.isBefore(today.minusDays(1));
    }

    public static boolean isArchiveDate(LocalDate date, LocalDate today) {
        return date != null
                && !date.isBefore(ARCHIVE_START_DATE)
                && date.isBefore(today.minusDays(1));
    }
}