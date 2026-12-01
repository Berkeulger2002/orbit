package com.bundle.orbit.admin.levels;

import com.bundle.orbit.level.service.LevelContractValidator;
import com.bundle.orbit.level.LevelPayload;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Set;
import java.util.concurrent.TimeUnit;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

@RestController
@RequestMapping("/api/admin/levels")
public class AdminLevelValidationController {
    private static final Set<String> METHODS = Set.of("shuffle", "cycles", "target");
    private static final Set<String> TEMPLATES = Set.of(
            "auto", "freeform", "cross", "fork", "chain", "tower", "comb",
            "bend", "ladder", "bridge", "spine", "star"
    );

    @PostMapping("/validate")
    public ValidationResponse validate(@RequestBody LevelPayload candidate) {
        try {
            LevelContractValidator.validate(candidate);
        } catch (LevelContractValidator.InvalidLevelException exception) {
            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST,
                    exception.getMessage(),
                    exception
            );
        }

        return new ValidationResponse(
                true,
                candidate.par(),
                candidate.budget()
        );
    }

    @GetMapping(
            value = "/generate-demo",
            produces = MediaType.APPLICATION_JSON_VALUE
    )
    public ResponseEntity<String> generateDemo(
            @RequestParam(defaultValue = "42") long seed,
            @RequestParam(defaultValue = "shuffle") String method,
            @RequestParam(defaultValue = "auto") String template
    ) {
        if (seed < 0 || seed > 1_000_000) {
            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST,
                    "seed 0 ile 1000000 arasında olmalı."
            );
        }
        if (!METHODS.contains(method) || !TEMPLATES.contains(template)) {
            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST,
                    "Geçersiz üretim yöntemi veya tahta şablonu."
            );
        }

        Path script = Path.of("orbit_level_demo.py").toAbsolutePath();

        if (!Files.isRegularFile(script)) {
            throw new ResponseStatusException(
                    HttpStatus.SERVICE_UNAVAILABLE,
                    "Generator dosyası bulunamadı."
            );
        }

        try {
            Process process = new ProcessBuilder(
                    "python3",
                    script.toString(),
                    Long.toString(seed), "--method", method, "--family", template
            ).redirectErrorStream(true).start();

            if (!process.waitFor(10, TimeUnit.SECONDS)) {
                process.destroyForcibly();
                throw new ResponseStatusException(
                        HttpStatus.GATEWAY_TIMEOUT,
                        "Generator zaman aşımına uğradı."
                );
            }

            String output = new String(
                    process.getInputStream().readAllBytes(),
                    StandardCharsets.UTF_8
            );

            if (process.exitValue() != 0) {
                throw new ResponseStatusException(
                        HttpStatus.BAD_GATEWAY,
                        "Generator çalıştırılamadı."
                );
            }

            return ResponseEntity.ok()
                    .contentType(MediaType.APPLICATION_JSON)
                    .body(output);

        } catch (InterruptedException exception) {
            Thread.currentThread().interrupt();
            throw new ResponseStatusException(
                    HttpStatus.SERVICE_UNAVAILABLE,
                    "Generator işlemi kesildi.",
                    exception
            );
        } catch (IOException exception) {
            throw new ResponseStatusException(
                    HttpStatus.SERVICE_UNAVAILABLE,
                    "Python başlatılamadı.",
                    exception
            );
        }
    }

    public record ValidationResponse(
            boolean valid,
            int par,
            int budget
    ) {
    }
}
