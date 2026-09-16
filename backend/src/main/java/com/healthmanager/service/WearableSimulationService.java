package com.healthmanager.service;

import com.healthmanager.model.WearableData;
import com.healthmanager.repository.WearableDataRepository;
import jakarta.persistence.EntityManager;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Random;

@Service
public class WearableSimulationService {
    private final WearableDataRepository wearableDataRepository;
    private final EntityManager entityManager;

    public WearableSimulationService(WearableDataRepository wearableDataRepository, EntityManager entityManager) {
        this.wearableDataRepository = wearableDataRepository;
        this.entityManager = entityManager;
    }

    @Transactional
    public void ensureInitialData() {
        boolean requiresSleepStageData = wearableDataRepository.findTopByOrderByRecordDateAsc()
                .map(record -> record.getLightSleepHours() == null || record.getRemSleepHours() == null
                        || record.getAwakeMinutes() == null || record.getAwakeCount() == null)
                .orElse(true);
        if (wearableDataRepository.count() == 0 || requiresSleepStageData) {
            regenerate(14);
        }
    }

    @Transactional
    public void regenerate(int days) {
        int actualDays = Math.clamp(days, 7, 90);
        wearableDataRepository.deleteAllInBatch();
        entityManager.flush();
        entityManager.clear();

        Random random = new Random(System.currentTimeMillis());
        LocalDate today = LocalDate.now();
        List<WearableData> records = new ArrayList<>();
        for (int offset = actualDays - 1; offset >= 0; offset--) {
            boolean recoveryDay = offset == 0 || random.nextInt(100) < 22;
            double sleepHours = recoveryDay
                    ? round(4.9 + random.nextDouble() * 1.0)
                    : round(6.5 + random.nextDouble() * 2.0);
            double deepSleepHours = round(Math.min(sleepHours * 0.29, sleepHours * (0.15 + random.nextDouble() * 0.1)));
            double remSleepHours = round(sleepHours * (0.18 + random.nextDouble() * 0.08));
            double lightSleepHours = round(sleepHours - deepSleepHours - remSleepHours);
            int awakeMinutes = recoveryDay ? 30 + random.nextInt(30) : 8 + random.nextInt(25);
            int awakeCount = recoveryDay ? 3 + random.nextInt(3) : 1 + random.nextInt(3);
            int sleepScore = recoveryDay
                    ? 48 + random.nextInt(12)
                    : 70 + random.nextInt(24);
            int restingHeartRate = recoveryDay
                    ? 68 + random.nextInt(8)
                    : 55 + random.nextInt(10);
            int averageHeartRate = restingHeartRate + 7 + random.nextInt(9);
            int maximumHeartRate = averageHeartRate + 31 + random.nextInt(22);

            records.add(new WearableData(
                    today.minusDays(offset), sleepHours, deepSleepHours, lightSleepHours, remSleepHours, awakeMinutes,
                    awakeCount, sleepScore,
                    restingHeartRate, averageHeartRate, maximumHeartRate
            ));
        }
        wearableDataRepository.saveAll(records);
    }

    private double round(double value) {
        return Math.round(value * 10.0) / 10.0;
    }
}
