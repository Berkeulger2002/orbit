package com.bundle.orbit.attempt.retry;

import org.springframework.http.HttpHeaders;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/retry")
public class ReplayController {
    private final ReplayService service;

    public ReplayController(ReplayService service) {
        this.service = service;
    }

    @PostMapping("/start")
    public ReplayService.Run start(
            @RequestHeader(value = HttpHeaders.AUTHORIZATION, required = false)
            String bearer,
            @RequestBody ReplayService.StartRequest request) {
        return service.start(bearer, request);
    }

    @PostMapping("/result")
    public ReplayService.Result finish(
            @RequestHeader(value = HttpHeaders.AUTHORIZATION, required = false)
            String bearer,
            @RequestBody ReplayService.FinishRequest request) {
        return service.finish(bearer, request);
    }

    @GetMapping("/stats")
    public ReplayService.Stats stats(
            @RequestHeader(value = HttpHeaders.AUTHORIZATION, required = false)
            String bearer,
            @RequestParam String userId) {
        return service.stats(bearer, userId);
    }
}
