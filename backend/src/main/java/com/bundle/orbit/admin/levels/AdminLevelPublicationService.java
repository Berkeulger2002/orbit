package com.bundle.orbit.admin.levels;

import com.bundle.orbit.run.RunDocument;
import com.bundle.orbit.config.GameTime;
import com.bundle.orbit.config.MongoRetry;
import com.bundle.orbit.level.LevelDocument;
import com.bundle.orbit.level.LevelPayload;
import com.bundle.orbit.stats.daily.DailyStatsService;
import com.bundle.orbit.stats.user.UserStatsService;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.data.domain.Sort;
import org.springframework.data.mongodb.MongoTransactionManager;
import org.springframework.data.mongodb.core.FindAndModifyOptions;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.query.Criteria;
import org.springframework.data.mongodb.core.query.Query;
import org.springframework.data.mongodb.core.query.Update;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.server.ResponseStatusException;

@Service
public class AdminLevelPublicationService {

    private final MongoTemplate mongoTemplate;
    private final PuzzleIdSequenceService puzzleIdSequence;
    private final DailyStatsService dailyStatsService;
    private final UserStatsService userStatsService;
    private final AdminStandbyLevelRepository standbyRepository;
    private final AdminStandbyLevelService standbyService;
    private final TransactionTemplate transactionTemplate;

    public AdminLevelPublicationService(
            MongoTemplate mongoTemplate,
            PuzzleIdSequenceService puzzleIdSequence,
            DailyStatsService dailyStatsService,
            UserStatsService userStatsService,
            AdminStandbyLevelRepository standbyRepository,
            AdminStandbyLevelService standbyService,
            MongoTransactionManager transactionManager
    ) {
        this.mongoTemplate = mongoTemplate;
        this.puzzleIdSequence = puzzleIdSequence;
        this.dailyStatsService = dailyStatsService;
        this.userStatsService = userStatsService;
        this.standbyRepository = standbyRepository;
        this.standbyService = standbyService;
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

    public PublicationResult publishStandby(
            String date,
            boolean emergency,
            String standbyId
    ) {
        AdminLevelValidationHelper.requireNonBlank(standbyId, "Aday kimliği zorunludur.");
        AdminLevelValidationHelper.parseIsoDate(date);

        LevelDocument standby = standbyRepository.findUndated(standbyId);
        if (standby == null) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Aday bulunamadı.");
        }
        if (standby.status() == LevelDocument.Status.DRAFT) {
            standbyService.approve(standbyId);
        }
        return publish(
                date,
                standby.langCode(),
                emergency,
                AdminLevelValidationHelper.ADMIN_ACTOR,
                standbyId
        );
    }

    public PublicationResult publishCandidate(
            String date,
            boolean emergency,
            CreateStandbyRequest candidate
    ) {
        if (candidate == null) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Yayın adayı zorunludur.");
        }
        AdminLevelValidationHelper.parseIsoDate(date);
        AdminLevelValidationHelper.requireMatchingTargetDate(candidate.generation(), date);

        PublicationBoardValidator.validate(new LevelPayload(
                candidate.schemaVersion(), 1, date, candidate.langCode(), 1,
                candidate.templateId(), candidate.cols(), candidate.rows(),
                candidate.cells(), candidate.words(), candidate.solution(),
                candidate.start(), candidate.par(), candidate.budget()));

