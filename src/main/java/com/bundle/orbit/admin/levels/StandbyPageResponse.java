package com.bundle.orbit.admin.levels;

import com.bundle.orbit.level.LevelDocument;
import java.util.List;

public record StandbyPageResponse(
        List<LevelDocument> items,
        int page,
        int size,
        long total,
        int totalPages
) {}
