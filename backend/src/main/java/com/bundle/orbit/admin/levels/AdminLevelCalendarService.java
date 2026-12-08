package com.bundle.orbit.admin.levels;

import com.bundle.orbit.config.GameTime;
import com.bundle.orbit.level.LevelDocument;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.query.Criteria;
import org.springframework.data.mongodb.core.query.Query;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;

@Service
public class AdminLevelCalendarService {

    private final MongoTemplate mongoTemplate;

    public AdminLevelCalendarService(MongoTemplate mongoTemplate) {
        this.mongoTemplate = mongoTemplate;
    }

    public List<CalendarDay> next30Days(String langCode) {
        LocalDate today = LocalDate.now(GameTime.ZONE);
        LocalDate lastDay = today.plusDays(29);

        Query query = new Query(
                Criteria.where("langCode").is(langCode)
                        .and("status").ne(LevelDocument.Status.RETIRED)
                        .and("date").gte(today.toString())
                        .lte(lastDay.toString())
        );

        List<LevelDocument> documents = mongoTemplate.find(query, LevelDocument.class);
        Map<String, LevelDocument> byDate = new HashMap<>();
        for (LevelDocument document : documents) {
            byDate.put(document.date(), document);
        }

        List<CalendarDay> days = new ArrayList<>();
        for (int offset = 0; offset < 30; offset++) {
            LocalDate date = today.plusDays(offset);
            LevelDocument level = byDate.get(date.toString());

            if (level == null) {
                days.add(new CalendarDay(date.toString(), State.MISSING, null, null));
                continue;
            }

            State state = switch (level.status()) {
                case DRAFT -> State.DRAFT;
                case APPROVED -> date.equals(today) ? State.LIVE : State.APPROVED;
                default -> throw new IllegalStateException(
                        "Bilinmeyen seviye durumu: " + level.status()
                );
            };

            days.add(new CalendarDay(
                    date.toString(),
                    state,
                    level.puzzleId(),
                    level.revision()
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
    ) {}

    public record AlertSummary(
            String tomorrowDate,
            boolean tomorrowNotApproved,
            int approvedNextSevenDays,
            boolean fewerThanSevenApproved,
            List<String> datesNeedingApproval
    ) {}
}