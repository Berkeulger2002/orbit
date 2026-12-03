package com.bundle.orbit.infrastructure;

import java.nio.charset.StandardCharsets;
import jakarta.servlet.ServletException;
import java.io.IOException;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockFilterChain;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

import static org.junit.jupiter.api.Assertions.assertEquals;

class ApiBodyLimitFilterTest {
    @Test
    void bodyLimitCoversAdminAndGuestPosts() throws Exception {
        ApiBodyLimitFilter filter = new ApiBodyLimitFilter();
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
        ApiBodyLimitFilter filter = new ApiBodyLimitFilter();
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

        ApiBodyLimitFilter allPosts = new ApiBodyLimitFilter();
        for (int i = 0; i < 120; i++) {
            assertEquals(200, send(allPosts, "/api/admin/levels/publish",
                    "{}", "192.0.2.4").getStatus());
        }
        assertEquals(429, send(allPosts, "/api/retry/start", "{}",
                "192.0.2.4").getStatus());
    }

    private static MockHttpServletResponse send(ApiBodyLimitFilter filter,
            String path, String body, String address)
            throws ServletException, IOException {
        MockHttpServletRequest request = new MockHttpServletRequest("POST", path);
        request.setRemoteAddr(address);
        request.setContent(body.getBytes(StandardCharsets.UTF_8));
        MockHttpServletResponse response = new MockHttpServletResponse();
        filter.doFilter(request, response, new MockFilterChain());
        return response;
    }
}
