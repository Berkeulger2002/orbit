package com.bundle.orbit.attempt.play;

import com.bundle.orbit.run.persistence.RunDocument;
import com.bundle.orbit.run.persistence.RunRepository;
import com.bundle.orbit.auth.HostTokenVerifier;
import com.bundle.orbit.config.GameDateWindow;
import com.bundle.orbit.config.GameTime;
import com.bundle.orbit.infrastructure.MongoRetry;
import com.bundle.orbit.level.LevelDocument;
import com.bundle.orbit.level.LevelPayload;
import com.bundle.orbit.level.persistence.LevelRepository;
import com.bundle.orbit.level.service.LevelContractValidator;
import com.bundle.orbit.stats.daily.DailyStatsService;
import com.bundle.orbit.stats.user.UserStatsService;
import java.time.Instant;
import java.time.LocalDate;
import java.time.format.DateTimeParseException;
import java.util.List;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.data.mongodb.MongoTransactionManager;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.query.Criteria;
import org.springframework.data.mongodb.core.query.Query;
import org.springframework.data.mongodb.core.query.Update;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.server.ResponseStatusException;

@Service
public class AttemptResultService {

    private final RunRepository attemptRepository;
    private final LevelRepository levelRepository;
    private final MongoTemplate mongoTemplate;
    private final DailyStatsService dailyStatsService;
    private final UserStatsService userStatsService;
    private final TransactionTemplate transactionTemplate;
    private final HostTokenVerifier hostTokens;

    @Autowired
    public AttemptResultService(
            RunRepository attemptRepository,
            LevelRepository levelRepository,
            MongoTemplate mongoTemplate,
            DailyStatsService dailyStatsService,
            UserStatsService userStatsService,
            MongoTransactionManager transactionManager,
            HostTokenVerifier hostTokens
    ) {
        this.attemptRepository = attemptRepository;
        this.levelRepository = levelRepository;
        this.mongoTemplate = mongoTemplate;
        this.dailyStatsService = dailyStatsService;
        this.userStatsService = userStatsService;
        this.transactionTemplate = new TransactionTemplate(transactionManager);
        this.hostTokens = hostTokens;
    }

    public AttemptResultService(
            RunRepository attemptRepository,
            LevelRepository levelRepository,
            MongoTemplate mongoTemplate,
            DailyStatsService dailyStatsService,
            UserStatsService userStatsService,
            MongoTransactionManager transactionManager
    ) {
        this(attemptRepository, levelRepository, mongoTemplate,
                dailyStatsService, userStatsService, transactionManager,
                new HostTokenVerifier(""));
    }

    public ResultResponse submit(ResultRequest request) {
        return submit(request, false);
    }

    public ResultResponse submitArchive(ResultRequest request) {
        return submit(request, true);
    }

    private ResultResponse submit(ResultRequest request, boolean archive) {
        LocalDate day = validateRequest(request, archive);

        for (int attemptNumber = 0; attemptNumber < MongoRetry.MAX_ATTEMPTS; attemptNumber++) {
            try {
                ResultResponse response = transactionTemplate.execute(
                        status -> submitWithinTransaction(request, day, archive)
                );

                if (response == null) {
                    throw new IllegalStateException("Sonuç işlemi yanıt döndürmedi.");
                }

                return response;
            } catch (RuntimeException exception) {
                if (!MongoRetry.retryStartOrResult(exception)
                        || attemptNumber == MongoRetry.MAX_ATTEMPTS - 1) {
                    throw exception;
                }
            }
        }

        throw new IllegalStateException("Sonuç işlemi tamamlanamadı.");
    }

