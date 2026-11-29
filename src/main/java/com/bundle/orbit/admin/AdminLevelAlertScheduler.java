package com.bundle.orbit.admin;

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

    private final AdminLevelAlertService alertService;

    public AdminLevelAlertScheduler(AdminLevelAlertService alertService) {
        this.alertService = alertService;
    }

    @Scheduled(cron = "0 0 18 * * *", zone = "Europe/Istanbul")
    public void checkUpcomingLevels() {
        AdminLevelAlertService.AlertSummary alerts =
                alertService.getAlerts("tr");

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