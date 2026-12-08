package com.bundle.orbit.words;

import java.time.Instant;
import org.springframework.data.annotation.Id;
import org.springframework.data.mongodb.core.mapping.Document;

@Document(collection = "words")
public record WordDocument(
        @Id String id,
        String word,
        String langCode,
        int length,
        Integer rank,
        Integer tier,
        String pos,
        String status,
        String blockReason,
        String source,
        Instant updatedAt
) {}
