package com.bundle.orbit.attempt.play;

import com.bundle.orbit.auth.GuestAuthorizationService;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

@RestController
@RequestMapping("/api")
public class AttemptResultController {

    private final AttemptResultService attemptResultService;
    private final PlayerRateLimiter playerRateLimiter;
    private final GuestAuthorizationService guestAuthorizationService;

    public AttemptResultController(
            AttemptResultService attemptResultService,
            PlayerRateLimiter playerRateLimiter,
            GuestAuthorizationService guestAuthorizationService
    ) {
        this.attemptResultService = attemptResultService;
        this.playerRateLimiter = playerRateLimiter;
        this.guestAuthorizationService = guestAuthorizationService;
    }

    @PostMapping("/result")
    public AttemptResultService.ResultResponse submit(
            @RequestHeader(value = HttpHeaders.AUTHORIZATION, required = false)
            String authorization,
            @RequestBody ResultRequest request
    ) {
        return submit(authorization, request, false);
    }

    @PostMapping("/archive/result")
    public AttemptResultService.ResultResponse submitArchive(
            @RequestHeader(value = HttpHeaders.AUTHORIZATION, required = false)
            String authorization,
            @RequestBody ResultRequest request
    ) {
        return submit(authorization, request, true);
    }

    private AttemptResultService.ResultResponse submit(
            String authorization, ResultRequest request, boolean archive) {
        if (request == null) {
            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST,
                    "Oyun sonucu isteği gerekli."
            );
        }

        guestAuthorizationService.requireSameUser(
                authorization,
                request.userId()
        );

        playerRateLimiter.check(request.userId());
        return archive ? attemptResultService.submitArchive(request)
                : attemptResultService.submit(request);
    }
}
