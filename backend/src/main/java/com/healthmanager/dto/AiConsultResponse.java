package com.healthmanager.dto;

import java.time.LocalDate;

public record AiConsultResponse(
        String answer,
        String provider,
        String model,
        LocalDate dataStartDate,
        LocalDate dataEndDate,
        int recordCount,
        String disclaimer
) {
}
