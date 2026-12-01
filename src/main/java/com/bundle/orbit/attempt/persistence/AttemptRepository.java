package com.bundle.orbit.attempt.persistence;

import java.util.Optional;

import org.springframework.data.mongodb.repository.MongoRepository;

import com.bundle.orbit.attempt.AttemptDocument;

public interface AttemptRepository
        extends MongoRepository<AttemptDocument, String> {

    default Optional<AttemptDocument> findByUserIdAndDate(String userId, String date) {
        return findById(userId + ":" + date + ":0");
    }
}
