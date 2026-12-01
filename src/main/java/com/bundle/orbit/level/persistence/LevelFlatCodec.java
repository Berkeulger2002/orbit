package com.bundle.orbit.level.persistence;

import java.util.ArrayList;
import java.util.List;
import java.util.regex.Pattern;
import org.springframework.data.mongodb.core.convert.MongoConversionContext;
import org.springframework.data.mongodb.core.convert.MongoValueConverter;

import com.bundle.orbit.level.LevelPayload;

/** Oyun DTO'ları aynı kalırken MongoDB'deki tahta alanlarını düz metin olarak saklar. */
public final class LevelFlatCodec {
    private LevelFlatCodec() {}

    public static class Cells implements MongoValueConverter<List<LevelPayload.Cell>, String> {
        @Override
        public String write(List<LevelPayload.Cell> source, MongoConversionContext context) {
            List<String> parts = new ArrayList<>();
            for (int i = 0; i < source.size(); i++) {
                LevelPayload.Cell cell = source.get(i);
                if (cell == null || cell.id() != i) throw new IllegalArgumentException("Hücre sırası geçersiz");
                parts.add(cell.x() + "," + cell.y());
            }
            return String.join(";", parts);
        }

        @Override
        public List<LevelPayload.Cell> read(String value, MongoConversionContext context) {
            if (value.isEmpty()) return List.of();
            List<LevelPayload.Cell> result = new ArrayList<>();
            for (String item : value.split(";", -1)) {
                String[] xy = item.split(",", -1);
                if (xy.length != 2) throw new IllegalArgumentException("Hücre konumu geçersiz");
                result.add(new LevelPayload.Cell(result.size(), Integer.parseInt(xy[0]), Integer.parseInt(xy[1])));
            }
            return List.copyOf(result);
        }
    }

    public static class Words implements MongoValueConverter<List<LevelPayload.Word>, String> {
        @Override
        public String write(List<LevelPayload.Word> source, MongoConversionContext context) {
            List<String> parts = new ArrayList<>();
            for (int i = 0; i < source.size(); i++) {
                LevelPayload.Word word = source.get(i);
                if (word == null || word.id() != i || word.dir() == null || word.cells() == null) {
                    throw new IllegalArgumentException("Kelime sırası geçersiz");
                }
                List<String> ids = new ArrayList<>();
                for (Integer cellId : word.cells()) ids.add(Integer.toString(cellId));
                parts.add(word.dir().name() + ":" + String.join(",", ids));
            }
            return String.join(";", parts);
        }

        @Override
        public List<LevelPayload.Word> read(String value, MongoConversionContext context) {
            if (value.isEmpty()) return List.of();
            List<LevelPayload.Word> result = new ArrayList<>();
            for (String item : value.split(";", -1)) {
                String[] pair = item.split(":", -1);
                if (pair.length != 2 || pair[1].isBlank()) throw new IllegalArgumentException("Kelime yolu geçersiz");
                List<Integer> ids = new ArrayList<>();
                for (String id : pair[1].split(",", -1)) ids.add(Integer.parseInt(id));
                result.add(new LevelPayload.Word(result.size(),
                        LevelPayload.Direction.valueOf(pair[0]), List.copyOf(ids)));
            }
            return List.copyOf(result);
        }
    }

    public static class Letters implements MongoValueConverter<List<String>, String> {
        @Override
        public String write(List<String> source, MongoConversionContext context) {
            return String.join("|", source);
        }

        @Override
        public List<String> read(String value, MongoConversionContext context) {
            return value.isEmpty() ? List.of() : List.of(value.split("\\|", -1));
        }
    }

    public static class Rows implements MongoValueConverter<List<String>, String> {
        @Override
        public String write(List<String> source, MongoConversionContext context) {
            return String.join(" / ", source);
        }

        @Override
        public List<String> read(String value, MongoConversionContext context) {
            return value.isEmpty() ? List.of() : List.of(value.split(Pattern.quote(" / "), -1));
        }
    }
}
