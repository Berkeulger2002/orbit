package com.bundle.orbit.level.persistence;

import org.springframework.data.mongodb.repository.MongoRepository;

import java.util.Optional;

import com.bundle.orbit.level.LevelHistoryDocument;

public interface LevelHistoryRepository
        extends MongoRepository<LevelHistoryDocument, String> {

    Optional<LevelHistoryDocument> findByDateAndLangCodeAndRevision(
            String date,
            String langCode,
            int revision
    );
}