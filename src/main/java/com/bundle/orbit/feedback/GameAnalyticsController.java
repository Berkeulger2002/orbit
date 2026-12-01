package com.bundle.orbit.feedback;

import com.bundle.orbit.attempt.AttemptDocument;
import com.bundle.orbit.attempt.persistence.AttemptRepository;
import com.bundle.orbit.attempt.persistence.PlayerRunProjection;
import com.bundle.orbit.auth.GuestAuthorizationService;
import com.bundle.orbit.level.LevelDocument;
import com.bundle.orbit.level.LevelPayload;
import com.bundle.orbit.level.persistence.LevelRepository;
import java.time.Instant;
import java.time.LocalDate;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import org.bson.Document;
import org.springframework.data.domain.Sort;
import org.springframework.data.mongodb.core.FindAndModifyOptions;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.query.Criteria;
import org.springframework.data.mongodb.core.query.Query;
import org.springframework.data.mongodb.core.query.Update;
import org.springframework.http.CacheControl;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.CrossOrigin;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

import com.bundle.orbit.admin.infrastructure.AdminAccessFilter;

@CrossOrigin(origins = "http://localhost:5173")
@RestController
public class GameAnalyticsController {
    private static final String PLAYER_RUNS = "player-runs";

    private final MongoTemplate mongo;
    private final AttemptRepository attempts;
    private final LevelRepository levels;
    private final GuestAuthorizationService authorization;
    private final PlayerRunProjection projection;

    public GameAnalyticsController(
            MongoTemplate mongo,
            AttemptRepository attempts,
            LevelRepository levels,
            GuestAuthorizationService authorization,
            PlayerRunProjection projection
    ) {
        this.mongo = mongo;
        this.attempts = attempts;
        this.levels = levels;
        this.authorization = authorization;
        this.projection = projection;
    }

    public record WordEvent(
            String eventId,
            String userId,
            String date,
            int puzzleId,
            int revision,
            int retryNumber,
            int moveIndex,
            List<Integer> wordIds,
            String occurredAt,
            String type
    ) {}

    public record MoveEvent(
            String eventId,
            String userId,
            String date,
            int puzzleId,
            int retryNumber,
            int moveIndex,
            int fromCell,
            int toCell,
            long elapsedMs,
            String occurredAt,
            String type
    ) {}

    public record MoveRow(String userId, int puzzleId, int retryNumber,
                          int moveIndex, long elapsedMs, String occurredAt) {}

    public record ScoreRequest(
            String userId,
            String date,
            int puzzleId,
            int retryNumber,
            Integer excitement,
            Integer difficulty
    ) {}

    public record ScoreState(Integer excitement, Integer difficulty) {}

    public record ScoreRow(
            String userId,
            int puzzleId,
            int retryNumber,
            int excitement,
            int difficulty,
            String updatedAt
    ) {}

    public record ScorePage(List<ScoreRow> items, long total, int page, int size) {}
    public record MovePage(List<MoveRow> items, long total, int page, int size) {}

    public record DailyReport(
            String date,
            long starts,
            long finished,
            long responses,
            Double averageExcitement,
            Double averageDifficulty,
            Map<Integer, Long> excitementCounts,
            Map<Integer, Long> completedWords,
            List<ScoreRow> scores,
            long incompleteStarts,
            long measuredMoves,
            Double averageMoveMs,
            long slowMoves,
            List<MoveRow> moves
    ) {}

