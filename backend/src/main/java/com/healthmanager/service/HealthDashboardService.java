package com.healthmanager.service;

import com.healthmanager.dto.DailyDashboardItem;
import com.healthmanager.dto.DashboardResponse;
import com.healthmanager.dto.HealthWarning;
import com.healthmanager.dto.ManualHealthLogRequest;
import com.healthmanager.model.ManualHealthLog;
import com.healthmanager.model.WearableData;
import com.healthmanager.repository.ManualHealthLogRepository;
import com.healthmanager.repository.WearableDataRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

@Service
public class HealthDashboardService {
    private final WearableDataRepository wearableDataRepository;
    private final ManualHealthLogRepository manualHealthLogRepository;

    public HealthDashboardService(WearableDataRepository wearableDataRepository,
                                  ManualHealthLogRepository manualHealthLogRepository) {
        this.wearableDataRepository = wearableDataRepository;
        this.manualHealthLogRepository = manualHealthLogRepository;
    }

    @Transactional(readOnly = true)
    public DashboardResponse getDashboard(int days) {
        int actualDays = Math.clamp(days, 7, 90);
        LocalDate endDate = LocalDate.now();
        LocalDate startDate = endDate.minusDays(actualDays - 1L);
        List<WearableData> wearableRecords = wearableDataRepository
                .findByRecordDateBetweenOrderByRecordDateAsc(startDate, endDate);
        Map<LocalDate, ManualHealthLog> manualRecords = new HashMap<>();
        manualHealthLogRepository.findByRecordDateBetweenOrderByRecordDateAsc(startDate, endDate)
                .forEach(record -> manualRecords.put(record.getRecordDate(), record));

        List<DailyDashboardItem> records = wearableRecords.stream()
                .map(wearable -> toDashboardItem(wearable, manualRecords.get(wearable.getRecordDate())))
                .toList();
        return new DashboardResponse(records, evaluateWarning(records));
    }

    @Transactional
    public void saveManualLog(ManualHealthLogRequest request) {
        ManualHealthLog log = manualHealthLogRepository.findByRecordDate(request.recordDate())
                .orElseGet(() -> new ManualHealthLog(
                        request.recordDate(), request.weightKg(), request.exerciseIntensity(), request.exerciseMinutes()
                ));
        log.update(request.weightKg(), request.exerciseIntensity(), request.exerciseMinutes());
        manualHealthLogRepository.save(log);
    }

    private DailyDashboardItem toDashboardItem(WearableData wearable, ManualHealthLog manual) {
        return new DailyDashboardItem(
                wearable.getRecordDate(),
                wearable.getSleepHours(),
                wearable.getDeepSleepHours(),
                wearable.getLightSleepHours(),
                wearable.getRemSleepHours(),
                wearable.getAwakeMinutes(),
                wearable.getAwakeCount(),
                wearable.getSleepScore(),
                wearable.getRestingHeartRate(),
                wearable.getAverageHeartRate(),
                wearable.getMaximumHeartRate(),
                manual == null ? null : manual.getWeightKg(),
                manual == null ? null : manual.getExerciseIntensity(),
                manual == null ? null : manual.getExerciseMinutes()
        );
    }

    private HealthWarning evaluateWarning(List<DailyDashboardItem> records) {
        return records.stream()
                .filter(this::hasPoorSleepAndHighIntensity)
                .max(Comparator.comparing(DailyDashboardItem::recordDate))
                .map(item -> new HealthWarning(
                        "HIGH",
                        "恢复风险提醒",
                        String.format("%s 睡眠 %.1f 小时、睡眠评分 %d，且运动强度为 %d 级。",
                                item.recordDate(), item.sleepHours(), item.sleepScore(), item.exerciseIntensity()),
                        "建议将训练调整为低强度恢复活动，减少时长，并优先补充睡眠。"
                ))
                .orElseGet(() -> records.stream()
                        .filter(this::hasPoorSleep)
                        .max(Comparator.comparing(DailyDashboardItem::recordDate))
                        .map(item -> new HealthWarning(
                                "MEDIUM",
                                "睡眠恢复建议",
                                String.format("%s 睡眠 %.1f 小时、睡眠评分 %d，恢复状态偏低。",
                                        item.recordDate(), item.sleepHours(), item.sleepScore()),
                                "建议今天优先安排轻量活动，并尽量提前休息。"
                        ))
                        .orElse(new HealthWarning(
                                "NORMAL",
                                "状态平稳",
                                "当前记录中未检测到睡眠不足与高强度运动叠加的风险。",
                                "保持规律作息，并根据身体感受安排训练。"
                        )));
    }

    private boolean hasPoorSleepAndHighIntensity(DailyDashboardItem item) {
        return hasPoorSleep(item) && item.exerciseIntensity() != null && item.exerciseIntensity() >= 4;
    }

    private boolean hasPoorSleep(DailyDashboardItem item) {
        return item.sleepHours() < 6.0 || item.sleepScore() < 60;
    }
}
