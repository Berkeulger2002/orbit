package com.bundle.orbit.attempt.persistence;

import java.util.Optional;

import org.springframework.data.mongodb.repository.MongoRepository;

import com.bundle.orbit.attempt.RunDocument;

public interface RunRepository
        extends MongoRepository<RunDocument, String> {

    Optional<RunDocument> findByUserIdAndDateAndPuzzleIdAndRevisionAndRetryNumber(
            String userId, String date, int puzzleId, int revision, int retryNumber);
}
