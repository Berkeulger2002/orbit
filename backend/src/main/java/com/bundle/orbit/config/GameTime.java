package com.bundle.orbit.config;

import java.time.ZoneId;

public final class GameTime {
    public static final String ZONE_NAME = "Europe/Istanbul";
    public static final ZoneId ZONE = ZoneId.of(ZONE_NAME);

    private GameTime() {}
}
