package com.bundle.orbit.admin.levels;

import com.bundle.orbit.level.LevelPayload;
import com.bundle.orbit.level.service.LevelContractValidator;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;

@Service
public class AdminLevelValidationService {
    public ValidationResponse validate(LevelPayload candidate) {
        try {
            LevelContractValidator.validate(candidate);
        } catch (LevelContractValidator.InvalidLevelException exception) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                    exception.getMessage(), exception);
        }
        return new ValidationResponse(true, candidate.par(), candidate.budget());
    }

    public record ValidationResponse(boolean valid, int par, int budget) {}
}
