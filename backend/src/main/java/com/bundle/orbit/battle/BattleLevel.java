package com.bundle.orbit.battle;

import com.bundle.orbit.level.LevelPayload;
import com.bundle.orbit.level.service.LevelContractValidator;
import java.io.IOException;
import org.springframework.core.io.ClassPathResource;
import org.springframework.stereotype.Component;
import tools.jackson.databind.ObjectMapper;

@Component
public class BattleLevel {
    private final LevelPayload level;

    public BattleLevel(ObjectMapper json) throws IOException {
        try (var input = new ClassPathResource("battle/demo-level.json").getInputStream()) {
            level = json.readValue(input, LevelPayload.class);
        }
        LevelContractValidator.validate(level);
        if (level.cols() != 6 || level.rows() != 6 || level.words().size() < 5
                || level.words().size() > 7 || level.cells().size() < 18
                || level.cells().size() > 25) {
            throw new IllegalStateException("Battle deneme tahtası sınırların dışında.");
        }
    }

    public LevelPayload get() {
        return level;
    }
}
