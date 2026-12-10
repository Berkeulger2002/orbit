package com.bundle.orbit.admin.words;

import com.bundle.orbit.words.WordDocument;
import com.bundle.orbit.words.persistence.WordRepository;
import java.time.Instant;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;

@Service
public class AdminWordService {
    private static final Set<String> STATUSES = Set.of("ok", "pending", "blocked");
    private static final int MAX_SEARCH_LENGTH = 32;
    private final WordRepository repository;

    public AdminWordService(WordRepository repository) {
        this.repository = repository;
    }

    public WordPageResponse list(String search, String status,
                                 Integer tier, int page, int size) {
        String term = search == null ? "" : search.trim();
        if (term.length() > MAX_SEARCH_LENGTH || page < 0
                || size < 1 || size > 100
                || (status != null && !STATUSES.contains(status))
                || (tier != null && (tier < 1 || tier > 3))) {
            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST,
                    "Kelime filtresi veya sayfa sınırı geçersiz."
            );
        }
        WordRepository.WordPage result =
                repository.list(turkishUpper(term), status, tier, page, size);
        return new WordPageResponse(result.items(), result.page(), result.size(),
                result.total(), result.totalPages());
    }

    public WordDocument setStatus(String id, StatusRequest request) {
        if (id == null || id.isBlank() || request == null
                || request.status() == null
                || !STATUSES.contains(request.status())) {
            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST,
                    "Geçerli bir kelime ve durum gerekli."
            );
        }
        String reason = request.blockReason() == null ? null : request.blockReason().trim();
        if ("blocked".equals(request.status())) {
            if (reason == null || reason.isEmpty() || reason.length() > 240) {
                throw new ResponseStatusException(
                        HttpStatus.BAD_REQUEST,
                        "Engelleme nedeni 1–240 karakter olmalı."
                );
            }
        } else {
            reason = null;
        }
        WordDocument updated = repository.setStatus(id, request.status(), reason, Instant.now());
        if (updated == null) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Kelime bulunamadı.");
        }
        return updated;
    }

    public WordUsageResponse usage(String id) {
        WordDocument word = repository.find(id);
        if (word == null) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Kelime bulunamadı.");
        }
        WordRepository.WordUsage result = repository.upcomingUsage(word.word());
        return new WordUsageResponse(result.word(), result.upcomingDates(), result.spareCount());
    }

    private String turkishUpper(String value) {
        return value.replace('i', 'İ').replace('ı', 'I').toUpperCase(Locale.ROOT);
    }

    public record StatusRequest(String status, String blockReason) {}

    public record WordPageResponse(
            List<WordDocument> items,
            int page,
            int size,
            long total,
            int totalPages
    ) {}

    public record WordUsageResponse(
            String word,
            List<String> upcomingDates,
            int spareCount
    ) {}
}
