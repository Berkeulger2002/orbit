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
public class AttemptStartController {

    private final AttemptStartService attemptStartService;
    private final PlayerRateLimiter playerRateLimiter;
    private final GuestAuthorizationService guestAuthorizationService;

    public AttemptStartController(
            AttemptStartService attemptStartService,
            PlayerRateLimiter playerRateLimiter,
            GuestAuthorizationService guestAuthorizationService
    ) {
        this.attemptStartService = attemptStartService;
        this.playerRateLimiter = playerRateLimiter;
        this.guestAuthorizationService = guestAuthorizationService;
    }

    @PostMapping("/start")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void start(
            @RequestHeader(value = HttpHeaders.AUTHORIZATION, required = false)
            String authorization,
            @RequestBody StartRequest request
    ) {
        start(authorization, request, false);
    }

    @PostMapping("/archive/start")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void startArchive(
            @RequestHeader(value = HttpHeaders.AUTHORIZATION, required = false)
            String authorization,
            @RequestBody StartRequest request
    ) {
        start(authorization, request, true);
    }

    private void start(String authorization, StartRequest request,
            boolean archive) {
        if (request == null) {
            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST,
                    "Oyun başlatma isteği gerekli."
            );
        }

        guestAuthorizationService.requireSameUser(
                authorization,
                request.userId()
        );

        playerRateLimiter.check(request.userId());
        if (archive) attemptStartService.startArchive(request);
        else attemptStartService.start(request);
    }
}
