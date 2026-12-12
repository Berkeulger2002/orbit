package com.bundle.orbit.battle;

import com.bundle.orbit.auth.GuestAuthorizationService;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.http.CacheControl;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

@RestController
@RequestMapping("/api/battle")
@ConditionalOnProperty(name = "orbit.battle.enabled", havingValue = "true")
public class BattleChallengeController {
    private final BattleChallengeService challenges;
    private final GuestAuthorizationService authorization;

    public BattleChallengeController(BattleChallengeService challenges,
            GuestAuthorizationService authorization) {
        this.challenges = challenges;
        this.authorization = authorization;
    }

    @PutMapping("/username")
    public ResponseEntity<BattleChallengeService.NameView> username(
            @RequestHeader(value = "Authorization", required = false) String bearer,
            @RequestBody NameRequest request) {
        if (request == null) throw badRequest("Kullanıcı adı gerekli.");
        return ResponseEntity.ok().cacheControl(CacheControl.noStore())
                .body(challenges.setUsername(authorization.requireUserId(bearer),
                        request.username()));
    }

    @GetMapping("/lobby")
    public ResponseEntity<BattleChallengeService.LobbyView> lobby(
            @RequestHeader(value = "Authorization", required = false) String bearer) {
        return ResponseEntity.ok().cacheControl(CacheControl.noStore())
                .body(challenges.lobby(authorization.requireUserId(bearer)));
    }

    @PostMapping("/invite")
    public ResponseEntity<BattleChallengeService.InviteView> invite(
            @RequestHeader(value = "Authorization", required = false) String bearer,
            @RequestBody InviteRequest request) {
        if (request == null) throw badRequest("Rakip kullanıcı adı gerekli.");
        return ResponseEntity.ok().cacheControl(CacheControl.noStore())
                .body(challenges.invite(authorization.requireUserId(bearer),
                        request.username()));
    }

    @PostMapping("/invites/{id}/accept")
    public ResponseEntity<BattleView> accept(
            @RequestHeader(value = "Authorization", required = false) String bearer,
            @PathVariable String id) {
        return ResponseEntity.ok().cacheControl(CacheControl.noStore())
                .body(challenges.accept(authorization.requireUserId(bearer), id));
    }

    @PostMapping("/invites/{id}/decline")
    public ResponseEntity<Void> decline(
            @RequestHeader(value = "Authorization", required = false) String bearer,
            @PathVariable String id) {
        challenges.decline(authorization.requireUserId(bearer), id);
        return ResponseEntity.noContent().cacheControl(CacheControl.noStore()).build();
    }

    @PostMapping("/invites/{id}/cancel")
    public ResponseEntity<Void> cancel(
            @RequestHeader(value = "Authorization", required = false) String bearer,
            @PathVariable String id) {
        challenges.cancel(authorization.requireUserId(bearer), id);
        return ResponseEntity.noContent().cacheControl(CacheControl.noStore()).build();
    }

    @PostMapping("/{matchId}/rematch")
    public ResponseEntity<BattleChallengeService.RematchView> rematch(
            @RequestHeader(value = "Authorization", required = false) String bearer,
            @PathVariable String matchId) {
        return ResponseEntity.ok().cacheControl(CacheControl.noStore())
                .body(challenges.rematch(authorization.requireUserId(bearer), matchId));
    }

    private ResponseStatusException badRequest(String message) {
        return new ResponseStatusException(HttpStatus.BAD_REQUEST, message);
    }

    public record NameRequest(String username) { }
    public record InviteRequest(String username) { }
}
