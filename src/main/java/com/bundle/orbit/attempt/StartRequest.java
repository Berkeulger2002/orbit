package com.bundle.orbit.attempt;

public record StartRequest(
        String userId,
        String date,
        int puzzleId,
        String platform,
        String appVersion
) {
}