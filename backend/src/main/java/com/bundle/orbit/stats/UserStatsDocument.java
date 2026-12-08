package com.bundle.orbit.stats;

import org.springframework.data.annotation.Id;
import org.springframework.data.mongodb.core.mapping.Document;

import java.util.Map;

@Document(collection = "users")
public class UserStatsDocument {

    @Id
    private String id;

    private int played;
    private int solved;
    private int currentStreak;
    private int bestStreak;

    private String lastSolvedDate;
    private String lastPlayedDate;

    private Map<String, Integer> distribution = Map.of();

    protected UserStatsDocument() {
        // Spring Data MongoDB belgeleri okurken kullanır.
    }

    public UserStatsDocument(String userId) {
        this.id = userId;
    }

    public String id() {
        return id;
    }

    public String userId() {
        return id;
    }

    public int played() {
        return played;
    }

    public int solved() {
        return solved;
    }

    public int currentStreak() {
        return currentStreak;
    }

    public int bestStreak() {
        return bestStreak;
    }

    public String lastSolvedDate() {
        return lastSolvedDate;
    }

    public String lastPlayedDate() {
        return lastPlayedDate;
    }

    public Map<String, Integer> distribution() {
        return distribution;
    }
}
