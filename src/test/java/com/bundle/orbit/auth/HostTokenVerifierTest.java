package com.bundle.orbit.auth;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.Base64;
import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import org.junit.jupiter.api.Test;
import org.springframework.web.server.ResponseStatusException;

class HostTokenVerifierTest {
    private static final String SECRET = "0123456789abcdef0123456789abcdef";
    private final HostTokenVerifier verifier = new HostTokenVerifier(SECRET);

    @Test
    void acceptsOnlySignedUnexpiredIdentity() throws Exception {
        String player = Base64.getUrlEncoder().withoutPadding()
                .encodeToString("player_7".getBytes(StandardCharsets.UTF_8));
        String message = "host." + player + "."
                + Instant.now().plusSeconds(300).getEpochSecond();
        assertEquals("host:player_7", verifier.requireUserId(message + "." + sign(message)));
        assertThrows(ResponseStatusException.class,
                () -> verifier.requireUserId(message + ".bad-signature"));
    }

    @Test
    void rewardProofMustMatchPlayerDateAndRevision() throws Exception {
        String player = Base64.getUrlEncoder().withoutPadding()
                .encodeToString("host:player_7".getBytes(StandardCharsets.UTF_8));
        String message = "ad." + player + ".2026-12-03.2."
                + Instant.now().plusSeconds(120).getEpochSecond();
        String proof = message + "." + sign(message);
        verifier.requireReward("host:player_7", "2026-12-03", 2, proof);
        assertThrows(ResponseStatusException.class,
                () -> verifier.requireReward("host:player_7", "2026-12-03", 3, proof));
        assertThrows(ResponseStatusException.class,
                () -> verifier.requireReward("host:other", "2026-12-03", 2, proof));
    }

    private String sign(String value) throws Exception {
        Mac mac = Mac.getInstance("HmacSHA256");
        mac.init(new SecretKeySpec(SECRET.getBytes(StandardCharsets.UTF_8), "HmacSHA256"));
        return Base64.getUrlEncoder().withoutPadding()
                .encodeToString(mac.doFinal(value.getBytes(StandardCharsets.UTF_8)));
    }
}
