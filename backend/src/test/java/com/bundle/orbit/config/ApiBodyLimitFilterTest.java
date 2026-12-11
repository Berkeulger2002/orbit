package com.bundle.orbit.config;

import java.nio.charset.StandardCharsets;
import jakarta.servlet.ServletException;
import java.io.IOException;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockFilterChain;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.mock.env.MockEnvironment;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

class ApiBodyLimitFilterTest {
    @Test
    void stagingAndProdRequireTrustedProxyCidrs() {
        for (String profile : new String[]{"staging", "prod"}) {
            MockEnvironment environment = new MockEnvironment();
            environment.setActiveProfiles(profile);
            assertThrows(IllegalStateException.class,
                    () -> new ApiBodyLimitFilter("", environment));
            new ApiBodyLimitFilter("10.0.0.0/8", environment);
        }
    }

    @Test
    void bodyLimitCoversAdminAndGuestPosts() throws Exception {
        ApiBodyLimitFilter filter = new ApiBodyLimitFilter("");
        assertEquals(413, send(filter, "/api/admin/levels/validate",
                "a".repeat(8193), "192.0.2.1").getStatus());
        assertEquals(413, send(filter, "/api/auth/guest",
                "a".repeat(8193), "192.0.2.1").getStatus());
        assertEquals(200, send(filter, "/api/admin/levels/validate",
                "a".repeat(8192), "192.0.2.1").getStatus());
    }

    @Test
    void allPostsHaveRateLimitAndGuestCreationHasLowerLimit()
            throws Exception {
        ApiBodyLimitFilter filter = new ApiBodyLimitFilter("");
        for (int i = 0; i < 5; i++) {
            assertEquals(200, send(filter, "/api/auth/guest", "",
                    "192.0.2.2").getStatus());
        }
        MockHttpServletResponse sixth = send(filter, "/api/auth/guest",
                "", "192.0.2.2");
        assertEquals(429, sixth.getStatus());
        assertEquals("3600", sixth.getHeader("Retry-After"));
        assertEquals(200, send(filter, "/api/auth/guest", "",
                "192.0.2.3").getStatus());

        ApiBodyLimitFilter allPosts = new ApiBodyLimitFilter("");
        for (int i = 0; i < 120; i++) {
            assertEquals(200, send(allPosts, "/api/admin/levels/publish",
                    "{}", "192.0.2.4").getStatus());
        }
        assertEquals(429, send(allPosts, "/api/start", "{}",
                "192.0.2.4").getStatus());
    }

    @Test
    void untrustedHeadersCannotEvadeGuestOrPostLimits() throws Exception {
        ApiBodyLimitFilter guests = new ApiBodyLimitFilter("");
        for (int i = 0; i < 5; i++) {
            assertEquals(200, send(guests, "/api/auth/guest", "", "192.0.2.10",
                    "198.51.100." + i, "203.0.113." + i).getStatus());
        }
        assertEquals(429, send(guests, "/api/auth/guest", "", "192.0.2.10",
                "198.51.100.99", "203.0.113.99").getStatus());

        ApiBodyLimitFilter posts = new ApiBodyLimitFilter("");
        for (int i = 0; i < 120; i++) {
            assertEquals(200, send(posts, "/api/start", "{}", "192.0.2.11",
                    "198.51.100." + i, null).getStatus());
        }
        assertEquals(429, send(posts, "/api/start", "{}", "192.0.2.11",
                "198.51.100.250", null).getStatus());
    }

    @Test
    void trustedProxyUsesLastForwardedAddress() throws Exception {
        ApiBodyLimitFilter filter = new ApiBodyLimitFilter("10.0.0.0/8");
        for (int i = 0; i < 5; i++) {
            assertEquals(200, send(filter, "/api/auth/guest", "", "10.0.0.4",
                    "198.51.100." + i + ", 192.0.2.20", null).getStatus());
        }
        assertEquals(429, send(filter, "/api/auth/guest", "", "10.0.0.4",
                "198.51.100.99, 192.0.2.20", null).getStatus());
        assertEquals(200, send(filter, "/api/auth/guest", "", "10.0.0.4",
                "198.51.100.99, 192.0.2.21", null).getStatus());
    }

    private static MockHttpServletResponse send(ApiBodyLimitFilter filter,
            String path, String body, String address)
            throws ServletException, IOException {
        return send(filter, path, body, address, null, null);
    }

    private static MockHttpServletResponse send(ApiBodyLimitFilter filter,
            String path, String body, String address, String forwarded, String realIp)
            throws ServletException, IOException {
        MockHttpServletRequest request = new MockHttpServletRequest("POST", path);
        request.setRemoteAddr(address);
        if (forwarded != null) request.addHeader("X-Forwarded-For", forwarded);
        if (realIp != null) request.addHeader("X-Real-IP", realIp);
        request.setContent(body.getBytes(StandardCharsets.UTF_8));
        MockHttpServletResponse response = new MockHttpServletResponse();
        filter.doFilter(request, response, new MockFilterChain());
        return response;
    }
}
