package com.bundle.orbit.feedback;

import com.bundle.orbit.attempt.AttemptDocument;
import com.bundle.orbit.attempt.persistence.AttemptRepository;
import com.bundle.orbit.auth.GuestAuthorizationService;
import org.bson.Document;
import org.springframework.data.mongodb.core.FindAndModifyOptions;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.query.Criteria;
import org.springframework.data.mongodb.core.query.Query;
import org.springframework.data.mongodb.core.query.Update;
import org.springframework.http.CacheControl;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

import java.time.Instant;
import java.time.LocalDate;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

import com.bundle.orbit.admin.infrastructure.AdminAccessFilter;

@RestController
public class GameFeedbackController {

    private static final String COLLECTION = "player-runs";
    private static final Set<String> GOOD_TAGS = Set.of(
            "INTERESTING", "INFORMATIVE", "FLUENT", "EDUCATIONAL", "FUN", "EASY"
    );
    private static final Set<String> BAD_TAGS = Set.of(
            "CONFUSING", "BORING", "HARD"
    );

    private final MongoTemplate mongoTemplate;
    private final AttemptRepository attempts;
    private final GuestAuthorizationService authorization;

    public GameFeedbackController(
            MongoTemplate mongoTemplate,
            AttemptRepository attempts,
            GuestAuthorizationService authorization
    ) {
        this.mongoTemplate = mongoTemplate;
        this.attempts = attempts;
        this.authorization = authorization;
    }

    @GetMapping("/api/game-feedback")
    public ResponseEntity<FeedbackState> get(
            @RequestHeader(value = HttpHeaders.AUTHORIZATION, required = false)
            String bearer,
            @RequestParam String userId,
            @RequestParam String date,
            @RequestParam int puzzleId
    ) {
        requireFinished(bearer, userId, date, puzzleId);
        Document saved = find(userId, date);
        ensureSamePuzzle(saved, puzzleId);
        return ResponseEntity.ok().cacheControl(CacheControl.noStore())
                .body(state(saved));
    }

    @PostMapping("/api/game-feedback/rating")
    public ResponseEntity<FeedbackState> rate(
            @RequestHeader(value = HttpHeaders.AUTHORIZATION, required = false)
            String bearer,
            @RequestBody RatingRequest request
    ) {
        if (request == null) {
            throw badRequest("Değerlendirme gerekli.");
        }
        requireFinished(bearer, request.userId(), request.date(), request.puzzleId());

        if (!"GOOD".equals(request.rating()) && !"BAD".equals(request.rating())) {
            throw badRequest("rating GOOD veya BAD olmalıdır.");
        }

        Document previous = find(request.userId(), request.date());
        ensureSamePuzzle(previous, request.puzzleId());

        Instant now = Instant.now();
        Update update = new Update()
                .set("feedback.rating", request.rating())
                .set("feedback.updatedAt", now);

        Document previousFeedback = previous == null ? null : previous.get("feedback", Document.class);
        if (previousFeedback == null || !request.rating().equals(previousFeedback.getString("rating"))) {
            update.set("feedback.tags", List.of());
        }

        Document saved = mongoTemplate.findAndModify(
                new Query(Criteria.where("_id").is(key(request.userId(), request.date()))
                        .and("puzzleId").is(request.puzzleId())
                        .and("result.verified").is(true)),
                update,
                FindAndModifyOptions.options().returnNew(true),
                Document.class,
                COLLECTION
        );

        if (saved == null) throw new ResponseStatusException(HttpStatus.CONFLICT,
                "Oyuncunun doğrulanmış kaydı bulunamadı.");
        return ResponseEntity.ok().cacheControl(CacheControl.noStore())
                .body(state(saved));
    }

