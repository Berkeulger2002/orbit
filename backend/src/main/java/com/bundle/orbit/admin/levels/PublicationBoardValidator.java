package com.bundle.orbit.admin.levels;

import com.bundle.orbit.level.LevelPayload;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;

/** Release limits are checked again against the stored spare before publication. */
final class PublicationBoardValidator {
    private PublicationBoardValidator() {}

    static void validate(LevelPayload level) {
        int wordCount = level.words().size();
        if (wordCount < 4 || wordCount > 5) {
            reject("Yayın için 4 veya 5 kelime gerekli.");
        }
        if (level.words().stream().anyMatch(word ->
                word.cells().size() < 3 || word.cells().size() > 6)) {
            reject("Yayın kelimeleri 3 ile 6 harf arasında olmalı.");
        }
        int cellCount = level.cells().size();
        if (cellCount < 15 || cellCount > 20) {
            reject("Yayın tahtası 15 ile 20 hücre arasında olmalı.");
        }
        int actualPar = exactPar(level.start(), level.solution());
        if (actualPar < 8 || actualPar > 11 || level.par() != actualPar) {
            reject("Par değeri sunucuda hesaplanan 8–11 aralığındaki en az takas sayısıyla eşleşmeli.");
        }
        if (level.budget() != actualPar + 5) {
            reject("Hamle hakkı par + 5 olmalı.");
        }
    }

    static int exactPar(List<String> start, List<String> solution) {
        char[] board = new char[start.size()];
        char[] target = new char[solution.size()];
        for (int i = 0; i < board.length; i++) {
            board[i] = start.get(i).charAt(0);
            target[i] = solution.get(i).charAt(0);
        }
        return solve(board, target, new HashMap<>());
    }

    private static int solve(char[] board, char[] target,
            Map<String, Integer> memo) {
        String key = new String(board);
        Integer cached = memo.get(key);
        if (cached != null) return cached;

        int wrong = 0;
        while (wrong < board.length && board[wrong] == target[wrong]) wrong++;
        if (wrong == board.length) return 0;

        int best = Integer.MAX_VALUE;
        for (int other = wrong + 1; other < board.length; other++) {
            if (board[other] != target[wrong]
                    || board[other] == target[other]) continue;
            char saved = board[wrong];
            board[wrong] = board[other];
            board[other] = saved;
            best = Math.min(best, 1 + solve(board, target, memo));
            board[other] = board[wrong];
            board[wrong] = saved;
        }
        memo.put(key, best);
        return best;
    }

    private static void reject(String message) {
        throw new ResponseStatusException(HttpStatus.CONFLICT, message);
    }
}
