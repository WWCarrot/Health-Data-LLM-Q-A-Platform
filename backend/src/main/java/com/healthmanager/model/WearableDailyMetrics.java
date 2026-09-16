package com.healthmanager.model;

import java.time.LocalDate;

public record WearableDailyMetrics(
        LocalDate recordDate,
        WearableDataSource dataSource,
        String sourceDevice,
        String sourceRecordId,
        String sourceFileHash,
        String timezone,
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
        Integer steps,
        Integer activeMinutes,
        Double caloriesKcal
) {
}