    @PostMapping("/api/game-analytics/events")
    public ResponseEntity<Void> wordCompleted(
            @RequestHeader(value = HttpHeaders.AUTHORIZATION, required = false)
            String bearer,
            @RequestBody WordEvent request
    ) {
        if (request == null || !"WORD_COMPLETED".equals(request.type())
                || request.moveIndex() < 1 || request.moveIndex() > 100
                || request.revision() < 1 || request.wordIds() == null
                || request.wordIds().isEmpty() || request.wordIds().size() > 8
                || request.wordIds().stream().anyMatch(id -> id == null || id < 0)
                || new HashSet<>(request.wordIds()).size() != request.wordIds().size()) {
            throw bad("Geçersiz kelime olayı.");
        }

        String expectedId = request.userId() + ":" + request.date() + ":"
                + request.puzzleId() + ":" + request.revision() + ":"
                + request.retryNumber() + ":" + request.moveIndex() + ":word";

        if (!expectedId.equals(request.eventId())) {
            throw bad("Olay kimliği eşleşmiyor.");
        }

        Instant occurredAt;
        try {
            occurredAt = Instant.parse(request.occurredAt());
        } catch (RuntimeException invalid) {
            throw bad("Olay zamanı geçersiz.");
        }

        List<List<Integer>> swaps = finishedSwaps(
                bearer,
                request.userId(),
                request.date(),
                request.puzzleId(),
                request.retryNumber()
        );

        LevelPayload level = levels.findByDateAndLangCodeAndStatus(
                        request.date(),
                        "tr",
                        LevelDocument.Status.APPROVED
                )
                .orElseThrow(() -> new ResponseStatusException(
                        HttpStatus.CONFLICT,
                        "Onaylı bölüm bulunamadı."
                ))
                .payload();

        if (level.puzzleId() != request.puzzleId()
                || level.revision() != request.revision()) {
            throw new ResponseStatusException(
                    HttpStatus.CONFLICT,
                    "Bölüm sürümü değişti."
            );
        }

        List<Integer> actual = completedAtMove(
                level,
                swaps,
                request.moveIndex()
        );

        if (actual.isEmpty()
                || !new HashSet<>(actual).equals(
                new HashSet<>(request.wordIds())
        )) {
            throw bad(
                    "Kelime tamamlanması kayıtlı hamlelerle eşleşmiyor."
            );
        }

        Document event = new Document("_id", expectedId)
                .append("userId", request.userId())
                .append("date", request.date())
                .append("puzzleId", request.puzzleId())
                .append("revision", request.revision())
                .append("retryNumber", request.retryNumber())
                .append("moveIndex", request.moveIndex())
                .append("wordIds", actual)
                .append("type", request.type())
                .append("occurredAt", occurredAt)
                .append("receivedAt", Instant.now());
        projection.completedWords(event);

        return ResponseEntity.noContent().build();
    }

    @PostMapping("/api/game-analytics/moves")
    public ResponseEntity<Void> move(@RequestHeader(value = HttpHeaders.AUTHORIZATION, required = false)
                                     String bearer, @RequestBody MoveEvent request) {
        if (request == null || !"MOVE".equals(request.type())
                || request.moveIndex() < 1 || request.moveIndex() > 100
                || request.elapsedMs() < 0 || request.elapsedMs() > 600_000) {
            throw bad("Geçersiz hamle olayı.");
        }
        String expectedId = request.userId() + ":" + request.date() + ":"
                + request.puzzleId() + ":" + request.retryNumber() + ":"
                + request.moveIndex() + ":move";
        if (!expectedId.equals(request.eventId())) {
            throw bad("Olay kimliği eşleşmiyor.");
        }
        Instant occurredAt;
        try {
            occurredAt = Instant.parse(request.occurredAt());
        } catch (RuntimeException invalid) {
            throw bad("Olay zamanı geçersiz.");
        }
        List<List<Integer>> swaps = finishedSwaps(
                bearer, request.userId(), request.date(),
                request.puzzleId(), request.retryNumber()
        );
        if (swaps == null || request.moveIndex() > swaps.size()
                || !swaps.get(request.moveIndex() - 1).equals(
                        List.of(request.fromCell(), request.toCell()))) {
            throw bad("Hamle kayıtlı sonuçla eşleşmiyor.");
        }
        Document event = new Document("_id", expectedId)
                .append("userId", request.userId())
                .append("date", request.date())
                .append("puzzleId", request.puzzleId())
                .append("retryNumber", request.retryNumber())
                .append("moveIndex", request.moveIndex())
                .append("elapsedMs", request.elapsedMs())
                .append("occurredAt", occurredAt);
        projection.move(event);
        return ResponseEntity.noContent().build();
    }

    @GetMapping("/api/game-analytics/excitement")
    public ResponseEntity<ScoreState> getScore(
            @RequestHeader(value = HttpHeaders.AUTHORIZATION, required = false)
            String bearer,
            @RequestParam String userId,
            @RequestParam String date,
            @RequestParam int puzzleId,
            @RequestParam int retryNumber
    ) {
        finishedSwaps(
                bearer, userId, date, puzzleId, retryNumber
        );

        Document saved = mongo.findById(
                runKey(userId, date, retryNumber), Document.class, PLAYER_RUNS);
        Document rating = saved == null ? null : saved.get("rating", Document.class);

        return ResponseEntity.ok()
                .cacheControl(CacheControl.noStore())
                .body(rating == null
                        ? new ScoreState(null, null)
                        : new ScoreState(
                        rating.getInteger("excitement"),
                        rating.getInteger("difficulty")
                ));
    }

