package com.healthmanager.service;

import com.healthmanager.model.WearableDailyMetrics;
import com.healthmanager.model.WearableDailyRecord;
import com.healthmanager.model.WearableDataSource;
import com.healthmanager.repository.WearableDailyRecordRepository;
import jakarta.persistence.EntityManager;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Random;
import java.util.Set;

@Service
public class WearableSimulationService {
    private final WearableDailyRecordRepository wearableDailyRecordRepository;
    private final EntityManager entityManager;
    private final boolean demoEnabled;

    public WearableSimulationService(WearableDailyRecordRepository wearableDailyRecordRepository,
                                      EntityManager entityManager,
                                      @Value("${health.demo.enabled:true}") boolean demoEnabled) {
        this.wearableDailyRecordRepository = wearableDailyRecordRepository;
        this.entityManager = entityManager;
        this.demoEnabled = demoEnabled;
    }

    @Transactional
    public void ensureInitialData() {
        if (!demoEnabled || wearableDailyRecordRepository.existsByDataSourceIn(
                List.of(WearableDataSource.FILE_IMPORT, WearableDataSource.PROVIDER_API))) {
            return;
        }

        LocalDate today = LocalDate.now();
        List<WearableDailyRecord> recentRecords = wearableDailyRecordRepository
                .findByRecordDateBetweenOrderByRecordDateAsc(today.minusDays(13), today);
        boolean requiresSleepStageData = recentRecords.stream().anyMatch(record -> record.getSleepHours() == null
                || record.getSleepScore() == null
                || record.getLightSleepHours() == null
                || record.getRemSleepHours() == null
                || record.getAwakeMinutes() == null
                || record.getAwakeCount() == null);
        if (recentRecords.isEmpty() || requiresSleepStageData) {
            regenerate(14);
        }
    }

    @Transactional
    public void regenerate(int days) {
        if (!demoEnabled) {
            throw new DemoDataDisabledException();
        }

        int actualDays = Math.clamp(days, 7, 90);
        LocalDate today = LocalDate.now();
        List<WearableDailyRecord> existingRecords = wearableDailyRecordRepository
                .findByRecordDateBetweenOrderByRecordDateAsc(today.minusDays(actualDays - 1L), today);
        Set<LocalDate> protectedDates = existingRecords.stream()
                .filter(record -> record.getDataSource() != WearableDataSource.SIMULATED)
                .map(WearableDailyRecord::getRecordDate)
                .collect(java.util.stream.Collectors.toCollection(HashSet::new));

        wearableDailyRecordRepository.deleteAllByDataSource(WearableDataSource.SIMULATED);
        entityManager.flush();
        entityManager.clear();

        Random random = new Random(System.currentTimeMillis());
        String timezone = ZoneId.systemDefault().getId();
        List<WearableDailyRecord> records = new ArrayList<>();
        for (int offset = actualDays - 1; offset >= 0; offset--) {
            LocalDate recordDate = today.minusDays(offset);
            if (protectedDates.contains(recordDate)) {
                continue;
            }

            boolean recoveryDay = offset == 0 || random.nextInt(100) < 22;
            double sleepHours = recoveryDay
                    ? round(4.9 + random.nextDouble() * 1.0)
                    : round(6.5 + random.nextDouble() * 2.0);
            double deepSleepHours = round(Math.min(sleepHours * 0.29,
                    sleepHours * (0.15 + random.nextDouble() * 0.1)));
            double remSleepHours = round(sleepHours * (0.18 + random.nextDouble() * 0.08));
            double lightSleepHours = round(sleepHours - deepSleepHours - remSleepHours);
            int awakeMinutes = recoveryDay ? 30 + random.nextInt(30) : 8 + random.nextInt(25);
            int awakeCount = recoveryDay ? 3 + random.nextInt(3) : 1 + random.nextInt(3);
            int sleepScore = recoveryDay ? 48 + random.nextInt(12) : 70 + random.nextInt(24);
            int restingHeartRate = recoveryDay ? 68 + random.nextInt(8) : 55 + random.nextInt(10);
            int averageHeartRate = restingHeartRate + 7 + random.nextInt(9);
            int maximumHeartRate = averageHeartRate + 31 + random.nextInt(22);
            int steps = 3500 + random.nextInt(9000);
            int activeMinutes = 15 + random.nextInt(70);
            double caloriesKcal = round(180 + random.nextDouble() * 650);

            records.add(new WearableDailyRecord(new WearableDailyMetrics(
                    recordDate,
                    WearableDataSource.SIMULATED,
                    "演示手环",
                    "demo-" + recordDate,
                    null,
                    timezone,
                    sleepHours,
                    deepSleepHours,
                    lightSleepHours,
                    remSleepHours,
                    awakeMinutes,
                    awakeCount,
                    sleepScore,
                    restingHeartRate,
                    averageHeartRate,
                    maximumHeartRate,
                    steps,
                    activeMinutes,
                    caloriesKcal
            )));
        }
        wearableDailyRecordRepository.saveAll(records);
    }

    private double round(double value) {
        return Math.round(value * 10.0) / 10.0;
    }
}
