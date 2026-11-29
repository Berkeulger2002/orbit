package com.bundle.orbit.attempt;

import java.util.Optional;

import org.springframework.data.mongodb.repository.MongoRepository;

public interface AttemptRepository
        extends MongoRepository<AttemptDocument, String> {

    Optional<AttemptDocument> findByUserIdAndDate(
            String userId,
            String date
    );
}