    @PutMapping("/api/game-analytics/excitement")
    public ResponseEntity<ScoreState> saveScore(
            @RequestHeader(value = HttpHeaders.AUTHORIZATION, required = false)
            String bearer,
            @RequestBody ScoreRequest request
    ) {
        if (request == null
                || request.excitement() == null
                || request.difficulty() == null
                || request.excitement() < 1
                || request.excitement() > 5
                || request.difficulty() < 1
                || request.difficulty() > 5) {
            throw bad("Puanlar 1 ile 5 arasında olmalı.");
        }

        finishedSwaps(
                bearer,
                request.userId(),
                request.date(),
                request.puzzleId(),
                request.retryNumber()
        );

        Instant now = Instant.now();

        Document saved = mongo.findAndModify(
                Query.query(Criteria.where("_id")
                        .is(runKey(request.userId(), request.date(), request.retryNumber()))
                        .and("puzzleId").is(request.puzzleId())
                        .and("result.verified").is(true)),
                new Update().set("rating.excitement", request.excitement())
                        .set("rating.difficulty", request.difficulty())
                        .set("rating.updatedAt", now),
                FindAndModifyOptions.options().returnNew(true),
                Document.class, PLAYER_RUNS);
        if (saved == null) throw new ResponseStatusException(
                HttpStatus.CONFLICT, "Oyuncunun doğrulanmış kaydı bulunamadı.");
        Document rating = saved.get("rating", Document.class);

        return ResponseEntity.ok()
                .cacheControl(CacheControl.noStore())
                .body(new ScoreState(
                        rating.getInteger("excitement"),
                        rating.getInteger("difficulty")
                ));
    }

    // Projedeki AdminAccessFilter /api/admin/* yolunu koruyor.
    @GetMapping("/api/admin/game-analytics")
    public ResponseEntity<DailyReport> daily(
            @RequestParam String date
    ) {
        checkDate(date);

        Query day = Query.query(Criteria.where("date").is(date));
        long starts = mongo.count(day, PLAYER_RUNS);
        Query completed = Query.query(Criteria.where("date").is(date)
                .and("result.verified").is(true)
                .and("result.status").in("SOLVED", "SOLVED_EXTRA", "LOST"));
        long finished = mongo.count(completed, PLAYER_RUNS);

        Document rated = new Document("date", date)
                .append("rating.excitement", new Document("$type", "number"))
                .append("rating.difficulty", new Document("$type", "number"));
        Document scoreTotals = mongo.getCollection(PLAYER_RUNS).aggregate(List.of(
                new Document("$match", rated),
                new Document("$group", new Document("_id", null)
                        .append("responses", new Document("$sum", 1))
                        .append("excitementSum", new Document("$sum", "$rating.excitement"))
                        .append("difficultySum", new Document("$sum", "$rating.difficulty")))
        )).first();
        long responses = number(scoreTotals, "responses");
        Map<Integer, Long> distribution = new HashMap<>();
        for (Document row : mongo.getCollection(PLAYER_RUNS).aggregate(List.of(
                new Document("$match", rated),
                new Document("$group", new Document("_id", "$rating.excitement")
                        .append("count", new Document("$sum", 1)))
        ))) {
            distribution.put(((Number) row.get("_id")).intValue(),
                    number(row, "count"));
        }

        Map<Integer, Long> wordCounts = new HashMap<>();
        for (Document row : mongo.getCollection(PLAYER_RUNS).aggregate(List.of(
                new Document("$match", new Document("date", date)),
                new Document("$unwind", "$completedWords"),
                new Document("$unwind", "$completedWords.wordIds"),
                new Document("$group", new Document("_id", "$completedWords.wordIds")
                        .append("count", new Document("$sum", 1)))
        ))) {
            wordCounts.put(((Number) row.get("_id")).intValue(),
                    number(row, "count"));
        }

        Document moveTotals = mongo.getCollection(PLAYER_RUNS).aggregate(List.of(
                new Document("$match", new Document("date", date)
                        .append("moves.0", new Document("$exists", true))),
                new Document("$unwind", "$moves"),
                new Document("$match", new Document("moves.elapsedMs", new Document("$type", "number"))),
                new Document("$group", new Document("_id", null)
                        .append("count", new Document("$sum", 1))
                        .append("totalMs", new Document("$sum", "$moves.elapsedMs"))
                        .append("slow", new Document("$sum", new Document("$cond",
                                List.of(new Document("$gte",
                                        List.of("$moves.elapsedMs", 20_000)), 1, 0)))))
        )).first();
        long moveCount = number(moveTotals, "count");
        return ResponseEntity.ok()
                .cacheControl(CacheControl.noStore())
                .body(new DailyReport(
                        date,
                        starts,
                        finished,
                        responses,
                        responses == 0
                                ? null
                                : (double) number(scoreTotals, "excitementSum") / responses,
                        responses == 0
                                ? null
                                : (double) number(scoreTotals, "difficultySum") / responses,
                        distribution,
                        wordCounts,
                        List.of(),
                        Math.max(0, starts - finished),
                        moveCount,
                        moveCount == 0 ? null
                                : (double) number(moveTotals, "totalMs") / moveCount,
                        number(moveTotals, "slow"),
                        List.of()
                ));
    }

