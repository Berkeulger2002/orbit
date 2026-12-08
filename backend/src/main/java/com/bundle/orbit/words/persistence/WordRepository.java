package com.bundle.orbit.words.persistence;

import com.bundle.orbit.words.WordDocument;
import java.util.Optional;
import org.springframework.data.mongodb.repository.MongoRepository;

public interface WordRepository extends MongoRepository<WordDocument, String> {
    Optional<WordDocument> findByLangCodeAndWord(String langCode, String word);
}
