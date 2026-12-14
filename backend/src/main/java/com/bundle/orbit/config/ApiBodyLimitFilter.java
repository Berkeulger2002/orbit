package com.bundle.orbit.config;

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
import java.net.InetAddress;
import java.net.UnknownHostException;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.List;
import java.util.Arrays;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicLong;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.core.env.Environment;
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
    private final List<TrustedProxy> trustedProxies;

    @Autowired
    public ApiBodyLimitFilter(@Value("${ORBIT_TRUSTED_PROXY_CIDRS:}") String trustedProxyCidrs,
                              Environment environment) {
        this(trustedProxyCidrs, Arrays.stream(environment.getActiveProfiles())
                .anyMatch(profile -> profile.equals("staging") || profile.equals("prod")));
    }

    ApiBodyLimitFilter(String trustedProxyCidrs) {
        this(trustedProxyCidrs, false);
    }

    private ApiBodyLimitFilter(String trustedProxyCidrs, boolean required) {
        trustedProxies = new ArrayList<>();
        if (required && (trustedProxyCidrs == null || trustedProxyCidrs.isBlank())) {
            throw new IllegalStateException(
                    "Staging/prod için ORBIT_TRUSTED_PROXY_CIDRS zorunludur.");
        }
        if (trustedProxyCidrs == null || trustedProxyCidrs.isBlank()) return;
        for (String entry : trustedProxyCidrs.split(",")) {
            trustedProxies.add(TrustedProxy.parse(entry.trim()));
        }
    }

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
        String remote = request.getRemoteAddr();
        String source = (remote == null || remote.isBlank()) ? "unknown" : remote;
        if (trustedProxies.stream().noneMatch(proxy -> proxy.matches(source))) {
            return source;
        }

        String last = null;
        var headers = request.getHeaders("X-Forwarded-For");
        while (headers.hasMoreElements()) {
            for (String entry : headers.nextElement().split(",")) {
                last = entry.trim();
            }
        }
        return literalAddress(last) == null ? source : last;
    }

    private static byte[] literalAddress(String address) {
        if (address == null || (address.contains(":")
                ? !address.matches("[0-9a-fA-F:.]+")
                : !address.matches("[0-9.]+") || !address.contains("."))) return null;
        try {
            return InetAddress.getByName(address).getAddress();
        } catch (UnknownHostException exception) {
            return null;
        }
    }

    private record TrustedProxy(byte[] network, int prefixBits) {
        static TrustedProxy parse(String cidr) {
            String[] parts = cidr.split("/", -1);
            byte[] network = literalAddress(parts[0]);
            if (parts.length > 2 || network == null) {
                throw new IllegalArgumentException("Geçersiz ORBIT_TRUSTED_PROXY_CIDRS: " + cidr);
            }
            int prefix;
            try {
                prefix = parts.length == 1 ? network.length * 8 : Integer.parseInt(parts[1]);
            } catch (NumberFormatException exception) {
                throw new IllegalArgumentException("Geçersiz ORBIT_TRUSTED_PROXY_CIDRS: " + cidr, exception);
            }
            if (prefix < 0 || prefix > network.length * 8) {
                throw new IllegalArgumentException("Geçersiz ORBIT_TRUSTED_PROXY_CIDRS: " + cidr);
            }
            return new TrustedProxy(network, prefix);
        }

        boolean matches(String address) {
            byte[] candidate = literalAddress(address);
            if (candidate == null || candidate.length != network.length) return false;
            int wholeBytes = prefixBits / 8;
            int remainingBits = prefixBits % 8;
            for (int index = 0; index < wholeBytes; index++) {
                if (candidate[index] != network[index]) return false;
            }
            if (remainingBits == 0) return true;
            int mask = 0xff << (8 - remainingBits);
            return ((candidate[wholeBytes] ^ network[wholeBytes]) & mask) == 0;
        }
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
