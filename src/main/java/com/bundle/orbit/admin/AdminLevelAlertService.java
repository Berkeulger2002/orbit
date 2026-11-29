package com.bundle.orbit.admin;

import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;

import java.util.ArrayList;
import java.util.List;

@Service
public class AdminLevelAlertService {

    private final AdminLevelCalendarService calendarService;

    public AdminLevelAlertService(
            AdminLevelCalendarService calendarService
    ) {
        this.calendarService = calendarService;
    }

    public AlertSummary getAlerts(String langCode) {
        if (!"tr".equals(langCode)) {
            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST,
                    "Şu anda yalnızca tr dili destekleniyor."
            );
        }

        // Takvimin ilk günü bugün; sonraki yedi gün yarından başlar.
        List<AdminLevelCalendarService.CalendarDay> calendar =
                calendarService.next30Days(langCode);

        AdminLevelCalendarService.CalendarDay tomorrow = calendar.get(1);
        List<String> datesNeedingApproval = new ArrayList<>();
        int approvedNextSevenDays = 0;

        for (int index = 1; index <= 7; index++) {
            AdminLevelCalendarService.CalendarDay day = calendar.get(index);

            if (day.state() == AdminLevelCalendarService.State.APPROVED) {
                approvedNextSevenDays++;
            } else {
                datesNeedingApproval.add(day.date());
            }
        }

        return new AlertSummary(
                tomorrow.date(),
                tomorrow.state() != AdminLevelCalendarService.State.APPROVED,
                approvedNextSevenDays,
                approvedNextSevenDays < 7,
                datesNeedingApproval
        );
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