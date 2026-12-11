package com.bundle.orbit.battle;

import com.bundle.orbit.auth.GuestAuthorizationService;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.http.CacheControl;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/battle")
@ConditionalOnProperty(name = "orbit.battle.enabled", havingValue = "true")
public class BattleController {
    private final BattleService battle;
    private final GuestAuthorizationService authorization;

    public BattleController(BattleService battle, GuestAuthorizationService authorization) {
        this.battle = battle;
        this.authorization = authorization;
    }

    @GetMapping("/current")
    public ResponseEntity<BattleView> current(
            @RequestHeader(value = "Authorization", required = false) String bearer) {
        BattleView view = battle.current(authorization.requireUserId(bearer));
        return view == null ? ResponseEntity.noContent().build()
                : ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(view);
    }

    @PostMapping("/search")
    public ResponseEntity<BattleView> search(
            @RequestHeader(value = "Authorization", required = false) String bearer) {
        return ResponseEntity.ok().cacheControl(CacheControl.noStore())
                .body(battle.join(authorization.requireUserId(bearer)));
    }

    @PostMapping("/cancel")
    public ResponseEntity<Void> cancel(
            @RequestHeader(value = "Authorization", required = false) String bearer) {
        battle.cancelWaiting(authorization.requireUserId(bearer));
        return ResponseEntity.noContent().build();
    }

    @PostMapping("/{matchId}/move")
    public ResponseEntity<BattleView> move(
            @PathVariable String matchId,
            @RequestHeader(value = "Authorization", required = false) String bearer,
            @RequestBody MoveRequest request) {
        return ResponseEntity.ok().cacheControl(CacheControl.noStore())
                .body(battle.move(authorization.requireUserId(bearer), matchId,
                        request.moveId(), request.expectedVersion(),
                        request.from(), request.to()));
    }

    public record MoveRequest(String moveId, int expectedVersion, int from, int to) {
    }
}
