package com.bundle.orbit.auth;

import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;

@Service
public class GuestAuthorizationService {

    private final GuestSessionService guestSessionService;
    private final HostTokenVerifier hostTokens;

    public GuestAuthorizationService(
            GuestSessionService guestSessionService,
            HostTokenVerifier hostTokens
    ) {
        this.guestSessionService = guestSessionService;
        this.hostTokens = hostTokens;
    }

    public String requireUserId(String authorization) {
        if (authorization == null ||
                !authorization.regionMatches(
                        true, 0, "Bearer ", 0, 7
                )) {
            throw new ResponseStatusException(
                    HttpStatus.UNAUTHORIZED,
                    "Oyuncu oturumu gerekli."
            );
        }

        String token = authorization.substring(7);
        if (token.startsWith("host.")) {
            return hostTokens.requireUserId(token);
        }
        return guestSessionService.resolveUserId(token);
    }

    public void requireSameUser(
            String authorization,
            String requestedUserId
    ) {
        String authenticatedUserId = requireUserId(authorization);

        if (!authenticatedUserId.equals(requestedUserId)) {
            throw new ResponseStatusException(
                    HttpStatus.FORBIDDEN,
                    "Başka bir oyuncunun kaydına erişilemez."
            );
        }
    }
}
