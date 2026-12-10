package com.bundle.orbit.run.persistence;

import java.util.Optional;

import org.springframework.data.mongodb.repository.MongoRepository;

public interface RunRepository
        extends MongoRepository<RunDocument, String> {

    Optional<RunDocument> findByUserIdAndDateAndRevision(
            String userId, String date, int revision);
}
