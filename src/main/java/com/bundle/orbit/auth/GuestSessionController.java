package com.bundle.orbit.auth;

import org.springframework.http.CacheControl;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/auth")
public class GuestSessionController {

    private final GuestSessionService guestSessionService;
    private final GuestAuthorizationService guestAuthorizationService;

    public GuestSessionController(
            GuestSessionService guestSessionService,
            GuestAuthorizationService guestAuthorizationService
    ) {
        this.guestSessionService = guestSessionService;
        this.guestAuthorizationService = guestAuthorizationService;
    }

    @PostMapping("/guest")
    public ResponseEntity<GuestSessionService.IssuedSession> createGuest() {
        GuestSessionService.IssuedSession session =
                guestSessionService.create();

        return ResponseEntity.status(HttpStatus.CREATED)
                .cacheControl(CacheControl.noStore())
                .body(session);
    }

    @PostMapping("/logout")
    public ResponseEntity<Void> logout(
            @RequestHeader(value = "Authorization", required = false)
            String authorization
    ) {
        guestAuthorizationService.requireUserId(authorization);
        guestSessionService.revoke(authorization.substring(7));

        return ResponseEntity.noContent()
                .cacheControl(CacheControl.noStore())
                .build();
    }
}