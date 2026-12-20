package com.example.unimate.dto;

public record HealthResponse(String status, boolean mongoAvailable, boolean graphAvailable) {
}
