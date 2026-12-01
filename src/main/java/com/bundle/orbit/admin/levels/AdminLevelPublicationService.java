package com.bundle.orbit.admin.levels;

import com.bundle.orbit.attempt.AttemptDocument;
import com.bundle.orbit.level.service.LevelContractValidator;
import com.bundle.orbit.level.LevelDocument;
import com.bundle.orbit.level.LevelHistoryDocument;
import com.bundle.orbit.level.StandbyLevelDocument;
import com.bundle.orbit.stats.daily.DailyStatsService;
import com.bundle.orbit.stats.user.UserStatsService;
import com.mongodb.MongoException;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.dao.TransientDataAccessException;
import org.springframework.data.mongodb.MongoTransactionManager;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.query.Criteria;
import org.springframework.data.mongodb.core.query.Query;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.server.ResponseStatusException;

import java.time.Instant;
import java.util.HashSet;
import java.util.List;
import java.util.Objects;
import java.util.Set;

@Service
public class AdminLevelPublicationService {

    private static final int MAX_TRANSACTION_ATTEMPTS = 3;

    private final MongoTemplate mongoTemplate;
    private final AdminLevelPublicationPlanner planner;
    private final AdminLevelPublicationPolicy policy;
    private final PuzzleIdSequenceService puzzleIdSequence;
    private final DailyStatsService dailyStatsService;
    private final UserStatsService userStatsService;
    private final TransactionTemplate transactionTemplate;

    public AdminLevelPublicationService(
            MongoTemplate mongoTemplate,
            AdminLevelPublicationPlanner planner,
            AdminLevelPublicationPolicy policy,
            PuzzleIdSequenceService puzzleIdSequence,
            DailyStatsService dailyStatsService,
            UserStatsService userStatsService,
            MongoTransactionManager transactionManager
    ) {
        this.mongoTemplate = mongoTemplate;
        this.planner = planner;
        this.policy = policy;
        this.puzzleIdSequence = puzzleIdSequence;
        this.dailyStatsService = dailyStatsService;
        this.userStatsService = userStatsService;
        this.transactionTemplate = new TransactionTemplate(transactionManager);
    }

    public PublicationResult publish(
            String date,
            String langCode,
            boolean emergency,
            String approvedBy
    ) {
        return publish(date, langCode, emergency, approvedBy, null);
    }

    public PublicationResult publish(
            String date,
            String langCode,
            boolean emergency,
            String approvedBy,
            String standbyId
    ) {
        if (approvedBy == null || approvedBy.isBlank()) {
            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST,
                    "Onaylayan admin kimliği zorunludur."
            );
        }

