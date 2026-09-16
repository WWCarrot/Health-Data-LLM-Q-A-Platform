package com.healthmanager.dto;

import java.time.LocalDate;

public record DailyDashboardItem(
        LocalDate recordDate,
        String dataSource,
        String sourceDevice,
        Double sleepHours,
        Double deepSleepHours,
        Double lightSleepHours,
        Double remSleepHours,
        Integer awakeMinutes,
        Integer awakeCount,
        Integer sleepScore,
        Integer restingHeartRate,
        Integer averageHeartRate,
        Integer maximumHeartRate,
        Double weightKg,
        Integer exerciseIntensity,
        Integer exerciseMinutes,
        Integer steps,
        Integer activeMinutes,
        Double caloriesKcal
) {
}
