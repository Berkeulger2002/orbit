package com.bundle.orbit.auth;

import org.springframework.boot.ApplicationRunner;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.data.domain.Sort;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.index.Index;
import org.springframework.data.mongodb.core.index.IndexOperations;

import java.time.Duration;

@Configuration
public class GuestSessionIndexInitializer {

    @Bean
    ApplicationRunner guestSessionIndexes(MongoTemplate mongoTemplate) {
        return args -> {
            IndexOperations indexes =
                    mongoTemplate.indexOps(GuestSessionDocument.class);

            indexes.createIndex(
                    new Index()
                            .on("tokenHash", Sort.Direction.ASC)
                            .unique()
                            .named("guest_token_hash_unique")
            );

            indexes.createIndex(
                    new Index()
                            .on("expiresAt", Sort.Direction.ASC)
                            .expire(Duration.ZERO)
                            .named("guest_session_expiry")
            );
        };
    }
}