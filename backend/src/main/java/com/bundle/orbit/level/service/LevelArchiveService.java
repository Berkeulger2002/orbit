package com.bundle.orbit.level.service;

import com.bundle.orbit.config.GameTime;
import com.bundle.orbit.auth.GuestAuthorizationService;
import com.bundle.orbit.level.persistence.LevelArchiveRepository;
import java.time.Clock;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.bson.Document;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;

@Service
public class LevelArchiveService {
    private final LevelArchiveRepository repository;
    private final GuestAuthorizationService authorization;
    private final Clock clock;

    public LevelArchiveService(LevelArchiveRepository repository,
            GuestAuthorizationService authorization) {
        this.repository = repository;
        this.authorization = authorization;
        this.clock = Clock.system(GameTime.ZONE);
    }

    public ArchiveResponse list(String bearer, String userId, String lang) {
        if (!"tr".equals(lang)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                    "Desteklenmeyen dil.");
        }
        authorization.requireSameUser(bearer, userId);

        String today = LocalDate.now(clock).toString();
        List<Document> levels = repository.publishedThrough(lang, today);
        Map<String, String> statusByDate = new HashMap<>();
        for (Document attempt : repository.firstRunsThrough(userId, today)) {
            Document result = attempt.get("result", Document.class);
            if (result != null) statusByDate.put(attempt.getString("date"),
                    String.valueOf(result.get("status")));
        }

        List<ArchiveDay> days = new ArrayList<>();
        for (Document level : levels) {
            Object number = level.get("puzzleId");
            if (!(number instanceof Number puzzleId)) continue;
            String date = level.getString("date");
            days.add(new ArchiveDay(date, puzzleId.intValue(),
                    statusByDate.getOrDefault(date, "NOT_STARTED")));
        }
        return new ArchiveResponse(today, days);
    }

    public record ArchiveDay(String date, int puzzleId, String status) {}
    public record ArchiveResponse(String today, List<ArchiveDay> days) {}
}
