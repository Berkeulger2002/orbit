package com.bundle.orbit.stats;

import org.springframework.data.annotation.Id;
import org.springframework.data.mongodb.core.index.Indexed;
import org.springframework.data.mongodb.core.mapping.Document;

import java.util.Map;

@Document(collection = "user-stats")
public class UserStatsDocument {

    @Id
    private String id;

    @Indexed(unique = true)
    private String userId;

    private long played;
    private long solved;
    private long currentStreak;
    private long bestStreak;

    private String lastSolvedDate;
    private String lastPlayedDate;

    private Map<String, Long> distribution = Map.of();

    protected UserStatsDocument() {
        // Spring Data MongoDB belgeleri okurken kullanır.
    }

    public UserStatsDocument(String userId) {
        this.userId = userId;
    }

    public String id() {
        return id;
    }

    public String userId() {
        return userId;
    }

    public long played() {
        return played;
    }

    public long solved() {
        return solved;
    }

    public long currentStreak() {
        return currentStreak;
    }

    public long bestStreak() {
        return bestStreak;
    }

    public String lastSolvedDate() {
        return lastSolvedDate;
    }

    public String lastPlayedDate() {
        return lastPlayedDate;
    }

    public Map<String, Long> distribution() {
        return distribution;
    }
}