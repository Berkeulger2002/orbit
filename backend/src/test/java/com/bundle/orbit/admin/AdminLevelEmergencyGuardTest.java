package com.bundle.orbit.admin;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;

import com.bundle.orbit.admin.levels.AdminLevelPublicationService;
import com.bundle.orbit.admin.levels.AdminStandbyLevelRepository;
import com.bundle.orbit.admin.levels.AdminStandbyLevelService;
import com.bundle.orbit.admin.levels.PuzzleIdSequenceService;
import com.bundle.orbit.stats.daily.DailyStatsService;
import com.bundle.orbit.stats.user.UserStatsService;
import com.bundle.orbit.config.GameTime;
import com.bundle.orbit.level.LevelDocument;
import org.junit.jupiter.api.Test;
import org.springframework.data.mongodb.MongoTransactionManager;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.query.Query;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;

class AdminLevelEmergencyGuardTest {
    @Test
    void refusesEmergencyReplacementWhenNoLiveLevelExists() {
        MongoTemplate mongo = mock(MongoTemplate.class);
        AdminLevelPublicationService service = new AdminLevelPublicationService(
                mongo, mock(PuzzleIdSequenceService.class),
                mock(DailyStatsService.class), mock(UserStatsService.class),
                mock(AdminStandbyLevelRepository.class), mock(AdminStandbyLevelService.class),
                mock(MongoTransactionManager.class));

        ResponseStatusException error = assertThrows(ResponseStatusException.class,
                () -> service.publish(java.time.LocalDate.now(GameTime.ZONE)
                        .toString(), "tr", true, "admin-panel"));

        assertEquals(HttpStatus.CONFLICT, error.getStatusCode());
        verify(mongo, never()).remove(any(Query.class), eq("runs"));
    }

    @Test
    void refusesLiveReplacementEvenWhenEmergencyFlagIsFalse() {
        MongoTemplate mongo = mock(MongoTemplate.class);
        when(mongo.findOne(any(Query.class), eq(LevelDocument.class)))
                .thenReturn(mock(LevelDocument.class));
        AdminLevelPublicationService service = new AdminLevelPublicationService(
                mongo, mock(PuzzleIdSequenceService.class),
                mock(DailyStatsService.class), mock(UserStatsService.class),
                mock(AdminStandbyLevelRepository.class), mock(AdminStandbyLevelService.class),
                mock(MongoTransactionManager.class));

        ResponseStatusException error = assertThrows(ResponseStatusException.class,
                () -> service.publish(java.time.LocalDate.now(GameTime.ZONE).toString(),
                        "tr", false, "admin-panel"));

        assertEquals(HttpStatus.CONFLICT, error.getStatusCode());
        verify(mongo, never()).remove(any(Query.class), eq("runs"));
    }
}
