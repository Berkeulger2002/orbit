package com.bundle.orbit.admin.levels;

import com.bundle.orbit.config.GameTime;
import org.bson.Document;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.query.Criteria;
import org.springframework.data.mongodb.core.query.Query;
import org.springframework.stereotype.Service;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;

import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

@Service
public class AdminLevelCalendarService {

    private static final ZoneId ISTANBUL = GameTime.ZONE;

    private final MongoTemplate mongoTemplate;

    public AdminLevelCalendarService(MongoTemplate mongoTemplate) {
        this.mongoTemplate = mongoTemplate;
    }

    public List<CalendarDay> next30Days(String langCode) {
        LocalDate today = LocalDate.now(ISTANBUL);
        LocalDate lastDay = today.plusDays(29);

        Query query = new Query(
                Criteria.where("langCode").is(langCode)
                        .and("status").ne("RETIRED")
                        .and("date").gte(today.toString())
                        .lte(lastDay.toString())
        );

        List<Document> documents = mongoTemplate.find(
                query,
                Document.class,
                "levels"
        );

        Map<String, Document> byDate = new HashMap<>();
        for (Document document : documents) {
            byDate.put(document.getString("date"), document);
        }

        List<CalendarDay> days = new ArrayList<>();

        for (int offset = 0; offset < 30; offset++) {
            LocalDate date = today.plusDays(offset);
            Document level = byDate.get(date.toString());

            if (level == null) {
                days.add(new CalendarDay(date.toString(), State.MISSING, null, null));
                continue;
            }

            String status = level.getString("status");
            State state;

            if ("DRAFT".equals(status)) {
                state = State.DRAFT;
            } else if ("APPROVED".equals(status)) {
                state = date.equals(today) ? State.LIVE : State.APPROVED;
            } else {
                throw new IllegalStateException(
                        "Bilinmeyen seviye durumu: " + status
                );
            }

            days.add(new CalendarDay(
                    date.toString(),
                    state,
                    number(level, "puzzleId"),
                    number(level, "revision")
            ));
        }

        return days;
    }

    public AlertSummary getAlerts(String langCode) {
        if (!"tr".equals(langCode)) {
            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST,
                    "Şu anda yalnızca tr dili destekleniyor."
            );
        }

        // Takvimin ilk günü bugün; sonraki yedi gün yarından başlar.
        List<CalendarDay> calendar = next30Days(langCode);
        CalendarDay tomorrow = calendar.get(1);
        List<String> datesNeedingApproval = new ArrayList<>();
        int approvedNextSevenDays = 0;

        for (int index = 1; index <= 7; index++) {
            CalendarDay day = calendar.get(index);

            if (day.state() == State.APPROVED) {
                approvedNextSevenDays++;
            } else {
                datesNeedingApproval.add(day.date());
            }
        }

        return new AlertSummary(
                tomorrow.date(),
                tomorrow.state() != State.APPROVED,
                approvedNextSevenDays,
                approvedNextSevenDays < 7,
                datesNeedingApproval
        );
    }

    private Integer number(Document document, String field) {
        Object value = document.get(field);

        if (value == null && document.get("payload") instanceof Document payload) {
            value = payload.get(field);
        }

        return value instanceof Number number ? number.intValue() : null;
    }

    public enum State {
        MISSING,
        DRAFT,
        APPROVED,
        LIVE
    }

    public record CalendarDay(
            String date,
            State state,
            Integer puzzleId,
            Integer revision
    ) {
    }

    public record AlertSummary(
            String tomorrowDate,
            boolean tomorrowNotApproved,
            int approvedNextSevenDays,
            boolean fewerThanSevenApproved,
            List<String> datesNeedingApproval
    ) {
    }
}
