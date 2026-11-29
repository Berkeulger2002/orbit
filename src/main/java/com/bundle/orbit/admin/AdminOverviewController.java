package com.bundle.orbit.admin;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import org.bson.Document;
import org.springframework.data.domain.Sort;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.query.Criteria;
import org.springframework.data.mongodb.core.query.Query;
import org.springframework.http.CacheControl;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

@RestController
@RequestMapping("/api/admin/overview")
public class AdminOverviewController {
    private final MongoTemplate mongo;

    public AdminOverviewController(MongoTemplate mongo) {
        this.mongo = mongo;
    }

    @GetMapping("/days")
    public ResponseEntity<List<Map<String, Object>>> days(
            @RequestParam(defaultValue = "tr") String lang) {
        Query query = Query.query(Criteria.where("langCode").is(lang))
                .with(Sort.by(Sort.Direction.DESC, "date"));
        List<Map<String, Object>> days = new ArrayList<>();
        for (Document level : mongo.find(query, Document.class, "level-list")) {
            Map<String, Object> row = new LinkedHashMap<>();
            for (String field : List.of("date", "langCode", "puzzleId", "revision", "status",
                    "templateId", "cols", "rows", "cells", "words", "solution", "start",
                    "par", "budget")) {
                row.put(field, level.get(field));
            }
            days.add(row);
        }
        return noStore(days);
    }

    @GetMapping("/attempts")
    public ResponseEntity<List<Map<String, Object>>> attempts(@RequestParam String date) {
        validDate(date);
        Query query = Query.query(Criteria.where("date").is(date));
        List<Map<String, Object>> attempts = new ArrayList<>();
        for (Document record : mongo.find(query, Document.class, "attempts")) {
            String status = String.valueOf(record.get("status"));
            boolean verified = Boolean.TRUE.equals(record.get("verified"));
            String reason = switch (status) {
                case "PLAYING" -> "Başladı; bitiş nedeni kayıtta yok";
                case "LOST" -> verified ? "Hamle hakkı bitti" : "Sonuç doğrulanamadı";
                case "SOLVED", "SOLVED_EXTRA" -> verified
                        ? "Doğrulanmış çözüm" : "Sonuç doğrulanamadı";
                default -> "Durum belirlenemedi";
            };
            Map<String, Object> row = new LinkedHashMap<>();
            row.put("userId", record.getString("userId"));
            row.put("status", status);
            row.put("verified", verified);
            row.put("reason", reason);
            row.put("puzzleId", record.get("puzzleId"));
            row.put("movesLeft", record.get("movesLeft"));
            row.put("durationSec", record.get("durationSec"));
            attempts.add(row);
        }
        attempts.sort(Comparator
                .comparingInt((Map<String, Object> row) -> {
                    String status = String.valueOf(row.get("status"));
                    return Boolean.TRUE.equals(row.get("verified"))
                            && (status.equals("SOLVED") || status.equals("SOLVED_EXTRA")) ? 0 : 1;
                })
                .thenComparing(Comparator.comparingLong(
                        (Map<String, Object> row) -> number(row.get("movesLeft"))).reversed())
                .thenComparingLong(row -> number(row.get("durationSec"))));
        int rank = 0;
        for (Map<String, Object> row : attempts) {
            String status = String.valueOf(row.get("status"));
            row.put("rank", Boolean.TRUE.equals(row.get("verified"))
                    && (status.equals("SOLVED") || status.equals("SOLVED_EXTRA")) ? ++rank : null);
        }
        return noStore(attempts);
    }

    private static void validDate(String date) {
        try { LocalDate.parse(date); }
        catch (RuntimeException e) { throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Geçersiz tarih."); }
    }

    private static long number(Object value) {
        return value instanceof Number n ? n.longValue() : 0L;
    }

    private static <T> ResponseEntity<T> noStore(T value) {
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(value);
    }
}
