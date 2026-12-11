package com.bundle.orbit.battle;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

@Component
public record BattleSettings(int turnSeconds, int maxTurns,
                             int letterPoints, int wordBonus) {
    public BattleSettings(
            @Value("${orbit.battle.turn-seconds:10}") int turnSeconds,
            @Value("${orbit.battle.max-turns:18}") int maxTurns,
            @Value("${orbit.battle.letter-points:2}") int letterPoints,
            @Value("${orbit.battle.word-bonus:10}") int wordBonus) {
        if (turnSeconds < 1 || turnSeconds > 60 || maxTurns < 2 || maxTurns > 100
                || letterPoints < 0 || wordBonus < 0) {
            throw new IllegalArgumentException("Battle kuralları geçersiz.");
        }
        this.turnSeconds = turnSeconds;
        this.maxTurns = maxTurns;
        this.letterPoints = letterPoints;
        this.wordBonus = wordBonus;
    }
}
