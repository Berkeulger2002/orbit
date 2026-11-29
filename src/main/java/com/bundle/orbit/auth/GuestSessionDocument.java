package com.bundle.orbit.auth;

import org.springframework.data.annotation.Id;
import org.springframework.data.mongodb.core.index.Indexed;
import org.springframework.data.mongodb.core.mapping.Document;

import java.time.Instant;

@Document(collection = "guest-sessions")
public record GuestSessionDocument(

        @Id
        String userId,

        @Indexed(name = "guest_token_hash_unique", unique = true)
        String tokenHash,

        Instant createdAt,

        @Indexed(name = "guest_session_expiry", expireAfter = "0s")
        Instant expiresAt
) {
}