package com.bundle.orbit.stats.reconciliation;

import com.bundle.orbit.config.GameTime;
import org.springframework.boot.CommandLineRunner;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Component;

import java.time.LocalDate;
import java.time.ZoneId;

@Component
@Profile("local")
public class LocalStatsReconciliationRunner implements CommandLineRunner {

    private static final ZoneId GAME_ZONE =
            GameTime.ZONE;

    private final StatsReconciliationService reconciliationService;

    public LocalStatsReconciliationRunner(
            StatsReconciliationService reconciliationService
    ) {
        this.reconciliationService = reconciliationService;
    }

    @Override
    public void run(String... args) {
        LocalDate today = LocalDate.now(GAME_ZONE);

        reconciliationService.reconcileDay(
                today.minusDays(1).toString()
        );

        reconciliationService.reconcileDay(
                today.toString()
        );
    }
}