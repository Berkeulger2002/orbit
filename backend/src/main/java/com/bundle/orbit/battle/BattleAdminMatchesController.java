package com.bundle.orbit.battle;

import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.http.CacheControl;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/admin/battle/matches")
@ConditionalOnProperty(name = "orbit.battle.enabled", havingValue = "true")
public class BattleAdminMatchesController {
    private final BattleAdminMatchesService service;

    public BattleAdminMatchesController(BattleAdminMatchesService service) {
        this.service = service;
    }

    @GetMapping
    public ResponseEntity<BattleAdminMatchesService.MatchPage> list(
            @RequestParam(defaultValue = "FINISHED") String status,
            @RequestParam(defaultValue = "0") int page) {
        return ResponseEntity.ok().cacheControl(CacheControl.noStore())
                .body(service.list(status, page));
    }
}
