package com.bundle.orbit.attempt.retry;

import com.bundle.orbit.config.GameTime;
import com.bundle.orbit.attempt.RunIds;
import com.bundle.orbit.auth.GuestAuthorizationService;
import com.bundle.orbit.auth.HostTokenVerifier;
import org.springframework.beans.factory.annotation.Autowired;
import com.bundle.orbit.level.LevelDocument;
import com.bundle.orbit.level.LevelPayload;
import com.bundle.orbit.level.persistence.LevelRepository;
import java.time.LocalDate;
import java.util.List;
import org.bson.Document;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.stereotype.Service;

import com.bundle.orbit.attempt.play.ResultRequest;
import com.bundle.orbit.attempt.play.ResultVerifier;

@Service
public class ReplayService {
    private final ReplayRunRepository runs;
    private final LevelRepository levels;
    private final GuestAuthorizationService authorization;
    private final HostTokenVerifier hostTokens;

    @Autowired
    public ReplayService(
            ReplayRunRepository runs,
            LevelRepository levels,
            GuestAuthorizationService authorization,
            HostTokenVerifier hostTokens
    ) {
        this.runs = runs;
        this.levels = levels;
        this.authorization = authorization;
        this.hostTokens = hostTokens;
    }

    public ReplayService(ReplayRunRepository runs, LevelRepository levels,
            GuestAuthorizationService authorization) {
        this(runs, levels, authorization, new HostTokenVerifier(""));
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
            long durationSec,
            String adProof
    ) {
        public FinishRequest(String userId, String date, int puzzleId,
                int revision, int retryNumber, List<List<Integer>> swaps,
                int extraMoves, String outcome, long durationSec) {
            this(userId, date, puzzleId, revision, retryNumber, swaps,
                    extraMoves, outcome, durationSec, null);
        }
    }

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

    public Run start(
            String bearer, StartRequest request
    ) {
        if (request == null) throw bad();

        authorization.requireSameUser(bearer, request.userId());

        LevelPayload level = level(
                request.date(),
                request.puzzleId(),
                request.revision()
        );

        Document first = runs.findRun(request.userId(), request.date(),
                level.puzzleId(), level.revision(), 0);

        String firstStatus = result(first).getString("status");
        if (
                first == null ||
                        !("SOLVED".equals(firstStatus)
                                || "SOLVED_EXTRA".equals(firstStatus)
                                || "LOST".equals(firstStatus)) ||
                        !(first.get("puzzleId") instanceof Number oldPuzzle) ||
                        oldPuzzle.intValue() != level.puzzleId() ||
                        !(first.get("revision") instanceof Number oldRevision) ||
                        oldRevision.intValue() != level.revision()
        ) {
            throw new ResponseStatusException(
                    HttpStatus.CONFLICT,
                    "Yeniden oynamak için önce tamamlanmış bir oyun gerekir."
            );
        }

        for (int i = 0; i < 3; i++) {
            Document latest = runs.latest(
                    request.userId(),
                    request.date(),
                    level.puzzleId(),
                    level.revision()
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
                    RunIds.key(request.userId(), request.date(),
                            level.puzzleId(), level.revision(), number)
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
                runs.insert(run);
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

    public Result finish(
            String bearer, FinishRequest request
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

        Document run = runs.findRun(request.userId(), request.date(),
                request.puzzleId(), request.revision(),
                request.retryNumber());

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

        String runId = run.getString("_id");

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

        if (request.extraMoves() == 3 && runs.extraMovesUsedElsewhere(
                request.userId(), request.date(), request.puzzleId(),
                request.revision(), request.retryNumber())) {
            throw new ResponseStatusException(
                    HttpStatus.CONFLICT,
                    "Bu günün ek hamle hakkı zaten kullanıldı."
            );
        }

        if (request.extraMoves() == 3) {
            hostTokens.requireReward(request.userId(), request.date(),
                    request.revision(), request.adProof());
        }

        int movesLeft = verify(level, request);

        Document saved = runs.completeIfPlaying(runId, request.outcome(),
                request.swaps(), request.extraMoves(), movesLeft,
                request.durationSec(), java.time.Instant.now());

        if (saved != null) {
            return new Result(true, true, movesLeft);
        }

        Document completed = runs.findById(runId);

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

    public Stats stats(
            String bearer, String userId
    ) {
        authorization.requireSameUser(bearer, userId);

        long retries = runs.countRetries(userId);
        long completed = runs.countCompleted(userId);
        long solved = runs.countSolved(userId);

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
                                    GameTime.ZONE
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

    private static ResponseStatusException bad() {
        return new ResponseStatusException(
                HttpStatus.BAD_REQUEST,
                "Geçersiz tekrar isteği."
        );
    }
}
