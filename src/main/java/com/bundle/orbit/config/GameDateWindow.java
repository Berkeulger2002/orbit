package com.bundle.orbit.config;

import java.time.LocalDate;

public final class GameDateWindow {
    private GameDateWindow() {}

    public static LocalDate today() {
        return LocalDate.now(GameTime.ZONE);
    }

    public static boolean isDailyDate(LocalDate date, LocalDate today) {
        return date != null && !date.isAfter(today)
                && !date.isBefore(today.minusDays(1));
    }
}
