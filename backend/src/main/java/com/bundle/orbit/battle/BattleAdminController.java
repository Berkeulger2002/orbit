package com.bundle.orbit.battle;

import com.bundle.orbit.level.LevelPayload;
import java.util.List;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.http.CacheControl;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/admin/battle/levels")
@ConditionalOnProperty(name = "orbit.battle.enabled", havingValue = "true")
public class BattleAdminController {
    private final BattleAdminService service;

    public BattleAdminController(BattleAdminService service) {
        this.service = service;
    }

    @GetMapping
    public ResponseEntity<List<BattlePublishedLevel>> list() {
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(service.list());
    }

    @PostMapping("/validate")
    public ResponseEntity<BattleAdminService.Validation> validate(
            @RequestBody Candidate request) {
        return ResponseEntity.ok().cacheControl(CacheControl.noStore())
                .body(service.validate(request.level(), request.clues()));
    }

    @PostMapping
    public ResponseEntity<BattlePublishedLevel> publish(@RequestBody Candidate request) {
        return ResponseEntity.ok().cacheControl(CacheControl.noStore())
                .body(service.publish(request.level(), request.clues()));
    }

    public record Candidate(LevelPayload level, List<String> clues) { }
}