        LevelDocument draft = standbyService.create(candidate);
        standbyService.approve(draft.id());
        return publish(
                date,
                candidate.langCode(),
                emergency,
                AdminLevelValidationHelper.ADMIN_ACTOR,
                draft.id()
        );
    }

    public PublicationResult publish(
            String date,
            String langCode,
            boolean emergency,
            String approvedBy,
            String standbyId
    ) {
        AdminLevelValidationHelper.requireNonBlank(approvedBy, "Onaylayan admin kimliği zorunludur.");
        if (standbyId != null && standbyId.isBlank()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "standbyId boş olamaz.");
        }

        PublicationPlan plan = prepare(date, langCode, emergency, standbyId);

        // Sayaç transaction dışında çalışır. Yayın başarısız olursa
        // numarada boşluk kalabilir; aynı numara tekrar verilmez.
        int puzzleId = plan.previous() == null
                ? puzzleIdSequence.nextPuzzleId()
                : plan.previous().puzzleId();

        for (int attemptNumber = 0; attemptNumber < MongoRetry.MAX_ATTEMPTS; attemptNumber++) {
            try {
                PublicationResult result = transactionTemplate.execute(
                        status -> writeWithinTransaction(plan, approvedBy, puzzleId)
                );

                if (result == null) {
                    throw new IllegalStateException("Seviye yayımlama işlemi sonuç döndürmedi.");
                }

                return result;
            } catch (DuplicateKeyException exception) {
                throw new ResponseStatusException(
                        HttpStatus.CONFLICT,
                        "Bu gün veya seviye sürümü başka bir işlemde kaydedilmiş.",
                        exception
                );
            } catch (RuntimeException exception) {
                if (!MongoRetry.retryTransient(exception)) {
                    throw exception;
                }

                if (attemptNumber == MongoRetry.MAX_ATTEMPTS - 1) {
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

    private PublicationPlan prepare(
            String date,
            String langCode,
            boolean emergency,
            String standbyId
    ) {
        AdminLevelValidationHelper.requireNonBlank(langCode, "Dil kodu zorunludur.");

        LevelDocument previous = findCurrent(date, langCode);
        Action action = decide(date, previous != null);

        if (action == Action.REPLACE_LIVE_EMERGENCY && !emergency) {
            throw new ResponseStatusException(
                    HttpStatus.CONFLICT,
                    "Bugünün bölümünü değiştirmek için emergency=true gerekli."
            );
        }
        if (emergency && action != Action.REPLACE_LIVE_EMERGENCY) {
            throw new ResponseStatusException(
                    HttpStatus.CONFLICT,
                    "Acil değiştirme yalnızca bugünün yayımlanmış bölümüne uygulanabilir."
            );
        }

        String targetStandbyId = standbyId != null
                ? standbyId
                : findOldestApproved(langCode)
                .map(LevelDocument::id)
                .orElseThrow(() -> new ResponseStatusException(
                        HttpStatus.CONFLICT,
                        "Bu dil için onaylı yedek seviye bulunamadı."
                ));

        int nextRevision = previous == null ? 1 : previous.revision() + 1;
        return new PublicationPlan(date, langCode, action, targetStandbyId, previous, nextRevision);
    }

    private LevelDocument findCurrent(String date, String langCode) {
        Query query = new Query(Criteria.where("date").is(date)
                .and("langCode").is(langCode)
                .and("status").ne(LevelDocument.Status.RETIRED));
        return mongoTemplate.findOne(query, LevelDocument.class);
    }

    private Optional<LevelDocument> findOldestApproved(String langCode) {
        Query query = new Query(Criteria.where("langCode").is(langCode)
                .and("date").is(null)
                .and("status").is(LevelDocument.Status.APPROVED)
                .and("approvedAt").ne(null))
                .with(Sort.by(Sort.Direction.ASC, "createdAt"));
        return Optional.ofNullable(mongoTemplate.findOne(query, LevelDocument.class));
    }

    private Action decide(String date, boolean levelAlreadyExists) {
        LocalDate targetDate = AdminLevelValidationHelper.parseIsoDate(date);
        LocalDate today = LocalDate.now(GameTime.ZONE);
        if (targetDate.isBefore(today)) {
            throw new ResponseStatusException(
                    HttpStatus.CONFLICT,
                    "Geçmiş bir günün seviyesi değiştirilemez."
            );
        }
        if (!levelAlreadyExists) return Action.CREATE;
        if (targetDate.equals(today)) return Action.REPLACE_LIVE_EMERGENCY;
        return Action.REPLACE_FUTURE;
    }

    private PublicationResult writeWithinTransaction(
            PublicationPlan plan,
            String approvedBy,
            int puzzleId
    ) {
        LevelDocument current = findCurrent(plan.date(), plan.langCode());
        Action currentAction = decide(plan.date(), current != null);

        if (currentAction != plan.action() || !sameVersion(plan.previous(), current)) {
            throw new ResponseStatusException(
                    HttpStatus.CONFLICT,
                    "Seviye plan hazırlandıktan sonra değişmiş."
            );
        }

        Query standbyQuery = new Query(
                Criteria.where("_id").is(plan.standbyId())
                        .and("langCode").is(plan.langCode())
                        .and("date").is(null)
                        .and("status").is(LevelDocument.Status.APPROVED)
                        .and("approvedAt").ne(null)
        );

        LevelDocument standby = mongoTemplate.findOne(standbyQuery, LevelDocument.class);
        if (standby == null) {
            throw new ResponseStatusException(
                    HttpStatus.CONFLICT,
                    "Seçilen yedek seviye artık kullanılamıyor."
            );
        }

        Instant now = Instant.now();
        LevelPayload candidatePayload = new LevelPayload(
                standby.schemaVersion(),
                puzzleId,
                plan.date(),
                plan.langCode(),
                plan.nextRevision(),
                standby.templateId(),
                standby.cols(),
                standby.rows(),
                standby.cells(),
                standby.words(),
                standby.solution(),
                standby.start(),
                standby.par(),
                standby.budget()
        );

        AdminLevelValidationHelper.validateContract(candidatePayload);
        PublicationBoardValidator.validate(candidatePayload);

        List<String> actualWords = AdminStandbyLevelService.usedWords(
                standby.words(),
                standby.solution()
        );
        if (standby.usedWords() != null && !standby.usedWords().equals(actualWords)) {
            throw new ResponseStatusException(
                    HttpStatus.CONFLICT,
                    "Kaydedilmiş kelimeler tahta çözümüyle uyuşmuyor."
            );
        }

        Set<String> uniqueWords = Set.copyOf(actualWords);
        if (uniqueWords.size() != actualWords.size()
                || standbyRepository.countApprovedWords(plan.langCode(), uniqueWords)
                != uniqueWords.size()) {
            throw new ResponseStatusException(
                    HttpStatus.CONFLICT,
                    "Yayın için tahtadaki bütün kelimeler onaylı olmalı."
            );
        }

        rejectRecentlyPublishedWords(plan, uniqueWords);

        if (current != null) {
            long retired = mongoTemplate.updateFirst(
                    new Query(Criteria.where("_id").is(current.id())
                            .and("status").is(current.status())),
                    new Update().set("status", LevelDocument.Status.RETIRED),
                    LevelDocument.class
            ).getModifiedCount();
            if (retired != 1) {
                throw new ResponseStatusException(
                        HttpStatus.CONFLICT,
                        "Önceki bölüm başka bir işlemde değişmiş."
                );
            }
        }

        LevelDocument published = mongoTemplate.findAndModify(
                standbyQuery,
                new Update().set("date", plan.date())
                        .set("puzzleId", puzzleId)
                        .set("revision", plan.nextRevision())
                        .set("createdAt", now)
                        .set("approvedAt", now)
                        .set("approvedBy", approvedBy)
                        .set("usedWords", actualWords),
                FindAndModifyOptions.options().returnNew(true),
                LevelDocument.class
        );
        if (published == null) {
            throw new ResponseStatusException(
                    HttpStatus.CONFLICT,
                    "Yedek seviye başka bir işlemde kullanılmış."
            );
        }

        if (plan.action() == Action.REPLACE_LIVE_EMERGENCY) {
            supersedeOldRuns(plan, current);
        }

        return new PublicationResult(
                plan.date(),
                plan.langCode(),
                puzzleId,
                plan.nextRevision(),
                current != null
        );
    }

    private void rejectRecentlyPublishedWords(PublicationPlan plan, Set<String> words) {
        String since = LocalDate.parse(plan.date()).minusDays(59).toString();
        Query recent = Query.query(Criteria.where("langCode").is(plan.langCode())
                .and("date").gte(since).lt(plan.date())
                .and("status").in(LevelDocument.Status.APPROVED,
                        LevelDocument.Status.RETIRED));
        for (LevelDocument earlier : mongoTemplate.find(recent, LevelDocument.class)) {
            List<String> earlierWords = earlier.usedWords() != null
                    ? earlier.usedWords()
                    : AdminStandbyLevelService.usedWords(earlier.words(), earlier.solution());
            for (String word : earlierWords) {
                if (words.contains(word)) {
                    throw new ResponseStatusException(HttpStatus.CONFLICT,
                            "Bu kelime son 59 günde yayımlandı: " + word);
                }
            }
        }
    }

    private void supersedeOldRuns(PublicationPlan plan, LevelDocument previous) {
        Criteria version = Criteria.where("date").is(plan.date())
                .and("langCode").is(plan.langCode())
                .and("puzzleId").is(previous.puzzleId())
                .and("revision").is(previous.revision());

        Query countedResults = new Query(new Criteria().andOperator(
                version,
                Criteria.where("superseded").ne(true),
                Criteria.where("result.verified").is(true)
        ));
        List<String> affectedUsers = mongoTemplate.findDistinct(
                countedResults,
                "userId",
                RunDocument.class,
                String.class
        );

        mongoTemplate.updateMulti(
                new Query(version),
                new Update().set("superseded", true),
                RunDocument.class
        );
        dailyStatsService.resetDay(plan.date(), plan.langCode());
        for (String userId : affectedUsers) {
            userStatsService.rebuild(userId);
        }
    }

    private boolean sameVersion(LevelDocument planned, LevelDocument current) {
        if (planned == null || current == null) {
            return planned == null && current == null;
        }
        return Objects.equals(planned.id(), current.id())
                && planned.revision() == current.revision()
                && planned.status() == current.status();
    }

    private enum Action {
        CREATE,
        REPLACE_FUTURE,
        REPLACE_LIVE_EMERGENCY
    }

    private record PublicationPlan(
            String date,
            String langCode,
            Action action,
            String standbyId,
            LevelDocument previous,
            int nextRevision
    ) {}

    public record PublicationResult(
            String date,
            String langCode,
            int puzzleId,
            int revision,
            boolean replaced
    ) {}
}
