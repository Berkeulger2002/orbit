package com.bundle.orbit.admin.levels;

import com.bundle.orbit.config.GameTime;
import com.bundle.orbit.level.LevelDocument;
import com.bundle.orbit.level.LevelPayload;
import com.bundle.orbit.level.service.LevelContractValidator;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.List;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;

@Service
public class AdminStandbyLevelService {
    private static final ZoneId GAME_ZONE = GameTime.ZONE;
    private final AdminStandbyLevelRepository repository;

    public AdminStandbyLevelService(AdminStandbyLevelRepository repository) {
        this.repository = repository;
    }

    public StandbyPageResponse list(String lang, int page, int size) {
        if (lang.isBlank()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                    "lang boş olamaz.");
        }
        if (page < 0 || size < 1 || size > 100) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                    "page en az 0; size 1 ile 100 arasında olmalıdır.");
        }
        var result = repository.list(lang, page, size);
        return new StandbyPageResponse(result.getContent(), page, size,
                result.getTotalElements(), result.getTotalPages());
    }

    public List<LevelDocument> candidatesForDate(String date) {
        try {
            LocalDate.parse(date);
        } catch (RuntimeException exception) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                    "Geçerli bir tarih gerekli.");
        }
        return repository.candidatesForDate(date);
    }

    public LevelDocument create(CreateStandbyRequest request) {
        if (request == null) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                    "Bölüm verisi zorunludur.");
        }
        LevelDocument candidate = new LevelDocument(null, null,
                request.langCode(), 0, 0, request.schemaVersion(),
                request.templateId(), request.cols(), request.rows(),
                request.cells(), request.words(), request.solution(),
                request.start(), request.par(), request.budget(),
                request.difficulty(), request.wordListVersion(),
                request.seed(), LevelDocument.Status.DRAFT,
                Instant.now(), null, null, request.generation(),
                usedWords(request.words(), request.solution()));
        validate(candidate);
        return repository.insert(candidate);
    }

    public LevelDocument approve(String id) {
        LevelDocument candidate = repository.findUndated(id);
        if (candidate == null) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND,
                    "Yedek bölüm bulunamadı.");
        }
        if (candidate.approvedAt() != null) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "Yedek bölüm zaten onaylanmış.");
        }
        validate(candidate);
        LevelDocument approved = repository.approveDraft(id, Instant.now());
        if (approved == null) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "Yedek bölümün durumu değişmiş.");
        }
        return approved;
    }

    public void delete(String id) {
        if (repository.removeUndated(id) == null) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND,
                    "Yedek bölüm bulunamadı.");
        }
    }

    private void validate(LevelDocument candidate) {
        // Yedek bölümün tarih ve puzzleId değeri yalnızca doğrulama için atanır.
        LevelPayload payload = new LevelPayload(candidate.schemaVersion(),
                1, LocalDate.now(GAME_ZONE).toString(), candidate.langCode(),
                1, candidate.templateId(), candidate.cols(), candidate.rows(),
                candidate.cells(), candidate.words(), candidate.solution(),
                candidate.start(), candidate.par(), candidate.budget());
        try {
            LevelContractValidator.validate(payload);
        } catch (LevelContractValidator.InvalidLevelException exception) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                    exception.getMessage(), exception);
        }
    }

    static java.util.List<String> usedWords(java.util.List<LevelPayload.Word> words,
            java.util.List<String> solution) {
        if (words == null || solution == null) return java.util.List.of();
        java.util.List<String> result = new java.util.ArrayList<>();
        for (LevelPayload.Word word : words) {
            StringBuilder text = new StringBuilder();
            for (Integer id : word.cells()) {
                if (id == null || id < 0 || id >= solution.size()) {
                    return java.util.List.of();
                }
                text.append(solution.get(id));
            }
            result.add(text.toString());
        }
        return java.util.List.copyOf(result);
    }
}
