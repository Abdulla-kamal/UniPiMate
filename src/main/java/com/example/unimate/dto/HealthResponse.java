package com.example.unimate.dto;

// Report the overall API state and show which database is reachable.
public record HealthResponse(String status, boolean mongoAvailable, boolean graphAvailable) {
}
