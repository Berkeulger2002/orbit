package com.bundle.orbit.admin.reports;

import com.bundle.orbit.level.LevelDocument;
import com.bundle.orbit.level.LevelPayload;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.springframework.stereotype.Service;

@Service
public class AdminOverviewService {
    private final AdminOverviewRepository repository;

    public AdminOverviewService(AdminOverviewRepository repository) {
        this.repository = repository;
    }

    public List<Map<String, Object>> days(String lang) {
        List<Map<String, Object>> days = new ArrayList<>();

        for (LevelDocument level : repository.activeDays(lang)) {
            LevelPayload board = level.payload();
            Map<String, Object> row = new LinkedHashMap<>();
            row.put("date", level.date());
            row.put("puzzleId", level.puzzleId());
            row.put("revision", level.revision());
            row.put("status", level.status());
            row.put("templateId", board.templateId());
            row.put("cols", board.cols());
            row.put("rows", board.rows());
            row.put("cells", board.cells());
            row.put("words", board.words());
            row.put("solution", board.solution());
            row.put("start", board.start());
            row.put("par", board.par());
            row.put("budget", board.budget());
            days.add(row);
        }

        return days;
    }
}
