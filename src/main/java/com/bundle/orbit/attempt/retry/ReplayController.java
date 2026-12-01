package com.bundle.orbit.attempt.retry;

import com.bundle.orbit.auth.GuestAuthorizationService;
import com.bundle.orbit.level.LevelDocument;
import com.bundle.orbit.level.LevelPayload;
import com.bundle.orbit.level.persistence.LevelRepository;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.List;
import org.bson.Document;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.data.domain.Sort;
import org.springframework.data.mongodb.core.FindAndModifyOptions;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.query.Criteria;
import org.springframework.data.mongodb.core.query.Query;
import org.springframework.data.mongodb.core.query.Update;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

import com.bundle.orbit.attempt.play.ResultRequest;
import com.bundle.orbit.attempt.play.ResultVerifier;
import com.bundle.orbit.attempt.play.StartRequest;

@RestController
@RequestMapping("/api/retry")
public class ReplayController {
    private static final String RUNS = "player-runs";
    private final MongoTemplate mongo;
    private final LevelRepository levels;
    private final GuestAuthorizationService authorization;

    public ReplayController(
            MongoTemplate mongo,
            LevelRepository levels,
            GuestAuthorizationService authorization
    ) {
        this.mongo = mongo;
        this.levels = levels;
        this.authorization = authorization;
    }

    public record StartRequest(
            String userId,
            String date,
            int puzzleId,
            int revision
    ) {}

    public record Run(int retryNumber, String status) {}

    public record FinishRequest(
            String userId,
            String date,
            int puzzleId,
            int revision,
            int retryNumber,
            List<List<Integer>> swaps,
            int extraMoves,
            String outcome,
            long durationSec
    ) {}

    public record Result(
            boolean accepted,
            boolean verified,
            int movesLeft
    ) {}

    public record Stats(
            long retries,
            long completed,
            long solved,
            int successPercent
    ) {}

    @PostMapping("/start")
    public Run start(
            @RequestHeader(
                    value = HttpHeaders.AUTHORIZATION,
                    required = false
            ) String bearer,
            @RequestBody StartRequest request
    ) {
        if (request == null) throw bad();

        authorization.requireSameUser(bearer, request.userId());

        LevelPayload level = level(
                request.date(),
                request.puzzleId(),
                request.revision()
        );

        Document first = mongo.findOne(
                Query.query(
                        Criteria.where("_id")
                                .is(key(request.userId(), request.date(), 0))
                ),
                Document.class,
                RUNS
        );

        if (
                first == null ||
                        !Boolean.TRUE.equals(result(first).getBoolean("verified")) ||
                        !"LOST".equals(result(first).getString("status")) ||
                        !(first.get("puzzleId") instanceof Number oldPuzzle) ||
                        oldPuzzle.intValue() != level.puzzleId()
        ) {
            throw new ResponseStatusException(
                    HttpStatus.CONFLICT,
                    "Yeniden deneme için önce doğrulanmış bir kayıp gerekir."
            );
        }

        for (int i = 0; i < 3; i++) {
            Document latest = latest(
                    request.userId(),
                    request.date()
            );

            if (
                    latest != null &&
                            "PLAYING".equals(result(latest).getString("status"))
            ) {
                return new Run(
                        latest.getInteger("retryNumber"),
                        "PLAYING"
                );
            }

            if (
                    latest != null &&
                           ("SOLVED".equals(result(latest).getString("status"))
                                   || "SOLVED_EXTRA".equals(result(latest).getString("status")))
            ) {
                throw new ResponseStatusException(
                        HttpStatus.CONFLICT,
                        "Bu bölüm zaten çözüldü."
                );
            }

            int number = latest == null
                    ? 1
                    : latest.getInteger("retryNumber") + 1;

            if (number > 100) {
                throw new ResponseStatusException(
                        HttpStatus.TOO_MANY_REQUESTS,
                        "Bu bölüm için tekrar sınırına ulaşıldı."
                );
            }

            Document run = new Document(
                    "_id",
                    key(request.userId(), request.date(), number)
            )
                    .append("userId", request.userId())
                    .append("date", request.date())
                    .append("puzzleId", level.puzzleId())
                    .append("revision", level.revision())
                    .append("retryNumber", number)
                    .append("schemaVersion", 1)
                    .append("langCode", "tr")
                    .append("result", new Document("status", "PLAYING"))
                    .append("startedAt", java.time.Instant.now());

            try {
                mongo.insert(run, RUNS);
                return new Run(number, "PLAYING");
            } catch (DuplicateKeyException concurrentStart) {
                // Aynı başlatma isteği tekrarlanmış olabilir.
            }
        }

        throw new ResponseStatusException(
                HttpStatus.CONFLICT,
                "Tekrar başlatılamadı."
        );
    }

