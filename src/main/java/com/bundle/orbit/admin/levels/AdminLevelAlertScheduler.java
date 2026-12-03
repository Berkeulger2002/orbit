package com.bundle.orbit.admin.levels;

import com.bundle.orbit.config.GameTime;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.annotation.EnableScheduling;
import org.springframework.scheduling.annotation.Scheduled;

@Configuration
@EnableScheduling
public class AdminLevelAlertScheduler {

    private static final Logger LOGGER =
            LoggerFactory.getLogger(AdminLevelAlertScheduler.class);

    private final AdminLevelCalendarService calendarService;

    public AdminLevelAlertScheduler(AdminLevelCalendarService calendarService) {
        this.calendarService = calendarService;
    }

    @Scheduled(cron = "0 0 18 * * *", zone = GameTime.ZONE_NAME)
    public void checkUpcomingLevels() {
        AdminLevelCalendarService.AlertSummary alerts =
                calendarService.getAlerts("tr");

        if (alerts.tomorrowNotApproved()) {
            LOGGER.warn(
                    "Orbit: Yarın ({}) için onaylı bölüm yok.",
                    alerts.tomorrowDate()
            );
        }

        if (alerts.fewerThanSevenApproved()) {
            LOGGER.warn(
                    "Orbit: Önümüzdeki 7 günün {} günü onaylı. Onay gereken tarihler: {}",
                    alerts.approvedNextSevenDays(),
                    alerts.datesNeedingApproval()
            );
        }
    }
}
