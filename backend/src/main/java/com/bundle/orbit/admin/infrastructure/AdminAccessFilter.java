package com.bundle.orbit.admin.infrastructure;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;
import org.springframework.web.cors.CorsUtils;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;

@Component
@Order(Ordered.HIGHEST_PRECEDENCE + 1)
public class AdminAccessFilter extends OncePerRequestFilter {

    private final String adminToken;

    public AdminAccessFilter(
            @Value("${ORBIT_ADMIN_TOKEN:}") String adminToken
    ) {
        this.adminToken = adminToken;
    }

    @Override
    protected boolean shouldNotFilter(HttpServletRequest request) {
        if (CorsUtils.isPreFlightRequest(request)) {
            return true;
        }

        String path = request.getServletPath();

        return !path.equals("/api/admin")
                && !path.startsWith("/api/admin/");
    }

    @Override
    protected void doFilterInternal(
            HttpServletRequest request,
            HttpServletResponse response,
            FilterChain chain
    ) throws ServletException, IOException {
        if (adminToken.isBlank()) {
            reject(response, HttpServletResponse.SC_SERVICE_UNAVAILABLE,
                    "ADMIN_NOT_CONFIGURED");
            return;
        }

        String suppliedToken = request.getHeader("X-Orbit-Admin-Token");

        if (suppliedToken == null || !MessageDigest.isEqual(
                adminToken.getBytes(StandardCharsets.UTF_8),
                suppliedToken.getBytes(StandardCharsets.UTF_8)
        )) {
            reject(response, HttpServletResponse.SC_UNAUTHORIZED,
                    "ADMIN_UNAUTHORIZED");
            return;
        }

        chain.doFilter(request, response);
    }

    private void reject(
            HttpServletResponse response,
            int status,
            String code
    ) throws IOException {
        response.setStatus(status);
        response.setCharacterEncoding(StandardCharsets.UTF_8.name());
        response.setContentType("application/json");
        response.getWriter().write(
                "{\"status\":" + status + ",\"code\":\"" + code + "\"}"
        );
    }
}
