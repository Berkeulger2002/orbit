package com.bundle.orbit.words;

import java.time.Instant;
import org.springframework.data.mongodb.core.mapping.Document;
import org.springframework.data.mongodb.core.mapping.FieldType;
import org.springframework.data.mongodb.core.mapping.MongoId;

@Document(collection = "words")
public record WordDocument(
        @MongoId(FieldType.OBJECT_ID) String id,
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
