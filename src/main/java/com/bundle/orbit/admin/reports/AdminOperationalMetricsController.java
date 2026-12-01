package com.bundle.orbit.admin.reports;

import com.bundle.orbit.attempt.AttemptDocument;
import io.micrometer.core.instrument.MeterRegistry;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.query.Criteria;
import org.springframework.data.mongodb.core.query.Query;
import org.springframework.http.CacheControl;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

import java.time.LocalDate;
import java.time.format.DateTimeParseException;

@RestController
@RequestMapping("/api/admin/operations")
public class AdminOperationalMetricsController {

    private final MongoTemplate mongoTemplate;
    private final MeterRegistry meterRegistry;

    public AdminOperationalMetricsController(
            MongoTemplate mongoTemplate,
            MeterRegistry meterRegistry
    ) {
        this.mongoTemplate = mongoTemplate;
        this.meterRegistry = meterRegistry;
    }

    @GetMapping
    public ResponseEntity<OperationalMetricsResponse> get(
            @RequestParam String date
    ) {
        try {
            LocalDate.parse(date);
        } catch (DateTimeParseException exception) {
            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST,
                    "date YYYY-MM-DD biçiminde olmalıdır."
            );
        }

        long unverifiedResults = mongoTemplate.count(
                new Query(Criteria.where("date").is(date)
                        .and("retryNumber").is(0)
                        .and("result.verified").is(false)),
                AttemptDocument.class
        );

        double noLevelResponsesSinceStartup = meterRegistry
                .counter("orbit.no_level.responses")
                .count();

        return ResponseEntity.ok()
                .cacheControl(CacheControl.noStore())
                .body(new OperationalMetricsResponse(
                        date,
                        unverifiedResults,
                        noLevelResponsesSinceStartup
                ));
    }

    public record OperationalMetricsResponse(
            String date,
            long unverifiedResults,
            double noLevelResponsesSinceStartup
    ) {
    }
}
