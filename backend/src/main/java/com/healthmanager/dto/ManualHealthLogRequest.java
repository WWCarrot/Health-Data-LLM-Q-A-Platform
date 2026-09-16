package com.healthmanager.dto;

import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;

import java.time.LocalDate;

public record ManualHealthLogRequest(
        @NotNull LocalDate recordDate,
        @NotNull @DecimalMin("25.0") @DecimalMax("300.0") Double weightKg,
        @NotNull @Min(1) @Max(5) Integer exerciseIntensity,
        @NotNull @Min(0) @Max(600) Integer exerciseMinutes
) {
}