    @GetMapping("/api/admin/game-analytics/scores")
    public ResponseEntity<ScorePage> scorePage(
            @RequestParam String date,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size
    ) {
        checkDate(date);
        checkPage(page, size);
        Criteria criteria = Criteria.where("date").is(date)
                .and("rating.excitement").exists(true)
                .and("rating.difficulty").exists(true);
        Query query = Query.query(criteria)
                .with(Sort.by(Sort.Direction.DESC, "rating.updatedAt", "_id"))
                .skip((long) page * size).limit(size);
        List<ScoreRow> rows = mongo.find(query, Document.class, PLAYER_RUNS)
                .stream().map(row -> {
                    Document rating = row.get("rating", Document.class);
                    return new ScoreRow(row.getString("userId"),
                            row.getInteger("puzzleId", 0),
                            row.getInteger("retryNumber", 0),
                            rating.getInteger("excitement", 0),
                            rating.getInteger("difficulty", 0),
                            instantText(rating.get("updatedAt")));
                }).toList();
        long total = mongo.count(Query.query(criteria), PLAYER_RUNS);
        return ResponseEntity.ok().cacheControl(CacheControl.noStore())
                .body(new ScorePage(rows, total, page, size));
    }

    @GetMapping("/api/admin/game-analytics/moves")
    public ResponseEntity<MovePage> movePage(
            @RequestParam String date,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "50") int size,
            @RequestParam(required = false) String userId
    ) {
        checkDate(date);
        checkPage(page, size);
        Document match = new Document("date", date)
                .append("moves.0", new Document("$exists", true));
        if (userId != null && !userId.isBlank()) {
            match.append("userId", userId.trim());
        }
        List<Document> base = List.of(
                new Document("$match", match),
                new Document("$unwind", "$moves"),
                new Document("$match", new Document("moves.elapsedMs",
                        new Document("$type", "number"))));
        List<Document> countStages = new ArrayList<>(base);
        countStages.add(new Document("$count", "total"));
        Document counted = mongo.getCollection(PLAYER_RUNS)
                .aggregate(countStages).first();
        long total = number(counted, "total");
        List<Document> pageStages = new ArrayList<>(base);
        pageStages.add(new Document("$sort", new Document("moves.occurredAt", -1)
                .append("_id", -1).append("moves.index", -1)));
        pageStages.add(new Document("$skip", (long) page * size));
        pageStages.add(new Document("$limit", size));
        List<MoveRow> rows = new ArrayList<>();
        for (Document row : mongo.getCollection(PLAYER_RUNS).aggregate(pageStages)) {
            Document move = row.get("moves", Document.class);
            rows.add(new MoveRow(row.getString("userId"),
                    row.getInteger("puzzleId", 0),
                    row.getInteger("retryNumber", 0),
                    move.getInteger("index", 0),
                    ((Number) move.get("elapsedMs")).longValue(),
                    instantText(move.get("occurredAt"))));
        }
        return ResponseEntity.ok().cacheControl(CacheControl.noStore())
                .body(new MovePage(rows, total, page, size));
    }

    private static long number(Document row, String field) {
        return row == null ? 0 : ((Number) row.get(field, 0)).longValue();
    }

    private void checkPage(int page, int size) {
        if (page < 0 || page > 10_000 || size < 1 || size > 100) {
            throw bad("Geçersiz sayfa veya sayfa boyutu.");
        }
    }

    private List<List<Integer>> finishedSwaps(
            String bearer,
            String userId,
            String date,
            int puzzleId,
            int retryNumber
    ) {
        authorization.requireSameUser(bearer, userId);
        checkDate(date);

        if (puzzleId <= 0
                || retryNumber < 0
                || retryNumber > 100) {
            throw bad("Bölüm veya deneme geçersiz.");
        }

        if (retryNumber == 0) {
            AttemptDocument attempt =
                    attempts.findByUserIdAndDate(userId, date)
                            .orElseThrow(
                                    () -> new ResponseStatusException(
                                            HttpStatus.CONFLICT,
                                            "Oyun henüz tamamlanmadı."
                                    )
                            );

            if (attempt.puzzleId() != puzzleId
                    || !Boolean.TRUE.equals(attempt.verified())
                    || !isTerminal(attempt.status().name())) {
                throw new ResponseStatusException(
                        HttpStatus.CONFLICT,
                        "Doğrulanmış oyun sonucu bulunamadı."
                );
            }

            return attempt.swaps();
        }

        Document retry = mongo.findById(
                userId + ":" + date + ":" + retryNumber,
                Document.class,
                PLAYER_RUNS
        );
        Document result = retry == null ? null : retry.get("result", Document.class);

        if (retry == null
                || !userId.equals(retry.getString("userId"))
                || !date.equals(retry.getString("date"))
                || retry.getInteger("puzzleId", 0) != puzzleId
                || result == null
                || !Boolean.TRUE.equals(result.getBoolean("verified"))
                || !isTerminal(result.getString("status"))) {
            throw new ResponseStatusException(
                    HttpStatus.CONFLICT,
                    "Doğrulanmış tekrar sonucu bulunamadı."
            );
        }

        List<?> rawSwaps = result.getList(
                "swaps", List.class
        );

        List<List<Integer>> swaps = new ArrayList<>();

        if (rawSwaps != null) {
            for (Object raw : rawSwaps) {
                if (!(raw instanceof List<?> pair)
                        || pair.size() != 2
                        || !(pair.get(0) instanceof Number a)
                        || !(pair.get(1) instanceof Number b)) {
                    throw bad("Tekrar hamleleri okunamadı.");
                }

                swaps.add(List.of(
                        a.intValue(), b.intValue()
                ));
            }
        }

        return swaps;
    }

    private List<Integer> completedAtMove(
            LevelPayload level,
            List<List<Integer>> swaps,
            int moveIndex
    ) {
        if (swaps == null || moveIndex > swaps.size()) {
            throw bad("Hamle numarası sonuçla uyuşmuyor.");
        }

        List<String> board = new ArrayList<>(level.start());

        for (int index = 0; index < moveIndex; index++) {
            List<String> before = new ArrayList<>(board);
            List<Integer> swap = swaps.get(index);

            if (swap == null || swap.size() != 2) {
                throw bad("Hamle geçersiz.");
            }

            int a = swap.get(0);
            int b = swap.get(1);

            if (a < 0 || b < 0
                    || a >= board.size()
                    || b >= board.size()) {
                throw bad("Hamle hücresi geçersiz.");
            }

            String temp = board.get(a);
            board.set(a, board.get(b));
            board.set(b, temp);

            if (index + 1 != moveIndex) {
                continue;
            }

            List<Integer> completed = new ArrayList<>();

            for (LevelPayload.Word word : level.words()) {
                boolean now = word.cells().stream()
                        .allMatch(id ->
                                board.get(id).equals(
                                        level.solution().get(id)
                                )
                        );

                boolean earlier = word.cells().stream()
                        .allMatch(id ->
                                before.get(id).equals(
                                        level.solution().get(id)
                                )
                        );

                if (now && !earlier) {
                    completed.add(word.id());
                }
            }

            return completed;
        }

        return List.of();
    }

    private boolean isTerminal(String status) {
        return "SOLVED".equals(status)
                || "SOLVED_EXTRA".equals(status)
                || "LOST".equals(status);
    }

    private String instantText(Object value) {
        if (value instanceof java.util.Date date) return date.toInstant().toString();
        return value == null ? "" : value.toString();
    }

    private void checkDate(String date) {
        try {
            LocalDate.parse(date);
        } catch (DateTimeParseException | NullPointerException invalid) {
            throw bad("Tarih YYYY-MM-DD biçiminde olmalı.");
        }
    }

    private String runKey(String userId, String date, int retryNumber) {
        return userId + ":" + date + ":" + retryNumber;
    }

    private ResponseStatusException bad(String message) {
        return new ResponseStatusException(
                HttpStatus.BAD_REQUEST,
                message
        );
    }
}
