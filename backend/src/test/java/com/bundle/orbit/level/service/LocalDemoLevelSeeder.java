package com.bundle.orbit.level.service;

import com.bundle.orbit.config.GameTime;
import com.bundle.orbit.admin.levels.PuzzleIdSequenceService;
import java.time.Instant;
import java.time.ZoneId;
import java.util.List;

import org.springframework.context.annotation.Profile;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.query.Criteria;
import org.springframework.data.mongodb.core.query.Query;
import org.springframework.stereotype.Component;

import com.bundle.orbit.level.LevelDocument;
import com.bundle.orbit.level.persistence.LevelRepository;

import com.bundle.orbit.level.LevelPayload;

@Component
@Profile("local")
public class LocalDemoLevelSeeder implements org.springframework.boot.CommandLineRunner {

    private static final ZoneId GAME_ZONE = GameTime.ZONE;

    private final LevelRepository repository;
    private final MongoTemplate mongoTemplate;
    private final PuzzleIdSequenceService puzzleIdSequence;

    public LocalDemoLevelSeeder(
            LevelRepository repository,
            MongoTemplate mongoTemplate,
            PuzzleIdSequenceService puzzleIdSequence
    ) {
        this.repository = repository;
        this.mongoTemplate = mongoTemplate;
        this.puzzleIdSequence = puzzleIdSequence;
    }

    @Override
    public void run(String... args) {
        Instant now = Instant.now();
        String date = now.atZone(GAME_ZONE).toLocalDate().toString();

        Query existingLevel = Query.query(
                Criteria.where("date").is(date)
                        .and("langCode").is("tr")
        );

        if (mongoTemplate.exists(existingLevel, LevelDocument.class)) {
            return;
        }

        int puzzleId = puzzleIdSequence.nextPuzzleId();

        LevelPayload demo = new LevelPayload(
                1,
                puzzleId,
                date,
                "tr",
                1,
                "plus",
                4,
                4,
                List.of(
                        new LevelPayload.Cell(0, 1, 0),
                        new LevelPayload.Cell(1, 0, 1),
                        new LevelPayload.Cell(2, 1, 1),
                        new LevelPayload.Cell(3, 2, 1),
                        new LevelPayload.Cell(4, 3, 1),
                        new LevelPayload.Cell(5, 1, 2),
                        new LevelPayload.Cell(6, 1, 3)
                ),
                List.of(
                        new LevelPayload.Word(
                                0,
                                LevelPayload.Direction.V,
                                List.of(0, 2, 5, 6)
                        ),
                        new LevelPayload.Word(
                                1,
                                LevelPayload.Direction.H,
                                List.of(1, 2, 3, 4)
                        )
                ),
                List.of("M", "K", "A", "L", "E", "S", "A"),
                List.of("A", "E", "A", "S", "K", "L", "M"),
                3,
                8
        );

        LevelContractValidator.validate(demo);

        LevelDocument document = new LevelDocument(
                null,
                demo.date(),
                demo.langCode(),
                demo.puzzleId(),
                demo.revision(),
                demo.schemaVersion(),
                demo.templateId(),
                demo.cols(),
                demo.rows(),
                demo.cells(),
                demo.words(),
                demo.solution(),
                demo.start(),
                demo.par(),
                demo.budget(),
                null,
                "local-demo",
                null,
                LevelDocument.Status.APPROVED,
                now,
                now,
                "local-demo"
        );

        repository.insert(document);
    }
}