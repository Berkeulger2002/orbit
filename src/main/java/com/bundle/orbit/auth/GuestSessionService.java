package com.bundle.orbit.auth;

import org.springframework.boot.ApplicationRunner;
import org.springframework.data.domain.Sort;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.index.Index;
import org.springframework.data.mongodb.core.index.IndexOperations;
import org.springframework.data.mongodb.core.query.Criteria;
import org.springframework.data.mongodb.core.query.Query;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;

import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.time.Duration;
import java.time.Instant;
import java.util.Base64;
import java.util.HexFormat;
import java.util.UUID;

@Service
public class GuestSessionService implements ApplicationRunner {

    private static final int TOKEN_BYTES = 32;
    private static final Duration SESSION_LIFETIME = Duration.ofDays(180);

    private final MongoTemplate mongoTemplate;
    private final SecureRandom secureRandom = new SecureRandom();

    public GuestSessionService(MongoTemplate mongoTemplate) {
        this.mongoTemplate = mongoTemplate;
    }

    @Override
    public void run(org.springframework.boot.ApplicationArguments args) {
        IndexOperations indexes = mongoTemplate.indexOps(GuestSessionDocument.class);
        indexes.createIndex(new Index()
                .on("tokenHash", Sort.Direction.ASC)
                .unique()
                .named("guest_token_hash_unique"));
        indexes.createIndex(new Index()
                .on("expiresAt", Sort.Direction.ASC)
                .expire(Duration.ZERO)
                .named("guest_session_expiry"));
    }

    public IssuedSession create() {
        byte[] secret = new byte[TOKEN_BYTES];
        secureRandom.nextBytes(secret);

        String token = Base64.getUrlEncoder()
                .withoutPadding()
                .encodeToString(secret);

        String userId = UUID.randomUUID().toString();
        Instant createdAt = Instant.now();
        Instant expiresAt = createdAt.plus(SESSION_LIFETIME);

        GuestSessionDocument document = new GuestSessionDocument(
                userId,
                sha256(secret),
                createdAt,
                expiresAt
        );

        mongoTemplate.insert(document);

        return new IssuedSession(userId, token, expiresAt);
    }

    public String resolveUserId(String token) {
        byte[] secret = decodeToken(token);

        Query query = new Query(
                Criteria.where("tokenHash").is(sha256(secret))
                        .and("expiresAt").gt(Instant.now())
        );

        GuestSessionDocument session =
                mongoTemplate.findOne(query, GuestSessionDocument.class);

        if (session == null) {
            throw unauthorized();
        }

        return session.userId();
    }

    public void revoke(String token) {
        byte[] secret = decodeToken(token);

        Query query = new Query(
                Criteria.where("tokenHash").is(sha256(secret))
                        .and("expiresAt").gt(Instant.now())
        );

        long removed = mongoTemplate.remove(
                query,
                GuestSessionDocument.class
        ).getDeletedCount();

        if (removed != 1) {
            throw unauthorized();
        }
    }

    private byte[] decodeToken(String token) {
        if (token == null || token.length() != 43) {
            throw unauthorized();
        }

        try {
            byte[] secret = Base64.getUrlDecoder().decode(token);

            if (secret.length != TOKEN_BYTES ||
                    !Base64.getUrlEncoder()
                            .withoutPadding()
                            .encodeToString(secret)
                            .equals(token)) {
                throw unauthorized();
            }

            return secret;
        } catch (IllegalArgumentException exception) {
            throw unauthorized();
        }
    }

    private String sha256(byte[] value) {
        try {
            byte[] hash = MessageDigest.getInstance("SHA-256")
                    .digest(value);
            return HexFormat.of().formatHex(hash);
        } catch (NoSuchAlgorithmException exception) {
            throw new IllegalStateException(
                    "SHA-256 kullanılamıyor.", exception
            );
        }
    }

    private ResponseStatusException unauthorized() {
        return new ResponseStatusException(
                HttpStatus.UNAUTHORIZED,
                "Geçersiz veya süresi dolmuş oyuncu oturumu."
        );
    }

    public record IssuedSession(
            String userId,
            String token,
            Instant expiresAt
    ) {
    }
}
