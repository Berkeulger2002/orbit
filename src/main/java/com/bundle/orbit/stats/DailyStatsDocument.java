package com.bundle.orbit.stats;

import org.springframework.data.annotation.Id;
import org.springframework.data.mongodb.core.index.CompoundIndex;
import org.springframework.data.mongodb.core.mapping.Document;

import java.util.Map;

@Document(collection = "daily-stats")
@CompoundIndex(
        name = "date_lang_unique",
        def = "{'date': 1, 'langCode': 1}",
        unique = true
)
public class DailyStatsDocument {

    @Id
    private String id;

    private String date;
    private String langCode;

    private long started;
    private long finished;
    private long solved;
    private long solvedExtra;
    private long lost;

    private Map<String, Long> movesLeft = Map.of();

    protected DailyStatsDocument() {
        // Spring Data MongoDB belgeyi okurken bu kurucuyu kullanır.
    }

    public DailyStatsDocument(
            String id,
            String date,
            String langCode,
            long started,
            long finished,
            long solved,
            long solvedExtra,
            long lost,
            Map<String, Long> movesLeft
    ) {
        this.id = id;
        this.date = date;
        this.langCode = langCode;
        this.started = started;
        this.finished = finished;
        this.solved = solved;
        this.solvedExtra = solvedExtra;
        this.lost = lost;
        this.movesLeft = movesLeft == null ? Map.of() : movesLeft;
    }

    public String id() {
        return id;
    }

    public String date() {
        return date;
    }

    public String langCode() {
        return langCode;
    }

    public long started() {
        return started;
    }

    public long finished() {
        return finished;
    }

    public long solved() {
        return solved;
    }

    public long solvedExtra() {
        return solvedExtra;
    }

    public long lost() {
        return lost;
    }

    public Map<String, Long> movesLeft() {
        return movesLeft;
    }
}