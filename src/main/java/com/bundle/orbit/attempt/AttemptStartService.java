package com.bundle.orbit.attempt;

import com.bundle.orbit.level.LevelContractValidator;
import com.bundle.orbit.level.LevelDocument;
import com.bundle.orbit.level.LevelPayload;
import com.bundle.orbit.level.LevelRepository;
import com.bundle.orbit.stats.DailyStatsService;
import com.mongodb.MongoException;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.dao.TransientDataAccessException;
import org.springframework.data.mongodb.MongoTransactionManager;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.server.ResponseStatusException;

import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.format.DateTimeParseException;
import java.util.List;

@Service
public class AttemptStartService {

    private static final ZoneId GAME_ZONE = ZoneId.of("Europe/Istanbul");
    private static final int MAX_ATTEMPTS = 3;

    private final AttemptRepository attemptRepository;
    private final LevelRepository levelRepository;
    private final DailyStatsService dailyStatsService;
    private final PlayerRunProjection projection;
    private final TransactionTemplate transactionTemplate;

    public AttemptStartService(
            AttemptRepository attemptRepository,
            LevelRepository levelRepository,
            DailyStatsService dailyStatsService,
            PlayerRunProjection projection,
            MongoTransactionManager transactionManager
    ) {
        this.attemptRepository = attemptRepository;
        this.levelRepository = levelRepository;
        this.dailyStatsService = dailyStatsService;
        this.projection = projection;
        this.transactionTemplate = new TransactionTemplate(transactionManager);
    }

    public void start(StartRequest request) {
        validateRequest(request);

        LocalDate requestedDate = LocalDate.parse(request.date());
        LocalDate today = LocalDate.now(GAME_ZONE);

        if (requestedDate.isAfter(today)) {
            throw new ResponseStatusException(
                    HttpStatus.NOT_FOUND,
                    "Bu tarih için oyun başlatılamaz."
            );
        }

        for (int attemptNumber = 0;
             attemptNumber < MAX_ATTEMPTS;
             attemptNumber++) {
            try {
                transactionTemplate.executeWithoutResult(
                        status -> insertStartAndCount(request)
                );
                return;
            } catch (RuntimeException exception) {
                boolean retryable = isRetryable(exception);

                if (!retryable || attemptNumber == MAX_ATTEMPTS - 1) {
                    throw exception;
                }
            }
        }
    }

    private void insertStartAndCount(StartRequest request) {
        LevelDocument levelDocument = levelRepository
                .findByDateAndLangCodeAndStatus(
                        request.date(),
                        "tr",
                        LevelDocument.Status.APPROVED
                )
                .orElseThrow(() -> new ResponseStatusException(
                        HttpStatus.NOT_FOUND,
                        "Bu tarih için onaylı bölüm bulunamadı."
                ));

        LevelPayload level = levelDocument.payload();
        LevelContractValidator.validate(level);

        if (level.puzzleId() != request.puzzleId()) {
            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST,
                    "puzzleId, günün bölümüyle eşleşmiyor."
            );
        }

        AttemptDocument existing = attemptRepository
                .findByUserIdAndDate(request.userId(), request.date())
                .orElse(null);

        if (existing != null) {
            if (existing.puzzleId() != level.puzzleId()
                    || existing.revision() != level.revision()) {
                throw new ResponseStatusException(
                        HttpStatus.CONFLICT,
                        "Oyuncunun denemesi güncel bölümle eşleşmiyor."
                );
            }

            return;
        }

        AttemptDocument attempt = new AttemptDocument(
                null,
                request.userId(),
                request.date(),
                level.puzzleId(),
                level.revision(),
                AttemptDocument.Status.PLAYING,
                List.of(),
                0,
                level.budget(),
                0L,
                null,
                request.platform(),
                request.appVersion(),
                Instant.now(),
                null
        );

        attemptRepository.insert(attempt);
        projection.firstStarted(attempt);
        dailyStatsService.recordStart(request.date(), "tr");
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

    private void validateRequest(StartRequest request) {
        if (request == null
                || isBlank(request.userId())
                || isBlank(request.date())
                || isBlank(request.platform())
                || isBlank(request.appVersion())
                || request.puzzleId() <= 0) {
            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST,
                    "Başlatma isteğinde zorunlu alanlar eksik veya geçersiz."
            );
        }

        try {
            LocalDate.parse(request.date());
        } catch (DateTimeParseException exception) {
            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST,
                    "date alanı YYYY-MM-DD biçiminde olmalıdır."
            );
        }
    }

    private boolean isBlank(String value) {
        return value == null || value.isBlank();
    }
}
