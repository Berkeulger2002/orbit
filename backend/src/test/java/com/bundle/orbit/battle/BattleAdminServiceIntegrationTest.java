package com.bundle.orbit.battle;

import com.bundle.orbit.level.LevelPayload;
import com.bundle.orbit.words.WordDocument;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.core.io.ClassPathResource;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.query.Query;
import org.springframework.data.mongodb.core.query.Criteria;
import org.springframework.data.mongodb.core.query.Update;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.web.server.ResponseStatusException;
import tools.jackson.databind.ObjectMapper;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.NONE,
        properties = "orbit.battle.enabled=true")
class BattleAdminServiceIntegrationTest {
    private static final String DATABASE = "orbit_battle_admin_"
            + UUID.randomUUID().toString().replace("-", "");

    @DynamicPropertySource
    static void mongo(DynamicPropertyRegistry registry) {
        registry.add("spring.mongodb.uri", () ->
                "mongodb://127.0.0.1:27019/" + DATABASE
                        + "?replicaSet=rsOrbit&directConnection=true");
    }

    @Autowired MongoTemplate mongo;
    @Autowired ObjectMapper json;
    @Autowired BattleAdminService admin;
    @Autowired BattleLevel pool;
    @Autowired BattleService battle;
    @Autowired BattleAdminMatchesService matches;

    @AfterEach
    void clean() {
        mongo.remove(new Query(), BattlePublishedLevel.class);
        mongo.remove(new Query(), BattlePlayerHistory.class);
        mongo.remove(new Query(), BattleMatch.class);
        mongo.remove(new Query(), BattleProfile.class);
        mongo.remove(new Query(), WordDocument.class);
    }

    @Test
    void listsFinishedAndActiveMatchesWithNamesAndScores() {
        String alice = UUID.randomUUID().toString();
        String bob = UUID.randomUUID().toString();
        mongo.insert(new BattleProfile(alice, "Ada", Instant.now()));
        mongo.insert(new BattleProfile(bob, "Bora", Instant.now()));
        battle.join(alice);
        BattleView first = battle.join(bob);
        mongo.updateFirst(Query.query(Criteria.where("_id").is(first.matchId())),
                new Update().set("status", "FINISHED").set("open", false)
                        .set("scores", List.of(12, 6)).set("turnsPlayed", 4)
                        .set("winnerSeat", 0), BattleMatch.class);

        String carol = UUID.randomUUID().toString();
        String david = UUID.randomUUID().toString();
        battle.join(carol);
        battle.join(david);

        var finished = matches.list("FINISHED", 0);
        assertEquals(1, finished.total());
        assertEquals(1, finished.items().size());
        var row = finished.items().getFirst();
        assertEquals(first.matchId(), row.id());
        assertEquals(List.of("Ada", "Bora"), row.players().stream()
                .map(BattleAdminMatchesService.Player::name).toList());
        assertEquals(List.of(12, 6), row.scores());
        assertEquals(0, row.winnerSeat());
        assertEquals(4, row.turnsPlayed());
        assertEquals(0, matches.list("FINISHED", 1).items().size());
        assertEquals(1, matches.list("ACTIVE", 0).total());
        assertEquals(400, assertThrows(ResponseStatusException.class,
                () -> matches.list("WAITING", 0)).getStatusCode().value());
    }

    @Test
    void publishedSixBySixLevelEntersMatchPoolWithItsOwlClue() throws Exception {
        Candidate fixture = fixture();
        approve(fixture.level());
        BattlePublishedLevel published = admin.publish(fixture.level(), fixture.clues());
        assertEquals(1, admin.list().size());
        assertEquals(pool.packaged().size() + 1, pool.all().size());
        assertEquals(409, assertThrows(ResponseStatusException.class,
                () -> admin.publish(fixture.level(), fixture.clues()))
                .getStatusCode().value());

        String alice = UUID.randomUUID().toString();
        String bob = UUID.randomUUID().toString();
        for (BattleLevel.PoolEntry item : pool.packaged()) {
            for (String user : List.of(alice, bob)) {
                mongo.insert(new BattlePlayerHistory(UUID.randomUUID().toString(), user,
                        item.puzzleHash(), item.shapeHash(), "past-" + item.puzzleHash(),
                        Instant.now().minusSeconds(60)));
            }
        }
        battle.join(alice);
        BattleView matched = battle.join(bob);
        assertEquals("ACTIVE", matched.status());
        BattleMatch stored = mongo.findById(matched.matchId(), BattleMatch.class);
        assertEquals(published.puzzleHash(), stored.puzzleHash());
        assertEquals(fixture.clues(), stored.clues());
        BattleView hinted = battle.owl(bob, matched.matchId(), 0, matched.version());
        assertEquals(fixture.clues().getFirst(), hinted.owlHint().clue());
        assertEquals(null, battle.current(alice).owlHint());
    }

    @Test
    void rejectsUnapprovedWordsAndMissingClues() throws Exception {
        Candidate fixture = fixture();
        assertEquals(400, assertThrows(ResponseStatusException.class,
                () -> admin.validate(fixture.level(), fixture.clues()))
                .getStatusCode().value());
        approve(fixture.level());
        assertEquals(400, assertThrows(ResponseStatusException.class,
                () -> admin.validate(fixture.level(), List.of("one")))
                .getStatusCode().value());
        assertFalse(admin.validate(fixture.level(), fixture.clues()).puzzleHash().isBlank());
    }

    private void approve(LevelPayload level) {
        level.words().stream().map(word -> word.cells().stream()
                .map(level.solution()::get).collect(java.util.stream.Collectors.joining()))
                .distinct().forEach(word -> mongo.insert(new WordDocument(null, word, "tr",
                        word.length(), null, 1, null, "ok", null, "test", Instant.now())));
    }

    private Candidate fixture() throws Exception {
        try (var input = new ClassPathResource("battle/admin-candidate.json").getInputStream()) {
            return json.readValue(input, Candidate.class);
        }
    }

    private record Candidate(LevelPayload level, List<String> clues) { }
}
