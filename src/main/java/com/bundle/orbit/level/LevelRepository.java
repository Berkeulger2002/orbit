package com.bundle.orbit.level;

import java.util.Optional;

import org.springframework.data.mongodb.repository.MongoRepository;

public interface LevelRepository extends MongoRepository<LevelDocument, String> {

    Optional<LevelDocument> findByDateAndLangCodeAndStatus(
            String date,
            String langCode,
            LevelDocument.Status status
    );
}