        if (standbyId != null && standbyId.isBlank()) {
            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST,
                    "standbyId boş olamaz."
            );
        }

        AdminLevelPublicationPlanner.PublicationPlan plan =
                planner.prepare(date, langCode, emergency);

        // Sayaç transaction dışında çalışır. Yayın başarısız olursa
        // numarada boşluk kalabilir; aynı numara tekrar verilmez.
        int puzzleId = plan.previous() == null
                ? puzzleIdSequence.nextPuzzleId()
                : plan.previous().puzzleId();

        for (int attemptNumber = 0;
             attemptNumber < MAX_TRANSACTION_ATTEMPTS;
             attemptNumber++) {
            try {
                PublicationResult result = transactionTemplate.execute(
                        status -> writeWithinTransaction(
                                plan,
                                emergency,
                                approvedBy,
                                puzzleId,
                                standbyId
                        )
                );

                if (result == null) {
                    throw new IllegalStateException(
                            "Seviye yayımlama işlemi sonuç döndürmedi."
                    );
                }

                return result;
            } catch (DuplicateKeyException exception) {
                throw new ResponseStatusException(
                        HttpStatus.CONFLICT,
                        "Bu gün veya seviye sürümü başka bir işlemde kaydedilmiş.",
                        exception
                );
            } catch (RuntimeException exception) {
                if (!isRetryable(exception)) {
                    throw exception;
                }

                if (attemptNumber == MAX_TRANSACTION_ATTEMPTS - 1) {
                    throw new ResponseStatusException(
                            HttpStatus.CONFLICT,
                            "Eşzamanlı işlem nedeniyle bölüm yayımlanamadı; yeniden deneyin.",
                            exception
                    );
                }
            }
        }

        throw new IllegalStateException("Seviye yayımlama işlemi tamamlanamadı.");
    }

    private PublicationResult writeWithinTransaction(
            AdminLevelPublicationPlanner.PublicationPlan plan,
            boolean emergency,
            String approvedBy,
            int puzzleId,
            String standbyId
    ) {
        Query dayQuery = new Query(
                Criteria.where("date").is(plan.date())
                        .and("langCode").is(plan.langCode())
        );

        LevelDocument current = mongoTemplate.findOne(
                dayQuery,
                LevelDocument.class
        );

        AdminLevelPublicationPolicy.Action currentAction =
                policy.decide(plan.date(), current != null, emergency);

        if (currentAction != plan.action()
                || !sameVersion(plan.previous(), current)) {
            throw new ResponseStatusException(
                    HttpStatus.CONFLICT,
                    "Seviye plan hazırlandıktan sonra değişmiş."
            );
        }

        if (currentAction
                == AdminLevelPublicationPolicy.Action.REPLACE_LIVE_EMERGENCY
                && current.status() != LevelDocument.Status.APPROVED) {
            throw new ResponseStatusException(
                    HttpStatus.CONFLICT,
                    "Yayında olmayan bölüm acil değiştirilemez."
            );
        }

        Query standbyQuery = new Query(
                Criteria.where("_id").is(
                                standbyId == null
                                        ? plan.standby().id()
                                        : standbyId
                        )
                        .and("langCode").is(plan.langCode())
                        .and("approvedAt").ne(null)
        );

        StandbyLevelDocument standby = mongoTemplate.findOne(
                standbyQuery,
                StandbyLevelDocument.class
        );

        if (standby == null) {
            throw new ResponseStatusException(
                    HttpStatus.CONFLICT,
                    "Seçilen yedek seviye artık kullanılamıyor."
            );
        }

        Instant now = Instant.now();

        LevelDocument nextLevel = new LevelDocument(
                current == null ? null : current.id(),
                plan.date(),
                plan.langCode(),
                puzzleId,
                plan.nextRevision(),
                standby.schemaVersion(),
                standby.templateId(),
                standby.cols(),
                standby.rows(),
                standby.cells(),
                standby.words(),
                standby.solution(),
                standby.start(),
                standby.par(),
                standby.budget(),
                standby.difficulty(),
                standby.wordListVersion(),
                standby.seed(),
                LevelDocument.Status.APPROVED,
                now,
                now,
                approvedBy
        );

        LevelContractValidator.validate(nextLevel.payload());

        long removed = mongoTemplate.remove(
                standbyQuery,
                StandbyLevelDocument.class
        ).getDeletedCount();

        if (removed != 1) {
            throw new ResponseStatusException(
                    HttpStatus.CONFLICT,
                    "Yedek seviye başka bir işlemde kullanılmış."
            );
        }

        if (current == null) {
            mongoTemplate.insert(nextLevel);
        } else {
            mongoTemplate.insert(new LevelHistoryDocument(
                    null,
                    current.date(),
                    current.langCode(),
                    current.revision(),
                    current.payload(),
                    now
            ));

            mongoTemplate.save(nextLevel);
        }

        if (currentAction
                == AdminLevelPublicationPolicy.Action.REPLACE_LIVE_EMERGENCY) {
            resetLiveDay(plan.date(), plan.langCode());
        }

        return new PublicationResult(
                plan.date(),
                plan.langCode(),
                puzzleId,
                plan.nextRevision(),
                current != null
        );
    }

    private void resetLiveDay(String date, String langCode) {
        Query attemptsForDay = new Query(Criteria.where("date").is(date)
                .and("retryNumber").is(0));

        List<AttemptDocument> attempts = mongoTemplate.find(
                attemptsForDay,
                AttemptDocument.class
        );

        Set<String> affectedUsers = new HashSet<>();

        for (AttemptDocument attempt : attempts) {
            if (Boolean.TRUE.equals(attempt.verified())) {
                affectedUsers.add(attempt.userId());
            }
        }

        // Yayın değişimiyle aynı transaction içinde eski sürümün
        // denemelerini ve sayaçlarını temizle.
        mongoTemplate.remove(new Query(Criteria.where("date").is(date)),
                "player-runs");
        dailyStatsService.resetDay(date, langCode);

        for (String userId : affectedUsers) {
            userStatsService.rebuild(userId);
        }
    }

    private boolean isRetryable(RuntimeException exception) {
        if (exception instanceof TransientDataAccessException) {
            return true;
        }

        Throwable cause = exception;

        while (cause != null) {
            if (cause instanceof MongoException mongoException
                    && (mongoException.hasErrorLabel("TransientTransactionError")
                    || mongoException.hasErrorLabel("UnknownTransactionCommitResult"))) {
                return true;
            }

            cause = cause.getCause();
        }

        return false;
    }

    private boolean sameVersion(
            LevelDocument planned,
            LevelDocument current
    ) {
        if (planned == null || current == null) {
            return planned == null && current == null;
        }

        return Objects.equals(planned.id(), current.id())
                && planned.revision() == current.revision()
                && planned.status() == current.status();
    }

    public record PublicationResult(
            String date,
            String langCode,
            int puzzleId,
            int revision,
            boolean replaced
    ) {
    }
}
