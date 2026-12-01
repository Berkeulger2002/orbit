package com.bundle.orbit.admin.reports;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import com.bundle.orbit.level.LevelDocument;
import com.bundle.orbit.level.LevelPayload;
import org.bson.Document;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.data.domain.Sort;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.query.Criteria;
import org.springframework.data.mongodb.core.query.Query;
import org.springframework.http.CacheControl;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

@RestController
@RequestMapping("/api/admin/overview")
public class AdminOverviewController {
    private final MongoTemplate mongo;
    private final String adminToken;

    public AdminOverviewController(MongoTemplate mongo,
            @Value("${ORBIT_ADMIN_TOKEN:}") String adminToken) {
        this.mongo = mongo;
        this.adminToken = adminToken;
    }

    @GetMapping("/days")
    public ResponseEntity<List<Map<String, Object>>> days(
            @RequestParam(defaultValue = "tr") String lang) {
        Query query = Query.query(Criteria.where("langCode").is(lang))
                .with(Sort.by(Sort.Direction.DESC, "date"));
        List<Map<String, Object>> days = new ArrayList<>();
        for (LevelDocument level : mongo.find(query, LevelDocument.class)) {
            LevelPayload board = level.payload();
            Map<String, Object> row = new LinkedHashMap<>();
            row.put("date", level.date());
            row.put("langCode", level.langCode());
            row.put("puzzleId", level.puzzleId());
            row.put("revision", level.revision());
            row.put("status", level.status());
            row.put("templateId", board.templateId());
            row.put("cols", board.cols());
            row.put("rows", board.rows());
            row.put("cells", board.cells());
            row.put("words", board.words());
            row.put("solution", board.solution());
            row.put("start", board.start());
            row.put("par", board.par());
            row.put("budget", board.budget());
            days.add(row);
        }
        return noStore(days);
    }

    @GetMapping("/attempts")
    public ResponseEntity<List<Map<String, Object>>> attempts(@RequestParam String date) {
        validDate(date);
        Query query = Query.query(Criteria.where("date").is(date)
                .and("retryNumber").is(0));
        List<Map<String, Object>> attempts = new ArrayList<>();
        for (Document record : mongo.find(query, Document.class, "player-runs")) {
            Document result = record.get("result", Document.class);
            if (result == null) continue;
            String status = String.valueOf(result.get("status"));
            boolean verified = Boolean.TRUE.equals(result.get("verified"));
            String reason = switch (status) {
                case "PLAYING" -> "Başladı; bitiş nedeni kayıtta yok";
                case "LOST" -> verified ? "Hamle hakkı bitti" : "Sonuç doğrulanamadı";
                case "SOLVED", "SOLVED_EXTRA" -> verified
                        ? "Doğrulanmış çözüm" : "Sonuç doğrulanamadı";
                default -> "Durum belirlenemedi";
            };
            Map<String, Object> row = new LinkedHashMap<>();
            row.put("userId", record.getString("userId"));
            row.put("status", status);
            row.put("verified", verified);
            row.put("reason", reason);
            row.put("puzzleId", record.get("puzzleId"));
            row.put("movesLeft", result.get("movesLeft"));
            row.put("durationSec", result.get("durationSec"));
            attempts.add(row);
        }
        attempts.sort(Comparator
                .comparingInt((Map<String, Object> row) -> {
                    String status = String.valueOf(row.get("status"));
                    return Boolean.TRUE.equals(row.get("verified"))
                            && (status.equals("SOLVED") || status.equals("SOLVED_EXTRA")) ? 0 : 1;
                })
                .thenComparing(Comparator.comparingLong(
                        (Map<String, Object> row) -> number(row.get("movesLeft"))).reversed())
                .thenComparingLong(row -> number(row.get("durationSec"))));
        int rank = 0;
        for (Map<String, Object> row : attempts) {
            String status = String.valueOf(row.get("status"));
            row.put("rank", Boolean.TRUE.equals(row.get("verified"))
                    && (status.equals("SOLVED") || status.equals("SOLVED_EXTRA")) ? ++rank : null);
        }
        return noStore(attempts);
    }

    private static void validDate(String date) {
        try { LocalDate.parse(date); }
        catch (RuntimeException e) { throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Geçersiz tarih."); }
    }

    private static long number(Object value) {
        return value instanceof Number n ? n.longValue() : 0L;
    }

    private static <T> ResponseEntity<T> noStore(T value) {
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(value);
    }

    public record PlayerRetries(
            String userId,
            long retries,
            long solved
    ) {}

    public record Report(
            String date,
            long players,
            long retries,
            long completedRuns,
            long successfulRuns,
            int successPercent,
            List<PlayerRetries> items
    ) {}

    @GetMapping("/retries")
    public ResponseEntity<Report> report(
            @RequestParam String date,
            @RequestHeader(
                    value = "X-Orbit-Admin-Token",
                    required = false
            ) String provided
    ) {
        if (
                adminToken.isBlank() ||
                        provided == null ||
                        !MessageDigest.isEqual(
                                adminToken.getBytes(StandardCharsets.UTF_8),
                                provided.getBytes(StandardCharsets.UTF_8)
                        )
        ) {
            throw new ResponseStatusException(
                    HttpStatus.UNAUTHORIZED,
                    "Admin yetkisi gerekli."
            );
        }

        try {
            LocalDate.parse(date);
        } catch (RuntimeException error) {
            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST,
                    "Geçersiz tarih."
            );
        }

        List<Document> initial = mongo.find(
                Query.query(
                        Criteria.where("date").is(date)
                                .and("retryNumber").is(0)
                ),
                Document.class,
                "player-runs"
        );

        List<Document> replays = mongo.find(
                Query.query(
                        Criteria.where("date").is(date)
                                .and("retryNumber").gte(1)
                ),
                Document.class,
                "player-runs"
        );

        long completed = 0;
        long solved = 0;

        for (Document attempt : initial) {
            Document result = attempt.get("result", Document.class);
            if (
                    result == null || !Boolean.TRUE.equals(result.getBoolean("verified"))
            ) {
                continue;
            }

            String status = result.getString("status");

            if (
                    "LOST".equals(status) ||
                            "SOLVED".equals(status) ||
                            "SOLVED_EXTRA".equals(status)
            ) {
                completed++;
            }

            if (
                    "SOLVED".equals(status) ||
                            "SOLVED_EXTRA".equals(status)
            ) {
                solved++;
            }
        }

        Map<String, long[]> byPlayer = new LinkedHashMap<>();

        for (Document replay : replays) {
            String userId = replay.getString("userId");

            if (userId == null) continue;

            long[] counts = byPlayer.computeIfAbsent(
                    userId,
                    ignored -> new long[2]
            );

            counts[0]++;

            Document result = replay.get("result", Document.class);
            String status = result == null ? null : result.getString("status");

            if (
                    "SOLVED".equals(status) ||
                            "LOST".equals(status)
            ) {
                completed++;
            }

            if ("SOLVED".equals(status)) {
                solved++;
                counts[1]++;
            }
        }

        List<PlayerRetries> items = new ArrayList<>();

        byPlayer.forEach(
                (user, counts) ->
                        items.add(
                                new PlayerRetries(
                                        user,
                                        counts[0],
                                        counts[1]
                                )
                        )
        );

        Report report = new Report(
                date,
                initial.size(),
                replays.size(),
                completed,
                solved,
                completed == 0
                        ? 0
                        : (int) Math.round(
                        solved * 100.0 / completed
                ),
                items
        );

        return ResponseEntity.ok()
                .cacheControl(CacheControl.noStore())
                .body(report);
    }
}