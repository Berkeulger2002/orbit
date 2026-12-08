package com.bundle.orbit.attempt.play;

import com.bundle.orbit.auth.GuestAuthorizationService;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

@RestController
@RequestMapping("/api")
public class AttemptPlayController {

    private final AttemptStartService attemptStartService;
    private final AttemptResultService attemptResultService;
    private final PlayerRateLimiter playerRateLimiter;
    private final GuestAuthorizationService guestAuthorizationService;

    public AttemptPlayController(
            AttemptStartService attemptStartService,
            AttemptResultService attemptResultService,
            PlayerRateLimiter playerRateLimiter,
            GuestAuthorizationService guestAuthorizationService
    ) {
        this.attemptStartService = attemptStartService;
        this.attemptResultService = attemptResultService;
        this.playerRateLimiter = playerRateLimiter;
        this.guestAuthorizationService = guestAuthorizationService;
    }

    @PostMapping("/start")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void start(
            @RequestHeader(value = HttpHeaders.AUTHORIZATION, required = false) String authorization,
            @RequestBody AttemptStartService.StartRequest request
    ) {
        start(authorization, request, false);
    }

    @PostMapping("/archive/start")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void startArchive(
            @RequestHeader(value = HttpHeaders.AUTHORIZATION, required = false) String authorization,
            @RequestBody AttemptStartService.StartRequest request
    ) {
        start(authorization, request, true);
    }

    @PostMapping("/result")
    public AttemptResultService.ResultResponse submit(
            @RequestHeader(value = HttpHeaders.AUTHORIZATION, required = false) String authorization,
            @RequestBody AttemptResultService.ResultRequest request
    ) {
        return submit(authorization, request, false);
    }

    @PostMapping("/archive/result")
    public AttemptResultService.ResultResponse submitArchive(
            @RequestHeader(value = HttpHeaders.AUTHORIZATION, required = false) String authorization,
            @RequestBody AttemptResultService.ResultRequest request
    ) {
        return submit(authorization, request, true);
    }

    private void start(String authorization, AttemptStartService.StartRequest request, boolean archive) {
        if (request == null) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Oyun başlatma isteği gerekli.");
        }
        authorizeAndLimit(authorization, request.userId());
        if (archive) {
            attemptStartService.startArchive(request);
        } else {
            attemptStartService.start(request);
        }
    }

    private AttemptResultService.ResultResponse submit(
            String authorization,
            AttemptResultService.ResultRequest request,
            boolean archive
    ) {
        if (request == null) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Oyun sonucu isteği gerekli.");
        }
        authorizeAndLimit(authorization, request.userId());
        return archive
                ? attemptResultService.submitArchive(request)
                : attemptResultService.submit(request);
    }

    private void authorizeAndLimit(String authorization, String userId) {
        guestAuthorizationService.requireSameUser(authorization, userId);
        playerRateLimiter.check(userId);
    }
}