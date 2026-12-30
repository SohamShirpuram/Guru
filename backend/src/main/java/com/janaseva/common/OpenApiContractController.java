package com.janaseva.common;

import java.util.Map;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * Lightweight OpenAPI 3.1 contract endpoint, disabled in production until auth milestones complete.
 */
@RestController
@RequestMapping("/api/v1")
@ConditionalOnProperty(name = "jana.features.business-api-enabled", havingValue = "true")
public class OpenApiContractController {
    @GetMapping("/openapi.json")
    public Map<String, Object> spec() {
        return Map.of(
                "openapi", "3.1.0",
                "info", Map.of("title", "Jana Seva 3.0 GURU V3 API", "version", "1.0.0"),
                "paths", Map.of(
                        "/api/v1/categories", Map.of("get", Map.of("summary", "List municipal categories")),
                        "/api/v1/grievances", Map.of("post", Map.of("summary", "Submit grievance")),
                        "/api/v1/applications", Map.of("post", Map.of("summary", "Submit municipal application"))
                )
        );
    }
}
