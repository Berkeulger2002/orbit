package com.bundle.orbit.level;

import com.bundle.orbit.auth.GuestAuthorizationService;
import com.bundle.orbit.level.persistence.LevelArchiveRepository;
import com.bundle.orbit.level.service.LevelArchiveService;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.List;
import org.bson.Document;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class LevelArchiveServiceTest {
    @Test
    void completedPastDayRemainsInArchive() {
        LevelArchiveRepository repository = mock(LevelArchiveRepository.class);
        GuestAuthorizationService authorization = mock(GuestAuthorizationService.class);
        String today = LocalDate.now(ZoneId.of("Europe/Istanbul")).toString();
        String date = LocalDate.parse(today).minusDays(1).toString();
        when(repository.publishedThrough("tr", today))
                .thenReturn(List.of(new Document("date", date)
                        .append("puzzleId", 17)));
        when(repository.firstRunsThrough("player-1", today))
                .thenReturn(List.of(new Document("date", date)
                        .append("result", new Document("status", "SOLVED"))));

        var response = new LevelArchiveService(repository, authorization)
                .list("Bearer token", "player-1", "tr");

        assertEquals(List.of(new LevelArchiveService.ArchiveDay(
                date, 17, "SOLVED")), response.days());
        verify(authorization).requireSameUser("Bearer token", "player-1");
    }
}
