package com.bundle.orbit.infrastructure;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ReadListener;
import jakarta.servlet.ServletException;
import jakarta.servlet.ServletInputStream;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletRequestWrapper;
import jakarta.servlet.http.HttpServletResponse;
import java.io.BufferedReader;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.ArrayDeque;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicLong;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

@Component
@Order(Ordered.HIGHEST_PRECEDENCE)
public class ApiBodyLimitFilter extends OncePerRequestFilter {

    private static final int MAX_BODY_BYTES = 8 * 1024;
    private static final int MAX_POSTS_PER_MINUTE = 120;
    private static final int MAX_GUESTS_PER_HOUR = 5;
    private static final Duration POST_WINDOW = Duration.ofMinutes(1);
    private static final Duration GUEST_WINDOW = Duration.ofHours(1);

    private final ConcurrentHashMap<String, ArrayDeque<Long>> requests =
            new ConcurrentHashMap<>();
    private final AtomicLong lastCleanup = new AtomicLong(System.nanoTime());

    @Override
    protected boolean shouldNotFilter(HttpServletRequest request) {
        if (!"POST".equalsIgnoreCase(request.getMethod())) {
            return true;
        }
        return !requestPath(request).startsWith("/api/");
    }

    @Override
    protected void doFilterInternal(
            HttpServletRequest request,
            HttpServletResponse response,
            FilterChain filterChain
    ) throws ServletException, IOException {

        if (request.getContentLengthLong() > MAX_BODY_BYTES) {
            reject(response);
            return;
        }

        byte[] body = request.getInputStream().readNBytes(MAX_BODY_BYTES + 1);
        if (body.length > MAX_BODY_BYTES) {
            reject(response);
            return;
        }

        String path = requestPath(request);
        String source = resolveClientIp(request);

        if (!allow("post:" + source, MAX_POSTS_PER_MINUTE, POST_WINDOW)) {
            rejectRate(response, "Bir dakikada en fazla 120 API isteği gönderilebilir.", 60);
            return;
        }
        if ("/api/auth/guest".equals(path)
                && !allow("guest:" + source, MAX_GUESTS_PER_HOUR, GUEST_WINDOW)) {
            rejectRate(response, "Bir saat içinde en fazla 5 misafir hesabı açılabilir.", 3600);
            return;
        }

        filterChain.doFilter(new CachedBodyRequest(request, body), response);
    }

    private String requestPath(HttpServletRequest request) {
        return request.getRequestURI().substring(request.getContextPath().length());
    }

    private String resolveClientIp(HttpServletRequest request) {
        String forwarded = request.getHeader("X-Forwarded-For");
        if (forwarded != null && !forwarded.isBlank()) {
            String first = forwarded.split(",")[0].trim();
            if (!first.isEmpty()) {
                return first;
            }
        }
        String realIp = request.getHeader("X-Real-IP");
        if (realIp != null && !realIp.isBlank()) {
            return realIp.trim();
        }
        String remote = request.getRemoteAddr();
        return (remote == null || remote.isBlank()) ? "unknown" : remote;
    }

    private boolean allow(String key, int limit, Duration window) {
        long now = System.nanoTime();
        long cutoff = now - window.toNanos();
        AtomicBoolean allowed = new AtomicBoolean(true);

        requests.compute(key, (ignored, times) -> {
            if (times == null) times = new ArrayDeque<>();
            pruneExpired(times, cutoff);
            if (times.size() >= limit) allowed.set(false);
            else times.addLast(now);
            return times;
        });

        cleanup(now);
        return allowed.get();
    }

    private void cleanup(long now) {
        long previous = lastCleanup.get();
        if (now - previous < POST_WINDOW.toNanos()
                || !lastCleanup.compareAndSet(previous, now)) {
            return;
        }
        requests.forEach((key, ignored) -> requests.computeIfPresent(key, (name, times) -> {
            long cutoff = now - (name.startsWith("guest:") ? GUEST_WINDOW : POST_WINDOW).toNanos();
            pruneExpired(times, cutoff);
            return times.isEmpty() ? null : times;
        }));
    }

    private void pruneExpired(ArrayDeque<Long> times, long cutoff) {
        while (!times.isEmpty() && times.peekFirst() <= cutoff) {
            times.removeFirst();
        }
    }

    private void rejectRate(HttpServletResponse response, String message, int retryAfterSeconds)
            throws IOException {
        response.setStatus(429);
        response.setCharacterEncoding(StandardCharsets.UTF_8.name());
        response.setContentType("application/json");
        response.setHeader("Cache-Control", "no-store");
        response.setHeader("Retry-After", String.valueOf(retryAfterSeconds));
        response.getWriter().write(
                "{\"status\":429,\"code\":\"RATE_LIMITED\",\"message\":\"" + message + "\"}"
        );
    }

    private void reject(HttpServletResponse response) throws IOException {
        response.setStatus(413);
        response.setCharacterEncoding(StandardCharsets.UTF_8.name());
        response.setContentType("application/json");
        response.setHeader("Cache-Control", "no-store");
        response.getWriter().write(
                "{\"status\":413,\"code\":\"PAYLOAD_TOO_LARGE\","
                        + "\"message\":\"İstek gövdesi 8 KB sınırını aşıyor.\"}"
        );
    }

    private static class CachedBodyRequest extends HttpServletRequestWrapper {
        private final byte[] body;

        CachedBodyRequest(HttpServletRequest request, byte[] body) {
            super(request);
            this.body = body;
        }

        @Override
        public ServletInputStream getInputStream() {
            ByteArrayInputStream input = new ByteArrayInputStream(body);
            return new ServletInputStream() {
                @Override
                public int read() {
                    return input.read();
                }

                @Override
                public boolean isFinished() {
                    return input.available() == 0;
                }

                @Override
                public boolean isReady() {
                    return true;
                }

                @Override
                public void setReadListener(ReadListener listener) {
                    throw new UnsupportedOperationException(
                            "Bu filtre yalnız eşzamanlı gövde okumayı destekler."
                    );
                }
            };
        }

        @Override
        public BufferedReader getReader() {
            return new BufferedReader(new InputStreamReader(getInputStream(), StandardCharsets.UTF_8));
        }

        @Override
        public int getContentLength() {
            return body.length;
        }

        @Override
        public long getContentLengthLong() {
            return body.length;
        }
    }
}