package com.bundle.orbit.admin.reports;

import com.bundle.orbit.level.LevelDocument;
import com.bundle.orbit.level.LevelPayload;
import java.util.List;
import org.springframework.data.domain.Sort;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.query.Criteria;
import org.springframework.data.mongodb.core.query.Query;
import org.springframework.stereotype.Service;

@Service
public class AdminOverviewService {
    private final MongoTemplate mongo;

    public AdminOverviewService(MongoTemplate mongo) {
        this.mongo = mongo;
    }

    public List<OverviewDayResponse> days(String lang) {
        Query query = Query.query(Criteria.where("langCode").is(lang)
                        .and("date").ne(null)
                        .and("status").ne(LevelDocument.Status.RETIRED))
                .with(Sort.by(Sort.Direction.DESC, "date"));

        return mongo.find(query, LevelDocument.class).stream()
                .map(level -> new OverviewDayResponse(
                        level.date(),
                        level.puzzleId(),
                        level.revision(),
                        level.status(),
                        level.templateId(),
                        level.cols(),
                        level.rows(),
                        level.cells(),
                        level.words(),
                        level.solution(),
                        level.start(),
                        level.par(),
                        level.budget()
                ))
                .toList();
    }

    public record OverviewDayResponse(
            String date,
            int puzzleId,
            int revision,
            LevelDocument.Status status,
            String templateId,
            int cols,
            int rows,
            List<LevelPayload.Cell> cells,
            List<LevelPayload.Word> words,
            List<String> solution,
            List<String> start,
            int par,
            int budget
    ) {}
}