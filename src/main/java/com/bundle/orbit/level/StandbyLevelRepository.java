package com.bundle.orbit.level;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.mongodb.repository.MongoRepository;

public interface StandbyLevelRepository
        extends MongoRepository<StandbyLevelDocument, String> {

    Page<StandbyLevelDocument> findByLangCodeOrderByCreatedAtAsc(
            String langCode,
            Pageable pageable
    );

    long countByLangCode(String langCode);
}