    @PostMapping("/api/game-feedback/tags")
    public ResponseEntity<FeedbackState> tags(
            @RequestHeader(value = HttpHeaders.AUTHORIZATION, required = false)
            String bearer,
            @RequestBody TagsRequest request
    ) {
        if (request == null) {
            throw badRequest("Gerekçeler gerekli.");
        }
        requireFinished(bearer, request.userId(), request.date(), request.puzzleId());

        Document previous = find(request.userId(), request.date());
        ensureSamePuzzle(previous, request.puzzleId());
        Document previousFeedback = previous == null ? null : previous.get("feedback", Document.class);
        if (previousFeedback == null || previousFeedback.getString("rating") == null) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "Önce İyiydi veya Olmamış seç.");
        }

        List<String> tags = request.tags();
        String rating = previousFeedback.getString("rating");
        Set<String> allowed = "GOOD".equals(rating) ? GOOD_TAGS : BAD_TAGS;
        if (tags == null || tags.size() > allowed.size()
                || tags.stream().anyMatch(tag -> tag == null || !allowed.contains(tag))
                || tags.stream().distinct().count() != tags.size()) {
            throw badRequest("Gerekçelerde geçersiz veya tekrarlanan etiket var.");
        }

        Document saved = mongoTemplate.findAndModify(
                new Query(Criteria.where("_id").is(key(request.userId(), request.date()))
                        .and("puzzleId").is(request.puzzleId())
                        .and("feedback.rating").is(rating)),
                new Update().set("feedback.tags", List.copyOf(tags))
                        .set("feedback.updatedAt", Instant.now()),
                FindAndModifyOptions.options().returnNew(true),
                Document.class,
                COLLECTION
        );
        if (saved == null) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "Değerlendirme değişti; sayfayı yenile.");
        }
        return ResponseEntity.ok().cacheControl(CacheControl.noStore())
                .body(state(saved));
    }

    // /api/admin/* yolundaki mevcut AdminAccessFilter bu isteği korur.
    @GetMapping("/api/admin/game-feedback")
    public ResponseEntity<DailyFeedback> forAdmin(@RequestParam String date) {
        validateDate(date);
        List<Document> saved = mongoTemplate.find(
                new Query(Criteria.where("date").is(date)
                        .and("feedback.rating").exists(true)),
                Document.class,
                COLLECTION
        );

        long good = 0;
        long bad = 0;
        Map<String, Long> tagCounts = new LinkedHashMap<>();
        List<FeedbackRow> items = new ArrayList<>();

        for (Document item : saved) {
            Document feedback = item.get("feedback", Document.class);
            String rating = feedback.getString("rating");
            if ("GOOD".equals(rating)) good++;
            if ("BAD".equals(rating)) bad++;

            List<String> tags = readTags(feedback);
            for (String tag : tags) tagCounts.merge(tag, 1L, Long::sum);

            items.add(new FeedbackRow(
                    item.getString("userId"),
                    item.getString("date"),
                    item.getInteger("puzzleId", 0),
                    rating,
                    tags
            ));
        }

        return ResponseEntity.ok().cacheControl(CacheControl.noStore())
                .body(new DailyFeedback(date, good, bad, tagCounts, items));
    }

    private void requireFinished(String bearer, String userId, String date, int puzzleId) {
        authorization.requireSameUser(bearer, userId);
        validateDate(date);
        if (puzzleId <= 0) throw badRequest("puzzleId geçersiz.");

        AttemptDocument attempt = attempts.findByUserIdAndDate(userId, date)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.CONFLICT,
                        "Bu oyun henüz oynanmadı."));

        if (attempt.puzzleId() != puzzleId) {
            throw badRequest("puzzleId oyunla eşleşmiyor.");
        }
        if (attempt.status() == AttemptDocument.Status.PLAYING
                || !Boolean.TRUE.equals(attempt.verified())) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "Yalnızca doğrulanmış ve bitmiş oyunlar değerlendirilebilir.");
        }
    }

    private void validateDate(String date) {
        try {
            LocalDate.parse(date);
        } catch (DateTimeParseException | NullPointerException exception) {
            throw badRequest("date YYYY-MM-DD biçiminde olmalıdır.");
        }
    }

    private void ensureSamePuzzle(Document saved, int puzzleId) {
        if (saved != null && saved.getInteger("puzzleId", 0) != puzzleId) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "Bu tarihte başka bir bölüm değerlendirilmiş.");
        }
    }

    private Document find(String userId, String date) {
        return mongoTemplate.findOne(keyQuery(userId, date), Document.class, COLLECTION);
    }

    private Query keyQuery(String userId, String date) {
        return new Query(Criteria.where("_id").is(key(userId, date)));
    }

    private String key(String userId, String date) {
        return userId + ":" + date + ":0";
    }

    private FeedbackState state(Document saved) {
        Document feedback = saved == null ? null : saved.get("feedback", Document.class);
        return feedback == null
                ? new FeedbackState(null, List.of())
                : new FeedbackState(feedback.getString("rating"), readTags(feedback));
    }

    private List<String> readTags(Document saved) {
        List<String> tags = saved.getList("tags", String.class);
        return tags == null ? List.of() : tags;
    }

    private ResponseStatusException badRequest(String message) {
        return new ResponseStatusException(HttpStatus.BAD_REQUEST, message);
    }

    public record RatingRequest(String userId, String date, int puzzleId, String rating) {}
    public record TagsRequest(String userId, String date, int puzzleId, List<String> tags) {}
    public record FeedbackState(String rating, List<String> tags) {}
    public record FeedbackRow(String userId, String date, int puzzleId,
                              String rating, List<String> tags) {}
    public record DailyFeedback(String date, long good, long bad,
                                Map<String, Long> tagCounts, List<FeedbackRow> items) {}
}
