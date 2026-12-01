package com.bundle.orbit.admin.levels;

import com.bundle.orbit.level.service.LevelContractValidator;
import com.bundle.orbit.level.LevelDocument;
import com.bundle.orbit.level.LevelPayload;
import com.bundle.orbit.level.StandbyLevelDocument;
import com.bundle.orbit.level.persistence.StandbyLevelRepository;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.mongodb.core.FindAndModifyOptions;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.query.Criteria;
import org.springframework.data.mongodb.core.query.Query;
import org.springframework.data.mongodb.core.query.Update;
import org.springframework.http.CacheControl;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.List;

@RestController
@RequestMapping("/api/admin/levels")
public class AdminStandbyLevelController {

    private static final ZoneId GAME_ZONE = ZoneId.of("Europe/Istanbul");

    private final StandbyLevelRepository standbyLevelRepository;
    private final MongoTemplate mongoTemplate;

    public AdminStandbyLevelController(
            StandbyLevelRepository standbyLevelRepository,
            MongoTemplate mongoTemplate
    ) {
        this.standbyLevelRepository = standbyLevelRepository;
        this.mongoTemplate = mongoTemplate;
    }

    @GetMapping("/standby")
    public ResponseEntity<StandbyPageResponse> list(
            @RequestParam(defaultValue = "tr") String lang,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size
    ) {
        if (lang.isBlank()) {
            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST,
                    "lang boş olamaz."
            );
        }

        if (page < 0 || size < 1 || size > 100) {
            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST,
                    "page en az 0; size 1 ile 100 arasında olmalıdır."
            );
        }

        var result = standbyLevelRepository
                .findByLangCodeOrderByCreatedAtAsc(
                        lang,
                        PageRequest.of(page, size)
                );

        var response = new StandbyPageResponse(
                result.getContent(),
                page,
                size,
                result.getTotalElements(),
                result.getTotalPages()
        );

        return ResponseEntity.ok()
                .cacheControl(CacheControl.noStore())
                .body(response);
    }

    @PostMapping("/standby")
    public ResponseEntity<StandbyLevelDocument> create(
            @RequestBody CreateStandbyRequest request
    ) {
        if (request == null) {
            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST,
                    "Bölüm verisi zorunludur."
            );
        }

        StandbyLevelDocument candidate = new StandbyLevelDocument(
                null,
                request.langCode(),
                request.schemaVersion(),
                request.templateId(),
                request.cols(),
                request.rows(),
                request.cells(),
                request.words(),
                request.solution(),
                request.start(),
                request.par(),
                request.budget(),
                request.difficulty(),
                request.wordListVersion(),
                request.seed(),
                Instant.now(),
                null,
                null
        );

        validate(candidate);

        StandbyLevelDocument saved = mongoTemplate.insert(candidate);

        return ResponseEntity.status(HttpStatus.CREATED)
                .cacheControl(CacheControl.noStore())
                .body(saved);
    }

    @PostMapping("/standby/{id}/approve")
    public ResponseEntity<StandbyLevelDocument> approve(
            @PathVariable String id
    ) {
        StandbyLevelDocument candidate =
                mongoTemplate.findById(id, StandbyLevelDocument.class);

        if (candidate == null) {
            throw new ResponseStatusException(
                    HttpStatus.NOT_FOUND,
                    "Yedek bölüm bulunamadı."
            );
        }

        if (candidate.approvedAt() != null) {
            throw new ResponseStatusException(
                    HttpStatus.CONFLICT,
                    "Yedek bölüm zaten onaylanmış."
            );
        }

        validate(candidate);

        Query query = Query.query(
                Criteria.where("_id").is(id)
                        .and("approvedAt").is(null)
        );

        Update update = new Update()
                .set("approvedAt", Instant.now())
                .set("approvedBy", "admin-panel");

        StandbyLevelDocument approved = mongoTemplate.findAndModify(
                query,
                update,
                FindAndModifyOptions.options().returnNew(true),
                StandbyLevelDocument.class
        );

        if (approved == null) {
            throw new ResponseStatusException(
                    HttpStatus.CONFLICT,
                    "Yedek bölümün durumu değişmiş."
            );
        }

        return ResponseEntity.ok()
                .cacheControl(CacheControl.noStore())
                .body(approved);
    }

    @DeleteMapping("/standby/{id}")
    public ResponseEntity<Void> delete(@PathVariable String id) {
        StandbyLevelDocument removed = mongoTemplate.findAndRemove(
                Query.query(Criteria.where("_id").is(id)),
                StandbyLevelDocument.class
        );

        if (removed == null) {
            throw new ResponseStatusException(
                    HttpStatus.NOT_FOUND,
                    "Yedek bölüm bulunamadı."
            );
        }

        return ResponseEntity.noContent().build();
    }

    private void validate(StandbyLevelDocument candidate) {
        // Yedek bölümün henüz tarihi ve puzzleId değeri yoktur.
        // Bu değerler yalnızca yapısal doğrulama için kullanılır.
        LevelPayload validationPayload = new LevelPayload(
                candidate.schemaVersion(),
                1,
                LocalDate.now(GAME_ZONE).toString(),
                candidate.langCode(),
                1,
                candidate.templateId(),
                candidate.cols(),
                candidate.rows(),
                candidate.cells(),
                candidate.words(),
                candidate.solution(),
                candidate.start(),
                candidate.par(),
                candidate.budget()
        );

        try {
            LevelContractValidator.validate(validationPayload);
        } catch (LevelContractValidator.InvalidLevelException exception) {
            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST,
                    exception.getMessage(),
                    exception
            );
        }
    }

    public record CreateStandbyRequest(
            String langCode,
            int schemaVersion,
            String templateId,
            int cols,
            int rows,
            List<LevelPayload.Cell> cells,
            List<LevelPayload.Word> words,
            List<String> solution,
            List<String> start,
            int par,
            int budget,
            LevelDocument.Difficulty difficulty,
            String wordListVersion,
            Long seed
    ) {
    }

    public record StandbyPageResponse(
            List<StandbyLevelDocument> items,
            int page,
            int size,
            long total,
            int totalPages
    ) {
    }
}