    private ResultResponse submitWithinTransaction(ResultRequest request, LocalDate day, boolean archive) {
        requirePlayableDate(day, archive);

        LevelDocument activeLevel = levelRepository
                .findByDateAndLangCodeAndStatus(request.date(), "tr", LevelDocument.Status.APPROVED)
                .orElseThrow(() -> new ResponseStatusException(
                        HttpStatus.NOT_FOUND,
                        "Bu tarih için onaylı bölüm bulunamadı."
                ));

        if (activeLevel.puzzleId() != request.puzzleId()
                || activeLevel.revision() != request.revision()) {
            return new ResultResponse(false, false, 0);
        }

        var existing = attemptRepository.findByUserIdAndDateAndRevision(
                request.userId(),
                request.date(),
                request.revision()
        );

        if (existing.isPresent() && existing.get().puzzleId() != request.puzzleId()) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "Bu tarih ve sürüm başka bir bulmacada kullanılmış.");
        }

        if (existing.isPresent() && existing.get().status() != RunDocument.Status.PLAYING) {
            return previousResult(existing.get());
        }

        if (archive && existing.isEmpty()) {
            throw new ResponseStatusException(
                    HttpStatus.CONFLICT,
                    "Arşiv oyunu başlatılmadan sonuç gönderilemez."
            );
        }

        LevelPayload level = activeLevel.payload();
        LevelContractValidator.validate(level);

        if (request.extraMoves() == 3) {
            hostTokens.requireReward(request.userId(), request.date(), request.revision(), request.adProof());
        }

        ResultVerifier.Verification verification = ResultVerifier.verify(
                level,
                request.date(),
                request.puzzleId(),
                request.revision(),
                request.swaps(),
                request.extraMoves(),
                request.outcome().name()
        );

        RunDocument.Status finalStatus = RunDocument.Status.valueOf(request.outcome().name());

        if (existing.isPresent()) {
            if (finishPlayingAttempt(request, verification, finalStatus)) {
                boolean isArchiveRun = archive || Boolean.TRUE.equals(existing.get().archive());
                return acceptedResult(request, verification, finalStatus, false, isArchiveRun);
            }

            RunDocument latest = attemptRepository
                    .findByUserIdAndDateAndRevision(
                            request.userId(),
                            request.date(),
                            request.revision()
                    )
                    .orElseThrow();
            return previousResult(latest);
        }

        // Çevrimdışı sonuç yalnızca günlük pencere için /api/start isteğinden önce gelebilir.
        RunDocument completedAttempt = new RunDocument(
                null,
                request.userId(),
                request.date(),
                request.puzzleId(),
                request.revision(),
                finalStatus,
                request.swaps(),
                request.extraMoves(),
                verification.movesLeft(),
                request.durationSec(),
                verification.verified(),
                request.platform(),
                request.appVersion(),
                Instant.now(),
                Instant.now(),
                false
        );

        attemptRepository.insert(completedAttempt);
        return acceptedResult(request, verification, finalStatus, true, false);
    }

    private ResultResponse acceptedResult(
            ResultRequest request,
            ResultVerifier.Verification verification,
            RunDocument.Status finalStatus,
            boolean createdWithoutStart,
            boolean archive
    ) {
        if (createdWithoutStart && !archive) {
            dailyStatsService.recordStart(request.date(), "tr");
        }

        if (verification.verified()) {
            if (!archive) {
                dailyStatsService.recordVerifiedResult(
                        request.date(),
                        "tr",
                        finalStatus,
                        verification.movesLeft()
                );
            }

            userStatsService.recordVerifiedResult(
                    request.userId(),
                    request.date(),
                    finalStatus,
                    verification.movesLeft(),
                    archive
            );
        }

        return new ResultResponse(true, verification.verified(), verification.movesLeft());
    }

    private boolean finishPlayingAttempt(
            ResultRequest request,
            ResultVerifier.Verification verification,
            RunDocument.Status finalStatus
    ) {
        Query query = new Query(
                Criteria.where("userId").is(request.userId())
                        .and("date").is(request.date())
                        .and("puzzleId").is(request.puzzleId())
                        .and("revision").is(request.revision())
                        .and("result.status").is("PLAYING")
        );

        Update update = new Update()
                .set("result.status", finalStatus.name())
                .set("result.swaps", request.swaps())
                .set("result.extraMoves", request.extraMoves())
                .set("result.movesLeft", verification.movesLeft())
                .set("result.durationSec", request.durationSec())
                .set("result.verified", verification.verified())
                .set("platform", request.platform())
                .set("appVersion", request.appVersion())
                .set("finishedAt", Instant.now());

        return mongoTemplate.updateFirst(query, update, RunDocument.class).getModifiedCount() == 1;
    }

    private ResultResponse previousResult(RunDocument attempt) {
        if (attempt.status() == RunDocument.Status.PLAYING) {
            throw new ResponseStatusException(
                    HttpStatus.CONFLICT,
                    "Sonuç kaydı işleniyor; isteği tekrar deneyin."
            );
        }

        return new ResultResponse(
                false,
                Boolean.TRUE.equals(attempt.verified()),
                attempt.movesLeft()
        );
    }

    private LocalDate validateRequest(ResultRequest request, boolean archive) {
        if (request == null
                || isBlank(request.userId())
                || isBlank(request.date())
                || isBlank(request.platform())
                || isBlank(request.appVersion())
                || request.puzzleId() <= 0
                || request.revision() <= 0
                || request.outcome() == null
                || request.durationSec() < 0) {
            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST,
                    "Sonuç isteğinde zorunlu alanlar eksik veya geçersiz."
            );
        }

        LocalDate day;
        try {
            day = LocalDate.parse(request.date());
        } catch (DateTimeParseException exception) {
            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST,
                    "date alanı YYYY-MM-DD biçiminde olmalıdır."
            );
        }

        requirePlayableDate(day, archive);
        return day;
    }

    private void requirePlayableDate(LocalDate day, boolean archive) {
        LocalDate today = LocalDate.now(GameTime.ZONE);
        boolean allowed = archive
                ? GameDateWindow.isArchiveDate(day, today)
                : GameDateWindow.isDailyDate(day, today);

        if (!allowed) {
            throw new ResponseStatusException(
                    HttpStatus.NOT_FOUND,
                    "Bu tarih için sonuç gönderilemez."
            );
        }
    }

    private boolean isBlank(String value) {
        return value == null || value.isBlank();
    }

    public record ResultRequest(
            String userId,
            String date,
            int puzzleId,
            int revision,
            List<List<Integer>> swaps,
            int extraMoves,
            Outcome outcome,
            long durationSec,
            String platform,
            String appVersion,
            String adProof
    ) {
        public ResultRequest(
                String userId, String date, int puzzleId, int revision,
                List<List<Integer>> swaps, int extraMoves, Outcome outcome,
                long durationSec, String platform, String appVersion
        ) {
            this(userId, date, puzzleId, revision, swaps, extraMoves, outcome,
                    durationSec, platform, appVersion, null);
        }

        public enum Outcome {
            SOLVED,
            SOLVED_EXTRA,
            LOST
        }
    }

    public record ResultResponse(boolean accepted, boolean verified, int movesLeft) {}
}
