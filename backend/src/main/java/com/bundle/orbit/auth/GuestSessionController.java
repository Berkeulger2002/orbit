package com.bundle.orbit.auth;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.CacheControl;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

@RestController
@RequestMapping("/api/auth")
public class GuestSessionController {

    private final GuestSessionService guestSessionService;
    private final GuestAuthorizationService guestAuthorizationService;
    private final boolean allowGuests;

    public GuestSessionController(
            GuestSessionService guestSessionService,
            GuestAuthorizationService guestAuthorizationService,
            @Value("${ORBIT_ALLOW_GUESTS:false}") boolean allowGuests
    ) {
        this.guestSessionService = guestSessionService;
        this.guestAuthorizationService = guestAuthorizationService;
        this.allowGuests = allowGuests;
    }

    @PostMapping("/guest")
    public ResponseEntity<GuestSessionService.IssuedSession> createGuest() {
        if (!allowGuests) {
            throw new ResponseStatusException(
                    HttpStatus.FORBIDDEN,
                    "Misafir oturumu bu ortamda kapalı."
            );
        }
        GuestSessionService.IssuedSession session = guestSessionService.create();

        return ResponseEntity.status(HttpStatus.CREATED)
                .cacheControl(CacheControl.noStore())
                .body(session);
    }

    @PostMapping("/logout")
    public ResponseEntity<Void> logout(
            @RequestHeader(value = "Authorization", required = false) String authorization
    ) {
        guestAuthorizationService.requireUserId(authorization);
        guestSessionService.revoke(authorization.substring(7));

        return ResponseEntity.noContent()
                .cacheControl(CacheControl.noStore())
                .build();
    }
}