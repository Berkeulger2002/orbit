package com.bundle.orbit.admin.words;

import com.bundle.orbit.words.WordDocument;
import java.util.List;

public record WordPageResponse(
        List<WordDocument> items,
        int page,
        int size,
        long total,
        int totalPages
) {}
