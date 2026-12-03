package com.bundle.orbit.attempt.play;

import com.bundle.orbit.infrastructure.MongoRetry;
import com.bundle.orbit.config.GameTime;
import com.bundle.orbit.config.GameDateWindow;
import com.bundle.orbit.level.service.LevelContractValidator;
import com.bundle.orbit.level.LevelDocument;
import com.bundle.orbit.level.LevelPayload;
import com.bundle.orbit.level.persistence.LevelRepository;
import com.bundle.orbit.stats.daily.DailyStatsService;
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

import com.bundle.orbit.attempt.RunDocument;
import com.bundle.orbit.attempt.persistence.RunRepository;

@Service
public class AttemptStartService {

    private static final ZoneId GAME_ZONE = GameTime.ZONE;

    private final RunRepository attemptRepository;
    private final LevelRepository levelRepository;
    private final DailyStatsService dailyStatsService;
    private final TransactionTemplate transactionTemplate;

    public AttemptStartService(
            RunRepository attemptRepository,
            LevelRepository levelRepository,
            DailyStatsService dailyStatsService,
            MongoTransactionManager transactionManager
    ) {
        this.attemptRepository = attemptRepository;
        this.levelRepository = levelRepository;
        this.dailyStatsService = dailyStatsService;
        this.transactionTemplate = new TransactionTemplate(transactionManager);
    }

    public void start(StartRequest request) {
        start(request, false);
    }

    public void startArchive(StartRequest request) {
        start(request, true);
    }

    private void start(StartRequest request, boolean archive) {
        validateRequest(request);

        LocalDate requestedDate = LocalDate.parse(request.date());
        LocalDate today = LocalDate.now(GAME_ZONE);

        if (requestedDate.isAfter(today)
                || (!archive && !GameDateWindow.isDailyDate(
                        requestedDate, today))) {
            throw new ResponseStatusException(
                    HttpStatus.NOT_FOUND,
                    "Bu tarih için oyun başlatılamaz."
            );
        }

        for (int attemptNumber = 0;
             attemptNumber < MongoRetry.MAX_ATTEMPTS;
             attemptNumber++) {
            try {
                transactionTemplate.executeWithoutResult(
                        status -> insertStartAndCount(request, archive)
                );
                return;
            } catch (RuntimeException exception) {
                boolean retryable = MongoRetry.retryStartOrResult(exception);

                if (!retryable || attemptNumber == MongoRetry.MAX_ATTEMPTS - 1) {
                    throw exception;
                }
            }
        }
    }

    private void insertStartAndCount(StartRequest request,
            boolean archive) {
        LocalDate day = LocalDate.parse(request.date());
        LocalDate today = LocalDate.now(GAME_ZONE);
        if (day.isAfter(today)
                || (!archive && !GameDateWindow.isDailyDate(day, today))) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND,
                    "Bu tarih için oyun başlatılamaz.");
        }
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

        RunDocument existing = attemptRepository
                .findByUserIdAndDateAndPuzzleIdAndRevisionAndRetryNumber(
                        request.userId(), request.date(), level.puzzleId(),
                        level.revision(), 0)
                .orElse(null);

        if (existing != null) {
            return;
        }

        RunDocument attempt = new RunDocument(
                null,
                request.userId(),
                request.date(),
                level.puzzleId(),
                level.revision(),
                RunDocument.Status.PLAYING,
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
        dailyStatsService.recordStart(request.date(), "tr");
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
