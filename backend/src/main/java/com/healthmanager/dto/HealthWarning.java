package com.healthmanager.dto;

public record HealthWarning(
        String level,
        String title,
        String message,
        String suggestion
) {
}

