package com.bundle.orbit.admin;

import com.bundle.orbit.level.LevelDocument;
import com.bundle.orbit.level.StandbyLevelDocument;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.query.Criteria;
import org.springframework.data.mongodb.core.query.Query;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;

@Service
public class AdminLevelPublicationPlanner {

    private final MongoTemplate mongoTemplate;
    private final StandbyLevelPicker standbyLevelPicker;
    private final AdminLevelPublicationPolicy publicationPolicy;

    public AdminLevelPublicationPlanner(
            MongoTemplate mongoTemplate,
            StandbyLevelPicker standbyLevelPicker,
            AdminLevelPublicationPolicy publicationPolicy
    ) {
        this.mongoTemplate = mongoTemplate;
        this.standbyLevelPicker = standbyLevelPicker;
        this.publicationPolicy = publicationPolicy;
    }

    public PublicationPlan prepare(
            String date,
            String langCode,
            boolean emergency
    ) {
        if (langCode == null || langCode.isBlank()) {
            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST,
                    "Dil kodu zorunludur."
            );
        }

        Query query = new Query(
                Criteria.where("date").is(date)
                        .and("langCode").is(langCode)
        );

        LevelDocument previous = mongoTemplate.findOne(
                query,
                LevelDocument.class
        );

        AdminLevelPublicationPolicy.Action action =
                publicationPolicy.decide(date, previous != null, emergency);

        StandbyLevelDocument standby = standbyLevelPicker
                .findOldestApproved(langCode)
                .orElseThrow(() -> new ResponseStatusException(
                        HttpStatus.CONFLICT,
                        "Bu dil için onaylı yedek seviye bulunamadı."
                ));

        int nextRevision = previous == null
                ? 1
                : previous.revision() + 1;

        return new PublicationPlan(
                date,
                langCode,
                action,
                standby,
                previous,
                nextRevision
        );
    }

    public record PublicationPlan(
            String date,
            String langCode,
            AdminLevelPublicationPolicy.Action action,
            StandbyLevelDocument standby,
            LevelDocument previous,
            int nextRevision
    ) {
    }
}