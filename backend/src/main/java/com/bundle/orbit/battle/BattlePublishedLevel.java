package com.bundle.orbit.battle;

import com.bundle.orbit.level.LevelPayload;
import java.time.Instant;
import java.util.List;
import org.springframework.data.annotation.Id;
import org.springframework.data.mongodb.core.mapping.Document;

@Document("battle-levels")
public record BattlePublishedLevel(@Id String puzzleHash, String shapeHash,
                                   String fingerprint, LevelPayload level,
                                   List<String> clues, Instant publishedAt) { }