    @PostMapping("/result")
    public Result finish(
            @RequestHeader(
                    value = HttpHeaders.AUTHORIZATION,
                    required = false
            ) String bearer,
            @RequestBody FinishRequest request
    ) {
        if (
                request == null ||
                        request.retryNumber() < 1 ||
                        request.retryNumber() > 100 ||
                        request.durationSec() < 0 ||
                        request.swaps() == null ||
                        request.outcome() == null
        ) {
            throw bad();
        }

        authorization.requireSameUser(bearer, request.userId());

        LevelPayload level = level(
                request.date(),
                request.puzzleId(),
                request.revision()
        );

        String runId = key(
                request.userId(),
                request.date(),
                request.retryNumber()
        );

        Document run = mongo.findById(
                runId,
                Document.class,
                RUNS
        );

        if (
                run == null ||
                        !request.userId().equals(run.getString("userId")) ||
                        !request.date().equals(run.getString("date")) ||
                        request.puzzleId() != run.getInteger("puzzleId") ||
                        request.revision() != run.getInteger("revision")
        ) {
            throw new ResponseStatusException(
                    HttpStatus.CONFLICT,
                    "Bu tekrar bulunamadı."
            );
        }

        if (!"PLAYING".equals(result(run).getString("status"))) {
            if (
                    !request.outcome().equals(result(run).getString("status")) ||
                            !request.swaps().equals(result(run).get("swaps")) ||
                            request.extraMoves() != result(run).getInteger("extraMoves", 0)
            ) {
                throw new ResponseStatusException(
                        HttpStatus.CONFLICT,
                        "Bu tekrarın sonucu daha önce farklı kaydedildi."
                );
            }

            return new Result(
                    false,
                    true,
                    result(run).getInteger("movesLeft", 0)
            );
        }

        if (request.extraMoves() == 3 && mongo.exists(
                Query.query(Criteria.where("userId").is(request.userId())
                        .and("date").is(request.date())
                        .and("retryNumber").ne(request.retryNumber())
                        .and("result.extraMoves").is(3)),
                RUNS
        )) {
            throw new ResponseStatusException(
                    HttpStatus.CONFLICT,
                    "Bu günün ek hamle hakkı zaten kullanıldı."
            );
        }

        int movesLeft = verify(level, request);

        Query playing = Query.query(
                Criteria.where("_id")
                        .is(runId)
                        .and("result.status")
                        .is("PLAYING")
        );

        Update update = new Update()
                .set("result.status", request.outcome())
                .set("result.swaps", request.swaps())
                .set("result.extraMoves", request.extraMoves())
                .set("result.verified", true)
                .set("result.movesLeft", movesLeft)
                .set("result.durationSec", request.durationSec())
                .set("finishedAt", java.time.Instant.now());

        Document saved = mongo.findAndModify(
                playing,
                update,
                FindAndModifyOptions.options().returnNew(true),
                Document.class,
                RUNS
        );

        if (saved != null) {
            return new Result(true, true, movesLeft);
        }

        Document completed = mongo.findById(
                runId,
                Document.class,
                RUNS
        );

        if (completed == null) {
            throw new ResponseStatusException(
                    HttpStatus.CONFLICT,
                    "Tekrar sonucu bulunamadı."
            );
        }


        return new Result(
                false,
                true,
                result(completed).getInteger("movesLeft", 0)
        );
    }

