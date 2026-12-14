package com.bundle.orbit.battle;

import com.bundle.orbit.level.LevelPayload;
import com.bundle.orbit.level.service.LevelContractValidator;
import com.bundle.orbit.words.WordDocument;
import com.mongodb.client.model.IndexOptions;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import org.bson.Document;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.data.domain.Sort;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.query.Criteria;
import org.springframework.data.mongodb.core.query.Query;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;

@Service
@ConditionalOnProperty(name = "orbit.battle.enabled", havingValue = "true")
public class BattleAdminService {
    private final MongoTemplate mongo;
    private final BattleLevel pool;

    public BattleAdminService(MongoTemplate mongo, BattleLevel pool) {
        this.mongo = mongo;
        this.pool = pool;
    }

    @EventListener(ApplicationReadyEvent.class)
    public void ensureIndexes() {
        mongo.getCollection("battle-levels").createIndex(new Document("fingerprint", 1),
                new IndexOptions().name("battle_level_fingerprint_unique").unique(true));
        mongo.getCollection("battle-levels").createIndex(new Document("shapeHash", 1),
                new IndexOptions().name("battle_level_shape_unique").unique(true));
    }

    public List<BattlePublishedLevel> list() {
        return mongo.find(new Query().with(Sort.by(Sort.Direction.DESC, "publishedAt"))
                .limit(100), BattlePublishedLevel.class);
    }

    public Validation validate(LevelPayload level, List<String> clues) {
        if (level == null) throw badRequest("Battle bölümü gerekli.");
        try {
            LevelContractValidator.validate(level);
        } catch (LevelContractValidator.InvalidLevelException exception) {
            throw badRequest(exception.getMessage());
        }
        if (level.cols() != 6 || level.rows() != 6
                || level.cells().size() < 18 || level.cells().size() > 25
                || level.words().size() < 5 || level.words().size() > 7
                || level.words().stream().anyMatch(word -> word.cells().size() > 6)
                || level.par() < 6 || level.par() > 14) {
            throw badRequest("Battle bölümü 6×6, 18–25 hücre ve 5–7 kelime içermeli.");
        }
        if (clues == null || clues.size() != level.words().size()
                || clues.stream().anyMatch(clue -> clue == null || clue.trim().length() < 8
                        || clue.trim().length() > 180)) {
            throw badRequest("Her kelime için 8–180 karakterlik bir ipucu gir.");
        }
        List<String> words = new ArrayList<>();
        for (LevelPayload.Word word : level.words()) {
            words.add(word.cells().stream().map(level.solution()::get)
                    .collect(java.util.stream.Collectors.joining()));
        }
        if (new HashSet<>(words).size() != words.size()) {
            throw badRequest("Aynı kelime bir bölümde iki kez kullanılamaz.");
        }
        long approved = mongo.count(Query.query(Criteria.where("langCode").is("tr")
                .and("status").is("ok").and("word").in(words)), WordDocument.class);
        if (approved != words.size()) {
            throw badRequest("Bütün kelimeler onaylı kelime listesinde olmalı.");
        }
        String fingerprint = BattleIdentity.puzzle(level);
        boolean packagedDuplicate = pool.packaged().stream()
                .anyMatch(item -> BattleIdentity.puzzle(item.level()).equals(fingerprint));
        boolean savedDuplicate = mongo.exists(Query.query(Criteria.where("fingerprint")
                .is(fingerprint)), BattlePublishedLevel.class);
        if (packagedDuplicate || savedDuplicate) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "Bu Battle bulmacası havuzda zaten var.");
        }
        String shape = BattleIdentity.shape(level);
        boolean packagedShape = pool.packaged().stream()
                .anyMatch(item -> BattleIdentity.shape(item.level()).equals(shape));
        boolean savedShape = mongo.exists(Query.query(Criteria.where("shapeHash")
                .is(shape)), BattlePublishedLevel.class);
        if (packagedShape || savedShape) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "Bu Battle hücre şekli havuzda zaten var; yeni aday üret.");
        }
        return new Validation(fingerprint, shape, words);
    }

    public BattlePublishedLevel publish(LevelPayload level, List<String> clues) {
        Validation result = validate(level, clues);
        BattlePublishedLevel saved = new BattlePublishedLevel(result.puzzleHash(),
                result.shapeHash(), result.puzzleHash(), level,
                clues.stream().map(String::trim).toList(), Instant.now());
        try {
            return mongo.insert(saved);
        } catch (org.springframework.dao.DuplicateKeyException
                | com.mongodb.DuplicateKeyException exception) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "Bu Battle bulmacası başka bir işlemde yayımlandı.");
        }
    }

    private ResponseStatusException badRequest(String message) {
        return new ResponseStatusException(HttpStatus.BAD_REQUEST, message);
    }

    public record Validation(String puzzleHash, String shapeHash, List<String> words) { }
}
