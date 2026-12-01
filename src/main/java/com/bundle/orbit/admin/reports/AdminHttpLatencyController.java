package com.bundle.orbit.admin.reports;

import io.micrometer.core.instrument.MeterRegistry;
import io.micrometer.core.instrument.Timer;
import io.micrometer.core.instrument.distribution.ValueAtPercentile;
import org.springframework.http.CacheControl;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.concurrent.TimeUnit;

@RestController
@RequestMapping("/api/admin/latency")
public class AdminHttpLatencyController {

    private final MeterRegistry meterRegistry;

    public AdminHttpLatencyController(MeterRegistry meterRegistry) {
        this.meterRegistry = meterRegistry;
    }

    @GetMapping
    public ResponseEntity<List<EndpointLatency>> get() {
        List<EndpointLatency> latencies = new ArrayList<>();

        for (Timer timer : meterRegistry.find("http.server.requests").timers()) {
            if (timer.count() == 0) {
                continue;
            }

            Map<String, String> tags = new TreeMap<>();
            timer.getId().getTags().forEach(tag ->
                    tags.put(tag.getKey(), tag.getValue())
            );

            Double p95Millis = null;
            for (ValueAtPercentile value : timer.takeSnapshot().percentileValues()) {
                if (Double.compare(value.percentile(), 0.95) == 0) {
                    double millis = value.value(TimeUnit.MILLISECONDS);
                    if (Double.isFinite(millis)) {
                        p95Millis = millis;
                    }
                    break;
                }
            }

            latencies.add(new EndpointLatency(tags, timer.count(), p95Millis));
        }

        latencies.sort(Comparator.comparing(
                entry -> entry.tags().toString()
        ));

        return ResponseEntity.ok()
                .cacheControl(CacheControl.noStore())
                .body(latencies);
    }

    public record EndpointLatency(
            Map<String, String> tags,
            long requestCount,
            Double p95Millis
    ) {
    }
}
