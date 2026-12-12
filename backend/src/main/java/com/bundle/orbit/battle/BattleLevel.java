package com.bundle.orbit.battle;

import com.bundle.orbit.level.LevelPayload;
import com.bundle.orbit.level.service.LevelContractValidator;
import java.io.IOException;
import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.core.io.support.PathMatchingResourcePatternResolver;
import org.springframework.stereotype.Component;
import tools.jackson.databind.ObjectMapper;

@Component
@ConditionalOnProperty(name = "orbit.battle.enabled", havingValue = "true")
public class BattleLevel {
    private final List<PoolEntry> levels;

    public BattleLevel(ObjectMapper json) throws IOException {
        var resources = new PathMatchingResourcePatternResolver()
                .getResources("classpath*:battle/pool/*.json");
        var hashes = new HashSet<String>();
        levels = Arrays.stream(resources).map(resource -> {
            try (var input = resource.getInputStream()) {
                PoolEntry entry = json.readValue(input, PoolEntry.class);
                LevelPayload level = entry.level();
                LevelContractValidator.validate(level);
                level.words().forEach(word -> BattleClues.forWord(level, word));
                if (level.cols() > 6 || level.rows() > 6
                        || level.words().size() < 5 || level.words().size() > 7
                        || level.cells().size() < 18 || level.cells().size() > 25
                        || !entry.puzzleHash().matches("[0-9a-f]{64}")
                        || !entry.shapeHash().matches("[0-9a-f]{64}")) {
                    throw new IllegalStateException("Battle bölüm sınırları geçersiz: " + resource);
                }
                return entry;
            } catch (IOException exception) {
                throw new IllegalStateException("Battle bölüm dosyası okunamadı: " + resource,
                        exception);
            }
        }).toList();
        for (PoolEntry entry : levels) {
            if (!hashes.add(entry.puzzleHash())) {
                throw new IllegalStateException("Battle havuzunda tekrar eden bulmaca var.");
            }
        }
        if (levels.isEmpty()) throw new IllegalStateException("Battle bölüm havuzu boş.");
    }

    public List<PoolEntry> all() {
        return levels;
    }

    public record PoolEntry(String puzzleHash, String shapeHash, LevelPayload level) {
    }
}
