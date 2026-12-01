package com.bundle.orbit.feedback;

import org.springframework.dao.DuplicateKeyException;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.query.Criteria;
import org.springframework.data.mongodb.core.query.Query;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;

import java.time.Instant;
import java.time.LocalDate;
import java.time.format.DateTimeParseException;

@Service
public class PlayerFeedbackService {

    private static final int MAX_MESSAGE_LENGTH = 500;

    private final MongoTemplate mongoTemplate;

    public PlayerFeedbackService(MongoTemplate mongoTemplate) {
        this.mongoTemplate = mongoTemplate;
    }

    public PlayerFeedbackDocument submit(
            String userId,
            String date,
            int puzzleId,
            String message
    ) {
        if (userId == null || userId.isBlank() || userId.length() > 128) {
            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST,
                    "Geçerli bir userId gereklidir."
            );
        }

        if (date == null) {
            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST,
                    "date gereklidir."
            );
        }

        try {
            LocalDate.parse(date);
        } catch (DateTimeParseException exception) {
            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST,
                    "date YYYY-MM-DD biçiminde olmalıdır."
            );
        }

        if (puzzleId < 1) {
            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST,
                    "Geçerli bir puzzleId gereklidir."
            );
        }

        if (message == null || message.isBlank()) {
            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST,
                    "Yorum boş olamaz."
            );
        }

        String cleanMessage = message.strip();

        if (cleanMessage.codePointCount(0, cleanMessage.length())
                > MAX_MESSAGE_LENGTH) {
            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST,
                    "Yorum en fazla 500 karakter olabilir."
            );
        }

        Query attemptQuery = Query.query(
                Criteria.where("userId").is(userId)
                        .and("date").is(date)
                        .and("puzzleId").is(puzzleId)
                        .and("retryNumber").is(0)
                        .and("result.status").in(
                                "SOLVED",
                                "SOLVED_EXTRA",
                                "LOST"
                        )
        );

        if (!mongoTemplate.exists(attemptQuery, "player-runs")) {
            throw new ResponseStatusException(
                    HttpStatus.CONFLICT,
                    "Bu oyun için tamamlanmış bir oyuncu kaydı bulunamadı."
            );
        }

        String feedbackId = "feedback:" + userId + ":" + date;

        PlayerFeedbackDocument feedback = new PlayerFeedbackDocument(
                feedbackId,
                userId,
                date,
                puzzleId,
                "tr",
                cleanMessage,
                PlayerFeedbackDocument.Status.NEW,
                Instant.now(),
                null,
                null
        );

        try {
            return mongoTemplate.insert(feedback);
        } catch (DuplicateKeyException exception) {
            throw new ResponseStatusException(
                    HttpStatus.CONFLICT,
                    "Bu oyun için zaten yorum gönderilmiş."
            );
        }
    }
}
