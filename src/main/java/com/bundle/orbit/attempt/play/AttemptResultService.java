package com.bundle.orbit.attempt.play;

import com.bundle.orbit.level.service.LevelContractValidator;
import com.bundle.orbit.level.LevelDocument;
import com.bundle.orbit.level.LevelHistoryDocument;
import com.bundle.orbit.level.persistence.LevelHistoryRepository;
import com.bundle.orbit.level.LevelPayload;
import com.bundle.orbit.level.persistence.LevelRepository;
import com.bundle.orbit.stats.daily.DailyStatsService;
import com.bundle.orbit.stats.user.UserStatsService;
import com.mongodb.MongoException;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.dao.TransientDataAccessException;
import org.springframework.data.mongodb.MongoTransactionManager;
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

import com.bundle.orbit.attempt.AttemptDocument;
import com.bundle.orbit.attempt.persistence.AttemptRepository;

@Service
public class AttemptResultService {

    private static final ZoneId GAME_ZONE = ZoneId.of("Europe/Istanbul");
    private static final int MAX_TRANSACTION_ATTEMPTS = 3;

    private final AttemptRepository attemptRepository;
    private final LevelRepository levelRepository;
    private final LevelHistoryRepository levelHistoryRepository;
    private final MongoTemplate mongoTemplate;
    private final DailyStatsService dailyStatsService;
    private final UserStatsService userStatsService;
    private final TransactionTemplate transactionTemplate;

    public AttemptResultService(
            AttemptRepository attemptRepository,
            LevelRepository levelRepository,
            LevelHistoryRepository levelHistoryRepository,
            MongoTemplate mongoTemplate,
            DailyStatsService dailyStatsService,
            UserStatsService userStatsService,
            MongoTransactionManager transactionManager
    ) {
        this.attemptRepository = attemptRepository;
        this.levelRepository = levelRepository;
        this.levelHistoryRepository = levelHistoryRepository;
        this.mongoTemplate = mongoTemplate;
        this.dailyStatsService = dailyStatsService;
        this.userStatsService = userStatsService;
        this.transactionTemplate = new TransactionTemplate(transactionManager);
    }

    public ResultResponse submit(ResultRequest request) {
        validateRequest(request);

        for (int attemptNumber = 0;
             attemptNumber < MAX_TRANSACTION_ATTEMPTS;
             attemptNumber++) {
            try {
                ResultResponse response = transactionTemplate.execute(
                        status -> submitWithinTransaction(request)
                );

                if (response == null) {
                    throw new IllegalStateException(
                            "Sonuç işlemi yanıt döndürmedi."
                    );
                }

                return response;
            } catch (RuntimeException exception) {
                if (!isRetryable(exception)
                        || attemptNumber == MAX_TRANSACTION_ATTEMPTS - 1) {
                    throw exception;
                }
            }
        }

        throw new IllegalStateException("Sonuç işlemi tamamlanamadı.");
    }

    private ResultResponse submitWithinTransaction(ResultRequest request) {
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

        var existing = attemptRepository.findByUserIdAndDate(
                request.userId(),
                request.date()
        );

        if (existing.isPresent()
                && existing.get().status()
                != AttemptDocument.Status.PLAYING) {
            return previousResult(existing.get());
        }

        LevelPayload level = findLevelFor(request);
        LevelContractValidator.validate(level);

        ResultVerifier.Verification verification =
                ResultVerifier.verify(level, request);

        AttemptDocument.Status finalStatus =
                AttemptDocument.Status.valueOf(request.outcome().name());

        if (finishPlayingAttempt(request, verification, finalStatus)) {
            return acceptedResult(request, verification, finalStatus, false);
        }

        existing = attemptRepository.findByUserIdAndDate(
                request.userId(),
                request.date()
        );

        if (existing.isPresent()) {
            AttemptDocument attempt = existing.get();

            if (attempt.status() == AttemptDocument.Status.PLAYING) {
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
                        .findByUserIdAndDate(
                                request.userId(),
                                request.date()
                        )
                        .orElseThrow();
            }

            return previousResult(attempt);
        }

        // Çevrimdışı sonuç, /api/start isteğinden önce gelebilir.
        AttemptDocument completedAttempt = new AttemptDocument(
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

        Optional<LevelHistoryDocument> historical =
                levelHistoryRepository.findByDateAndLangCodeAndRevision(
                        request.date(),
                        "tr",
                        request.revision()
                );

        if (historical.isPresent()) {
            LevelPayload payload = historical.get().payload();

            if (payload == null
                    || !request.date().equals(payload.date())
                    || !"tr".equals(payload.langCode())
                    || request.revision() != payload.revision()) {
                throw new ResponseStatusException(
                        HttpStatus.INTERNAL_SERVER_ERROR,
                        "Arşivdeki bölüm kimliği hatalı."
                );
            }

            return payload;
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
            AttemptDocument.Status finalStatus,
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

            userStatsService.rebuild(request.userId());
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
            AttemptDocument.Status finalStatus
    ) {
        Query query = new Query(
                Criteria.where("userId").is(request.userId())
                        .and("date").is(request.date())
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
                .updateFirst(query, update, AttemptDocument.class)
                .getModifiedCount() == 1;
    }

    private ResultResponse previousResult(AttemptDocument attempt) {
        if (attempt.status() == AttemptDocument.Status.PLAYING) {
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

    private boolean isRetryable(RuntimeException exception) {
        if (exception instanceof DuplicateKeyException
                || exception instanceof TransientDataAccessException) {
            return true;
        }

        Throwable cause = exception;

        while (cause != null) {
            if (cause instanceof MongoException mongoException
                    && (mongoException.hasErrorLabel(
                    "TransientTransactionError"
            ) || mongoException.hasErrorLabel(
                    "UnknownTransactionCommitResult"
            ))) {
                return true;
            }

            cause = cause.getCause();
        }

        return false;
    }

    private void validateRequest(ResultRequest request) {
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

        if (day.isAfter(LocalDate.now(GAME_ZONE))) {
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
