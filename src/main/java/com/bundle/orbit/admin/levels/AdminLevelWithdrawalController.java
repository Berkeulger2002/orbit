package com.bundle.orbit.admin.levels;

import org.springframework.http.CacheControl;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/admin/levels")
public class AdminLevelWithdrawalController {

    private final AdminLevelWithdrawalService withdrawalService;

    public AdminLevelWithdrawalController(
            AdminLevelWithdrawalService withdrawalService
    ) {
        this.withdrawalService = withdrawalService;
    }

    @PostMapping("/withdraw")
    public ResponseEntity<AdminLevelWithdrawalService.WithdrawalResult> withdraw(
            @RequestBody WithdrawRequest request
    ) {
        var result = withdrawalService.withdraw(
                request.date(),
                request.langCode()
        );

        return ResponseEntity.ok()
                .cacheControl(CacheControl.noStore())
                .body(result);
    }

    public record WithdrawRequest(
            String date,
            String langCode
    ) {
    }
}