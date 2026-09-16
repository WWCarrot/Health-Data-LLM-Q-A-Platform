package com.healthmanager.service;

import com.healthmanager.model.WearableDailyMetrics;
import com.healthmanager.model.WearableDailyRecord;
import com.healthmanager.model.WearableData;
import com.healthmanager.model.WearableDataSource;
import com.healthmanager.repository.WearableDailyRecordRepository;
import com.healthmanager.repository.WearableDataRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.ZoneId;

@Service
public class WearableDataMigrationService {
    private final WearableDataRepository legacyRepository;
    private final WearableDailyRecordRepository dailyRecordRepository;

    public WearableDataMigrationService(WearableDataRepository legacyRepository,
                                         WearableDailyRecordRepository dailyRecordRepository) {
        this.legacyRepository = legacyRepository;
        this.dailyRecordRepository = dailyRecordRepository;
    }

    @Transactional
    public void migrateLegacyData() {
        if (dailyRecordRepository.count() > 0) {
            return;
        }

        String timezone = ZoneId.systemDefault().getId();
        legacyRepository.findAll().stream()
                .map(legacy -> new WearableDailyRecord(new WearableDailyMetrics(
                        legacy.getRecordDate(),
                        WearableDataSource.SIMULATED,
                        "历史模拟数据",
                        "legacy-" + legacy.getId(),
                        null,
                        timezone,
                        legacy.getSleepHours(),
                        legacy.getDeepSleepHours(),
                        legacy.getLightSleepHours(),
                        legacy.getRemSleepHours(),
                        legacy.getAwakeMinutes(),
                        legacy.getAwakeCount(),
                        legacy.getSleepScore(),
                        legacy.getRestingHeartRate(),
                        legacy.getAverageHeartRate(),
                        legacy.getMaximumHeartRate(),
                        null,
                        null,
                        null
                )))
                .forEach(dailyRecordRepository::save);
    }
}
