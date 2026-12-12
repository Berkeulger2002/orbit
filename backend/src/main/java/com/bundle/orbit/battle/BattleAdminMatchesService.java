package com.bundle.orbit.battle;

import java.time.Instant;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.bson.Document;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.data.domain.Sort;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.query.Criteria;
import org.springframework.data.mongodb.core.query.Query;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;

@Service
@ConditionalOnProperty(name = "orbit.battle.enabled", havingValue = "true")
public class BattleAdminMatchesService {
    private static final int PAGE_SIZE = 20;
    private final MongoTemplate mongo;

    public BattleAdminMatchesService(MongoTemplate mongo) {
        this.mongo = mongo;
    }

    public MatchPage list(String status, int page) {
        if (!"FINISHED".equals(status) && !"ACTIVE".equals(status)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Geçersiz maç durumu.");
        }
        if (page < 0 || page > 10_000) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Geçersiz sayfa.");
        }

        Query filter = Query.query(Criteria.where("status").is(status));
        long total = mongo.count(filter, BattleMatch.class);
        Query query = Query.query(Criteria.where("status").is(status))
                .with(Sort.by(Sort.Order.desc("createdAt"), Sort.Order.desc("_id")))
                .skip((long) page * PAGE_SIZE).limit(PAGE_SIZE);
        query.fields().include("players").include("status").include("puzzleHash")
                .include("scores").include("turnsPlayed").include("winnerSeat")
                .include("createdAt");
        List<Document> matches = mongo.find(query, Document.class, "battle-matches");
        List<String> userIds = matches.stream().flatMap(match ->
                        match.getList("players", String.class).stream())
                .distinct().toList();
        Map<String, String> names = new HashMap<>();
        if (!userIds.isEmpty()) {
            mongo.find(Query.query(Criteria.where("_id").in(userIds)), BattleProfile.class)
                    .forEach(profile -> names.put(profile.userId(), profile.username()));
        }

        List<MatchSummary> items = matches.stream().map(match -> new MatchSummary(
                match.getString("_id"), match.getDate("createdAt").toInstant(),
                match.getString("status"), match.getString("puzzleHash"),
                match.getList("players", String.class).stream().map(id -> new Player(id,
                        names.getOrDefault(id, "Oyuncu " + id.substring(0, Math.min(8, id.length())))))
                        .toList(),
                match.getList("scores", Integer.class), match.getInteger("turnsPlayed"),
                match.getInteger("winnerSeat"))).toList();
        return new MatchPage(items, page, PAGE_SIZE, total);
    }

    public record Player(String userId, String name) { }

    public record MatchSummary(String id, Instant createdAt, String status,
            String puzzleHash, List<Player> players, List<Integer> scores,
            int turnsPlayed, Integer winnerSeat) { }

    public record MatchPage(List<MatchSummary> items, int page, int pageSize, long total) { }
}
