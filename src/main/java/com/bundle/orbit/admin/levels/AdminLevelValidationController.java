package com.bundle.orbit.admin.levels;

import com.bundle.orbit.level.LevelPayload;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/admin/levels")
public class AdminLevelValidationController {
    private final AdminLevelValidationService service;

    public AdminLevelValidationController(AdminLevelValidationService service) {
        this.service = service;
    }

    @PostMapping("/validate")
    public AdminLevelValidationService.ValidationResponse validate(
            @RequestBody LevelPayload candidate) {
        return service.validate(candidate);
    }

}
