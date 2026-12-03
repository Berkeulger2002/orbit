package com.bundle.orbit.admin.words;

import java.util.List;

public record WordUsageResponse(String word, List<String> upcomingDates,
        int spareCount) {}