    @GetMapping("/stats")
    public Stats stats(
            @RequestHeader(
                    value = HttpHeaders.AUTHORIZATION,
                    required = false
            ) String bearer,
            @RequestParam String userId
    ) {
        authorization.requireSameUser(bearer, userId);

        long retries = mongo.count(
                Query.query(
                        Criteria.where("userId").is(userId)
                                .and("retryNumber").gte(1)
                ),
                RUNS
        );

        long completed = mongo.count(
                Query.query(
                        Criteria.where("userId")
                                .is(userId)
                                .and("retryNumber").gte(1)
                                .and("result.status")
                                .in("SOLVED", "SOLVED_EXTRA", "LOST")
                ),
                RUNS
        );

        long solved = mongo.count(
                Query.query(
                        Criteria.where("userId")
                                .is(userId)
                                .and("retryNumber").gte(1)
                                .and("result.status")
                                .in("SOLVED", "SOLVED_EXTRA")
                ),
                RUNS
        );

        return new Stats(
                retries,
                completed,
                solved,
                completed == 0
                        ? 0
                        : (int) Math.round(solved * 100.0 / completed)
        );
    }

    private LevelPayload level(
            String date,
            int puzzleId,
            int revision
    ) {
        try {
            LocalDate parsed = LocalDate.parse(date);

            if (
                    parsed.isAfter(
                            LocalDate.now(
                                    ZoneId.of("Europe/Istanbul")
                            )
                    )
            ) {
                throw bad();
            }
        } catch (RuntimeException invalid) {
            throw bad();
        }

        LevelPayload level = levels
                .findByDateAndLangCodeAndStatus(
                        date,
                        "tr",
                        LevelDocument.Status.APPROVED
                )
                .orElseThrow(
                        () -> new ResponseStatusException(
                                HttpStatus.NOT_FOUND,
                                "Bölüm bulunamadı."
                        )
                )
                .payload();

        if (
                level.puzzleId() != puzzleId ||
                        level.revision() != revision
        ) {
            throw new ResponseStatusException(
                    HttpStatus.CONFLICT,
                    "Bölüm sürümü değişti."
            );
        }

        return level;
    }

    private Document latest(String userId, String date) {
        return mongo.findOne(
                Query.query(
                        Criteria.where("userId")
                                .is(userId)
                                .and("date")
                                .is(date)
                                .and("retryNumber").gte(1)
                ).with(
                        Sort.by(
                                Sort.Direction.DESC,
                                "retryNumber"
                        )
                ),
                Document.class,
                RUNS
        );
    }

    private static Document result(Document run) {
        if (run == null) return new Document();
        Document result = run.get("result", Document.class);
        return result == null ? new Document() : result;
    }

    private int verify(
            LevelPayload level,
            FinishRequest result
    ) {
        ResultRequest.Outcome outcome;

        try {
            outcome = ResultRequest.Outcome.valueOf(
                    result.outcome()
            );
        } catch (RuntimeException invalid) {
            throw bad();
        }

        ResultRequest canonical = new ResultRequest(
                result.userId(),
                result.date(),
                result.puzzleId(),
                result.revision(),
                result.swaps(),
                result.extraMoves(),
                outcome,
                result.durationSec(),
                "web",
                "0.1.0"
        );

        ResultVerifier.Verification verified =
                ResultVerifier.verify(level, canonical);

        if (!verified.verified()) {
            throw bad();
        }

        return verified.movesLeft();
    }

    private static String key(
            String userId,
            String date,
            int number
    ) {
        return userId + ":" + date + ":" + number;
    }

    private static ResponseStatusException bad() {
        return new ResponseStatusException(
                HttpStatus.BAD_REQUEST,
                "Geçersiz tekrar isteği."
        );
    }
}
