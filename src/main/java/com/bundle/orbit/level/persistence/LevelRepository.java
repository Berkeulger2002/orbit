package com.bundle.orbit.level.persistence;

import java.util.Optional;

import org.springframework.data.mongodb.repository.MongoRepository;

import com.bundle.orbit.level.LevelDocument;

public interface LevelRepository extends MongoRepository<LevelDocument, String> {

    Optional<LevelDocument> findByDateAndLangCodeAndStatus(
            String date,
            String langCode,
            LevelDocument.Status status
    );
}