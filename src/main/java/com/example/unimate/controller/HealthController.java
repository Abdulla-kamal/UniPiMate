package com.example.unimate.controller;

import com.example.unimate.dto.HealthResponse;
import com.example.unimate.service.HealthService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

// Expose a public readiness check for both databases.
@RestController
public class HealthController {
    private final HealthService health;

    // Use the same health service for both database checks.
    public HealthController(HealthService health) {
        this.health = health;
    }

    // Keep HTTP 200 during a graph-only outage and return 503 when MongoDB is down.
    @Operation(summary = "Check database availability", description = "DEGRADED indicates that graph features are unavailable.")
    @ApiResponse(responseCode = "200", description = "MongoDB is available")
    @ApiResponse(responseCode = "503", description = "MongoDB is unavailable")
    @GetMapping("/api/health")
    public ResponseEntity<HealthResponse> check() {
        HealthResponse result = health.check();
        return ResponseEntity.status(result.mongoAvailable() ? 200 : 503).body(result);
    }
}
