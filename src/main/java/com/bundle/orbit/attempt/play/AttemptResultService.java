package com.bundle.orbit.attempt.play;

import com.bundle.orbit.infrastructure.MongoRetry;
import com.bundle.orbit.config.GameTime;
import com.bundle.orbit.config.GameDateWindow;
import com.bundle.orbit.level.service.LevelContractValidator;
import com.bundle.orbit.auth.HostTokenVerifier;
import com.bundle.orbit.level.LevelDocument;
import com.bundle.orbit.level.LevelPayload;
import com.bundle.orbit.level.persistence.LevelRepository;
import com.bundle.orbit.stats.daily.DailyStatsService;
import com.bundle.orbit.stats.user.UserStatsService;
import org.springframework.data.mongodb.MongoTransactionManager;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.query.Criteria;
import org.springframework.data.mongodb.core.query.Query;
import org.springframework.data.mongodb.core.query.Update;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.server.ResponseStatusException;

import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.format.DateTimeParseException;
import java.util.Optional;

import com.bundle.orbit.attempt.RunDocument;
import com.bundle.orbit.attempt.persistence.RunRepository;

@Service
public class AttemptResultService {

    private static final ZoneId GAME_ZONE = GameTime.ZONE;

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

    public AttemptResultService(RunRepository attemptRepository,
            LevelRepository levelRepository, MongoTemplate mongoTemplate,
            DailyStatsService dailyStatsService, UserStatsService userStatsService,
            MongoTransactionManager transactionManager) {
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
        validateRequest(request, archive);

        for (int attemptNumber = 0;
             attemptNumber < MongoRetry.MAX_ATTEMPTS;
             attemptNumber++) {
            try {
                ResultResponse response = transactionTemplate.execute(
                        status -> submitWithinTransaction(request, archive)
                );

                if (response == null) {
                    throw new IllegalStateException(
                            "Sonuç işlemi yanıt döndürmedi."
                    );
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

    private ResultResponse submitWithinTransaction(ResultRequest request,
            boolean archive) {
        validateRequest(request, archive);
        LevelDocument activeLevel = levelRepository
                .findByDateAndLangCodeAndStatus(
                        request.date(),
                        "tr",
                        LevelDocument.Status.APPROVED
                )
                .orElseThrow(() -> new ResponseStatusException(
                        HttpStatus.NOT_FOUND,
                        "Bu tarih için onaylı bölüm bulunamadı."
                ));

        if (activeLevel.puzzleId() != request.puzzleId()
                || activeLevel.revision() != request.revision()) {
            // Eski bölümün çevrimdışı sonucunu kaydetme veya sayma.
            return new ResultResponse(false, false, 0);
        }

        var existing = attemptRepository.findByUserIdAndDateAndPuzzleIdAndRevisionAndRetryNumber(
                request.userId(),
                request.date(),
                request.puzzleId(),
                request.revision(),
                0
        );

        if (existing.isPresent()
                && existing.get().status()
                != RunDocument.Status.PLAYING) {
            return previousResult(existing.get());
        }

        LevelPayload level = findLevelFor(request);
        LevelContractValidator.validate(level);
        if (request.extraMoves() == 3) {
            hostTokens.requireReward(request.userId(), request.date(),
                    request.revision(), request.adProof());
        }

        ResultVerifier.Verification verification =
                ResultVerifier.verify(level, request);

        RunDocument.Status finalStatus =
                RunDocument.Status.valueOf(request.outcome().name());

        if (finishPlayingAttempt(request, verification, finalStatus)) {
            return acceptedResult(request, verification, finalStatus, false);
        }

        existing = attemptRepository.findByUserIdAndDateAndPuzzleIdAndRevisionAndRetryNumber(
                request.userId(),
                request.date(),
                request.puzzleId(),
                request.revision(),
                0
        );

        if (existing.isPresent()) {
            RunDocument attempt = existing.get();

            if (attempt.status() == RunDocument.Status.PLAYING) {
                if (finishPlayingAttempt(
                        request,
                        verification,
                        finalStatus
                )) {
                    return acceptedResult(
                            request,
                            verification,
                            finalStatus,
                            false
                    );
                }

                attempt = attemptRepository
                        .findByUserIdAndDateAndPuzzleIdAndRevisionAndRetryNumber(
                                request.userId(),
                                request.date(),
                                request.puzzleId(),
                                request.revision(),
                                0
                        )
                        .orElseThrow();
            }

            return previousResult(attempt);
        }

        // Çevrimdışı sonuç, /api/start isteğinden önce gelebilir.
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
                Instant.now()
        );

        // Eşzamanlı ekleme çakışırsa transaction geri alınır;
        // submit() yeni transaction ile tekrar dener.
        attemptRepository.insert(completedAttempt);

        return acceptedResult(request, verification, finalStatus, true);
    }

    private LevelPayload findLevelFor(ResultRequest request) {
        Optional<LevelDocument> current = levelRepository
                .findByDateAndLangCodeAndStatus(
                        request.date(),
                        "tr",
                        LevelDocument.Status.APPROVED
                );

        if (current.isPresent()
                && current.get().revision() == request.revision()) {
            return current.get().payload();
        }

        if (current.isEmpty()) {
            throw new ResponseStatusException(
                    HttpStatus.NOT_FOUND,
                    "Bu tarih için bölüm bulunamadı."
            );
        }

        throw new ResponseStatusException(
                HttpStatus.CONFLICT,
                "İstenen bölüm revizyonu arşivde bulunamadı."
        );
    }

    private ResultResponse acceptedResult(
            ResultRequest request,
            ResultVerifier.Verification verification,
            RunDocument.Status finalStatus,
            boolean createdWithoutStart
    ) {
        if (createdWithoutStart) {
            dailyStatsService.recordStart(request.date(), "tr");
        }

        if (verification.verified()) {
            dailyStatsService.recordVerifiedResult(
                    request.date(),
                    "tr",
                    finalStatus,
                    verification.movesLeft()
            );

            userStatsService.recordVerifiedResult(
                    request.userId(), request.date(), finalStatus,
                    verification.movesLeft());
        }

        return new ResultResponse(
                true,
                verification.verified(),
                verification.movesLeft()
        );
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
                        .and("retryNumber").is(0)
                        .and("result.status").is("PLAYING")
        );

        Update update = new Update()
                .set("puzzleId", request.puzzleId())
                .set("revision", request.revision())
                .set("result.status", finalStatus.name())
                .set("result.swaps", request.swaps())
                .set("result.extraMoves", request.extraMoves())
                .set("result.movesLeft", verification.movesLeft())
                .set("result.durationSec", request.durationSec())
                .set("result.verified", verification.verified())
                .set("platform", request.platform())
                .set("appVersion", request.appVersion())
                .set("finishedAt", Instant.now());

        return mongoTemplate
                .updateFirst(query, update, RunDocument.class)
                .getModifiedCount() == 1;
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

    private void validateRequest(ResultRequest request, boolean archive) {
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

        LocalDate today = LocalDate.now(GAME_ZONE);
        if (day.isAfter(today)
                || (!archive && !GameDateWindow.isDailyDate(day, today))) {
            throw new ResponseStatusException(
                    HttpStatus.NOT_FOUND,
                    "Gelecek günün sonucu gönderilemez."
            );
        }
    }

    private boolean isBlank(String value) {
        return value == null || value.isBlank();
    }

    public record ResultResponse(
            boolean accepted,
            boolean verified,
            int movesLeft
    ) {
    }
}
