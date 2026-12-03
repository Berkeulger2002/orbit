package com.bundle.orbit.admin.levels;

import com.bundle.orbit.config.GameTime;
import com.bundle.orbit.level.LevelDocument;
import org.springframework.data.mongodb.MongoTransactionManager;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.query.Criteria;
import org.springframework.data.mongodb.core.query.Query;
import org.springframework.data.mongodb.core.query.Update;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.server.ResponseStatusException;

import java.time.LocalDate;
import java.time.ZoneId;
import java.time.format.DateTimeParseException;

@Service
public class AdminLevelWithdrawalService {

    private static final ZoneId GAME_ZONE =
            GameTime.ZONE;

    private final MongoTemplate mongoTemplate;
    private final TransactionTemplate transactionTemplate;

    public AdminLevelWithdrawalService(
            MongoTemplate mongoTemplate,
            MongoTransactionManager transactionManager
    ) {
        this.mongoTemplate = mongoTemplate;
        this.transactionTemplate = new TransactionTemplate(
                transactionManager
        );
    }

    public WithdrawalResult withdraw(String date, String langCode) {
        LocalDate targetDate = validate(date, langCode);

        WithdrawalResult result = transactionTemplate.execute(
                status -> withdrawWithinTransaction(
                        date,
                        langCode,
                        targetDate
                )
        );

        if (result == null) {
            throw new IllegalStateException(
                    "Bölüm geri çekme işlemi sonuç döndürmedi."
            );
        }

        return result;
    }

    private WithdrawalResult withdrawWithinTransaction(
            String date,
            String langCode,
            LocalDate targetDate
    ) {
        requireFutureDate(targetDate);

        Query dayQuery = new Query(
                Criteria.where("date").is(date)
                        .and("langCode").is(langCode)
                        .and("status").is(LevelDocument.Status.APPROVED)
        );

        LevelDocument current = mongoTemplate.findOne(
                dayQuery,
                LevelDocument.class
        );

        if (current == null) {
            throw new ResponseStatusException(
                    HttpStatus.NOT_FOUND,
                    "Bu gün için yayımlanmış bölüm bulunamadı."
            );
        }

        if (current.status() != LevelDocument.Status.APPROVED) {
            throw new ResponseStatusException(
                    HttpStatus.CONFLICT,
                    "Bu bölüm zaten yayından çekilmiş."
            );
        }

        Query activeVersion = new Query(
                Criteria.where("_id").is(current.id())
                        .and("date").is(date)
                        .and("langCode").is(langCode)
                        .and("revision").is(current.revision())
                        .and("status").is(
                                LevelDocument.Status.APPROVED
                        )
        );

        long changed = mongoTemplate.updateFirst(
                activeVersion,
                new Update().set(
                        "status",
                        LevelDocument.Status.DRAFT
                ),
                LevelDocument.class
        ).getModifiedCount();

        if (changed != 1) {
            throw new ResponseStatusException(
                    HttpStatus.CONFLICT,
                    "Bölüm başka bir işlemde değişmiş."
            );
        }

        // İşlem sırasında İstanbul'da gün değiştiyse
        // transaction geri alınır.
        requireFutureDate(targetDate);

        return new WithdrawalResult(
                date,
                langCode,
                current.puzzleId(),
                current.revision()
        );
    }

    private LocalDate validate(String date, String langCode) {
        if (date == null || date.isBlank()
                || langCode == null || langCode.isBlank()) {
            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST,
                    "date ve langCode zorunludur."
            );
        }

        try {
            LocalDate targetDate = LocalDate.parse(date);

            if (!targetDate.toString().equals(date)) {
                throw new DateTimeParseException(
                        "Geçersiz tarih biçimi.",
                        date,
                        0
                );
            }

            requireFutureDate(targetDate);
            return targetDate;
        } catch (DateTimeParseException exception) {
            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST,
                    "date YYYY-MM-DD biçiminde olmalıdır."
            );
        }
    }

    private void requireFutureDate(LocalDate targetDate) {
        if (!targetDate.isAfter(LocalDate.now(GAME_ZONE))) {
            throw new ResponseStatusException(
                    HttpStatus.CONFLICT,
                    "Yalnızca gelecek günün bölümü geri çekilebilir."
            );
        }
    }

    public record WithdrawalResult(
            String date,
            String langCode,
            int puzzleId,
            int revision
    ) {
    }
}
