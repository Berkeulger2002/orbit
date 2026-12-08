package com.bundle.orbit.auth;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.Instant;
import java.util.Base64;
import java.util.regex.Pattern;
import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;
import org.springframework.web.server.ResponseStatusException;

@Component
public class HostTokenVerifier {
    private static final Pattern PLAYER_ID = Pattern.compile("[A-Za-z0-9_-]{1,80}");
    private final byte[] secret;

    public HostTokenVerifier(@Value("${ORBIT_HOST_SECRET:}") String secret) {
        this.secret = secret.getBytes(StandardCharsets.UTF_8);
    }

    public String requireUserId(String token) {
        if (secret.length < 32 || token == null) throw unauthorized();
        String[] parts = token.split("\\.", -1);
        if (parts.length != 4 || !"host".equals(parts[0])) throw unauthorized();
        String signed = parts[0] + "." + parts[1] + "." + parts[2];
        try {
            byte[] supplied = Base64.getUrlDecoder().decode(parts[3]);
            if (!MessageDigest.isEqual(sign(signed), supplied)) throw unauthorized();
            String playerId = new String(Base64.getUrlDecoder().decode(parts[1]),
                    StandardCharsets.UTF_8);
            long expiresAt = Long.parseLong(parts[2]);
            long now = Instant.now().getEpochSecond();
            if (!PLAYER_ID.matcher(playerId).matches()
                    || expiresAt <= now || expiresAt > now + 86_400) {
                throw unauthorized();
            }
            return "host:" + playerId;
        } catch (IllegalArgumentException exception) {
            throw unauthorized();
        }
    }

    public void requireReward(String userId, String date, int revision,
            String proof) {
        if (secret.length < 32) return; // Yerel bağımsız demo.
        if (proof == null || !userId.startsWith("host:")) throw unauthorized();
        String[] parts = proof.split("\\.", -1);
        if (parts.length != 6 || !"ad".equals(parts[0])) throw unauthorized();
        String signed = String.join(".", parts[0], parts[1], parts[2],
                parts[3], parts[4]);
        try {
            String claimedUser = new String(Base64.getUrlDecoder().decode(parts[1]),
                    StandardCharsets.UTF_8);
            long expiresAt = Long.parseLong(parts[4]);
            long now = Instant.now().getEpochSecond();
            if (!claimedUser.equals(userId) || !parts[2].equals(date)
                    || Integer.parseInt(parts[3]) != revision
                    || expiresAt <= now || expiresAt > now + 86_400
                    || !MessageDigest.isEqual(sign(signed),
                            Base64.getUrlDecoder().decode(parts[5]))) {
                throw unauthorized();
            }
        } catch (IllegalArgumentException exception) {
            throw unauthorized();
        }
    }

    private byte[] sign(String value) {
        try {
            Mac mac = Mac.getInstance("HmacSHA256");
            mac.init(new SecretKeySpec(secret, "HmacSHA256"));
            return mac.doFinal(value.getBytes(StandardCharsets.UTF_8));
        } catch (Exception exception) {
            throw new IllegalStateException("Host imzası doğrulanamadı.", exception);
        }
    }

    private ResponseStatusException unauthorized() {
        return new ResponseStatusException(HttpStatus.UNAUTHORIZED,
                "Geçersiz veya süresi dolmuş host oyuncu tokenı.");
    }
}
