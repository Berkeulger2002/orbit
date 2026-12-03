package com.bundle.orbit.attempt;

/** A first result and its replays belong to one published board version. */
public final class RunIds {
    private RunIds() {}

    public static String key(String userId, String date, int puzzleId,
                             int revision, int retryNumber) {
        return userId + ":" + date + ":" + puzzleId + ":" + revision
                + ":" + retryNumber;
    }
}
