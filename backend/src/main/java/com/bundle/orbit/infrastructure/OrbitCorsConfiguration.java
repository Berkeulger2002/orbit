package com.bundle.orbit.infrastructure;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Configuration;
import org.springframework.web.servlet.config.annotation.CorsRegistry;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;

import java.util.Arrays;

@Configuration
public class OrbitCorsConfiguration implements WebMvcConfigurer {

    private final String[] allowedOrigins;

    public OrbitCorsConfiguration(
            @Value("${ORBIT_ALLOWED_ORIGINS:http://localhost:5173,http://127.0.0.1:5173}")
            String origins
    ) {
        this.allowedOrigins = Arrays.stream(origins.split(","))
                .map(String::trim)
                .filter(origin -> !origin.isEmpty())
                .toArray(String[]::new);
    }

    @Override
    public void addCorsMappings(CorsRegistry registry) {
        registry.addMapping("/api/**")
                .allowedOrigins(allowedOrigins)
                .allowedMethods("GET", "POST", "OPTIONS")
                .allowedHeaders(
                        "Authorization",
                        "Content-Type",
                        "X-Orbit-Admin-Token"
                )
                .allowCredentials(false)
                .maxAge(600);
    }
}