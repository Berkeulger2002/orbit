package com.bundle.orbit.infrastructure;

import com.bundle.orbit.level.service.LevelContractValidator;
import com.bundle.orbit.level.service.LevelService;
import io.micrometer.core.instrument.Counter;
import io.micrometer.core.instrument.MeterRegistry;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.http.HttpStatus;
import org.springframework.http.HttpStatusCode;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.web.bind.MissingServletRequestParameterException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.server.ResponseStatusException;

import java.time.Instant;

@RestControllerAdvice
public class ApiExceptionHandler {

    private final Counter noLevelResponses;

    public ApiExceptionHandler(MeterRegistry meterRegistry) {
        this.noLevelResponses = meterRegistry.counter("orbit.no_level.responses");
    }

    @ExceptionHandler(LevelService.NoLevelException.class)
    public ResponseEntity<ApiError> noLevel(
            HttpServletRequest request
    ) {
        return error(
                HttpStatus.NOT_FOUND,
                "NO_LEVEL",
                "Bu tarih için oynanabilir bölüm bulunamadı.",
                request
        );
    }

    @ExceptionHandler(LevelContractValidator.InvalidLevelException.class)
    public ResponseEntity<ApiError> invalidLevel(
            HttpServletRequest request
    ) {
        return error(
                HttpStatus.NOT_FOUND,
                "NO_LEVEL",
                "Bu bölüm şu anda kullanılamıyor.",
                request
        );
    }

    @ExceptionHandler(ResponseStatusException.class)
    public ResponseEntity<ApiError> responseStatus(
            ResponseStatusException exception,
            HttpServletRequest request
    ) {
        int status = exception.getStatusCode().value();

        String code = switch (status) {
            case 400 -> "BAD_REQUEST";
            case 404 -> "NOT_FOUND";
            case 409 -> "CONFLICT";
            case 413 -> "PAYLOAD_TOO_LARGE";
            case 429 -> "RATE_LIMITED";
            default -> "HTTP_ERROR";
        };

        String message = exception.getReason() == null
                ? "İstek işlenemedi."
                : exception.getReason();

        return error(
                exception.getStatusCode(),
                code,
                message,
                request
        );
    }

    @ExceptionHandler(HttpMessageNotReadableException.class)
    public ResponseEntity<ApiError> invalidJson(
            HttpServletRequest request
    ) {
        return error(
                HttpStatus.BAD_REQUEST,
                "INVALID_JSON",
                "JSON gövdesi geçersiz.",
                request
        );
    }

    @ExceptionHandler(MissingServletRequestParameterException.class)
    public ResponseEntity<ApiError> missingParameter(
            MissingServletRequestParameterException exception,
            HttpServletRequest request
    ) {
        return error(
                HttpStatus.BAD_REQUEST,
                "MISSING_PARAMETER",
                "Zorunlu parametre eksik: "
                        + exception.getParameterName(),
                request
        );
    }

    private ResponseEntity<ApiError> error(
            HttpStatusCode status,
            String code,
            String message,
            HttpServletRequest request
    ) {
        if ("NO_LEVEL".equals(code)) {
            noLevelResponses.increment();
        }

        ApiError body = new ApiError(
                Instant.now(),
                status.value(),
                code,
                message,
                request.getRequestURI()
        );

        return ResponseEntity.status(status).body(body);
    }

    public record ApiError(
            Instant timestamp,
            int status,
            String code,
            String message,
            String path
    ) {
    }
}
