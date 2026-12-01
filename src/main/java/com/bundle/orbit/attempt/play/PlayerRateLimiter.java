package com.bundle.orbit.attempt.play;

import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;

import java.time.Duration;
import java.time.Instant;
import java.util.ArrayDeque;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicLong;

@Service
public class PlayerRateLimiter {

    private static final int MAX_REQUESTS = 30;
    private static final Duration WINDOW = Duration.ofMinutes(1);

    private final ConcurrentHashMap<String, ArrayDeque<Instant>> requests =
            new ConcurrentHashMap<>();

    private final AtomicLong lastCleanupMillis =
            new AtomicLong(System.currentTimeMillis());

    public void check(String userId) {
        if (userId == null || userId.isBlank()) {
            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST,
                    "userId boş olamaz."
            );
        }

        Instant now = Instant.now();
        Instant cutoff = now.minus(WINDOW);
        AtomicBoolean limitExceeded = new AtomicBoolean(false);

        requests.compute(userId, (id, times) -> {
            if (times == null) {
                times = new ArrayDeque<>();
            }

            removeExpired(times, cutoff);

            if (times.size() >= MAX_REQUESTS) {
                limitExceeded.set(true);
            } else {
                times.addLast(now);
            }

            return times;
        });

        cleanupOldPlayers(now, cutoff);

        if (limitExceeded.get()) {
            throw new ResponseStatusException(
                    HttpStatus.TOO_MANY_REQUESTS,
                    "Bir oyuncu bir dakikada en fazla 30 POST isteği gönderebilir."
            );
        }
    }

    private void removeExpired(
            ArrayDeque<Instant> times,
            Instant cutoff
    ) {
        while (!times.isEmpty()
                && !times.peekFirst().isAfter(cutoff)) {
            times.removeFirst();
        }
    }

    private void cleanupOldPlayers(
            Instant now,
            Instant cutoff
    ) {
        long currentMillis = now.toEpochMilli();
        long previousMillis = lastCleanupMillis.get();

        if (currentMillis - previousMillis < WINDOW.toMillis()
                || !lastCleanupMillis.compareAndSet(
                previousMillis,
                currentMillis
        )) {
            return;
        }

        requests.forEach((userId, ignored) ->
                requests.computeIfPresent(userId, (id, times) -> {
                    removeExpired(times, cutoff);
                    return times.isEmpty() ? null : times;
                })
        );
    }
}