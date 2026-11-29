package com.bundle.orbit.feedback;

import com.bundle.orbit.auth.GuestAuthorizationService;
import org.springframework.context.annotation.Profile;
import org.springframework.http.CacheControl;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

@RestController
@Profile("local")
@RequestMapping("/api/feedback")
public class LocalPlayerFeedbackController {

    private final PlayerFeedbackService feedbackService;
    private final GuestAuthorizationService guestAuthorizationService;

    public LocalPlayerFeedbackController(
            PlayerFeedbackService feedbackService,
            GuestAuthorizationService guestAuthorizationService
    ) {
        this.feedbackService = feedbackService;
        this.guestAuthorizationService = guestAuthorizationService;
    }

    @PostMapping
    public ResponseEntity<FeedbackReceipt> submit(
            @RequestHeader(value = HttpHeaders.AUTHORIZATION, required = false)
            String authorization,
            @RequestBody FeedbackRequest request
    ) {
        if (request == null) {
            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST,
                    "Yorum isteği gerekli."
            );
        }

        guestAuthorizationService.requireSameUser(
                authorization,
                request.userId()
        );

        PlayerFeedbackDocument saved = feedbackService.submit(
                request.userId(),
                request.date(),
                request.puzzleId(),
                request.message()
        );

        return ResponseEntity.status(HttpStatus.CREATED)
                .cacheControl(CacheControl.noStore())
                .body(new FeedbackReceipt(
                        saved.id(),
                        saved.status().name()
                ));
    }

    public record FeedbackRequest(
            String userId,
            String date,
            int puzzleId,
            String message
    ) {
    }

    public record FeedbackReceipt(
            String id,
            String status
    ) {
    }
}