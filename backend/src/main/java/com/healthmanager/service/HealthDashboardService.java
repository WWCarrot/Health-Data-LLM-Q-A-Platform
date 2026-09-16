package com.healthmanager.service;

import com.healthmanager.dto.DailyDashboardItem;
import com.healthmanager.dto.DashboardResponse;
import com.healthmanager.dto.HealthWarning;
import com.healthmanager.dto.ManualHealthLogRequest;
import com.healthmanager.model.ManualHealthLog;
import com.healthmanager.model.WearableDailyRecord;
import com.healthmanager.repository.ManualHealthLogRepository;
import com.healthmanager.repository.WearableDailyRecordRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;

@Service
public class HealthDashboardService {
    private final WearableDailyRecordRepository wearableDailyRecordRepository;
    private final ManualHealthLogRepository manualHealthLogRepository;

    public HealthDashboardService(WearableDailyRecordRepository wearableDailyRecordRepository,
                                  ManualHealthLogRepository manualHealthLogRepository) {
        this.wearableDailyRecordRepository = wearableDailyRecordRepository;
        this.manualHealthLogRepository = manualHealthLogRepository;
    }

    @Transactional(readOnly = true)
    public DashboardResponse getDashboard(int days) {
        int actualDays = Math.clamp(days, 7, 90);
        LocalDate endDate = LocalDate.now();
        LocalDate startDate = endDate.minusDays(actualDays - 1L);
        List<WearableDailyRecord> wearableRecords = wearableDailyRecordRepository
                .findByRecordDateBetweenOrderByRecordDateAsc(startDate, endDate);

        Map<LocalDate, WearableDailyRecord> wearableByDate = new HashMap<>();
        wearableRecords.forEach(record -> wearableByDate.put(record.getRecordDate(), record));
        Map<LocalDate, ManualHealthLog> manualByDate = new HashMap<>();
        manualHealthLogRepository.findByRecordDateBetweenOrderByRecordDateAsc(startDate, endDate)
                .forEach(record -> manualByDate.put(record.getRecordDate(), record));

        Set<LocalDate> recordDates = new TreeSet<>();
        recordDates.addAll(wearableByDate.keySet());
        recordDates.addAll(manualByDate.keySet());
        List<DailyDashboardItem> records = recordDates.stream()
                .map(date -> toDashboardItem(date, wearableByDate.get(date), manualByDate.get(date)))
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

    private DailyDashboardItem toDashboardItem(LocalDate recordDate,
                                                WearableDailyRecord wearable,
                                                ManualHealthLog manual) {
        return new DailyDashboardItem(
                recordDate,
                wearable == null || wearable.getDataSource() == null ? null : wearable.getDataSource().name(),
                wearable == null ? null : wearable.getSourceDevice(),
                wearable == null ? null : wearable.getSleepHours(),
                wearable == null ? null : wearable.getDeepSleepHours(),
                wearable == null ? null : wearable.getLightSleepHours(),
                wearable == null ? null : wearable.getRemSleepHours(),
                wearable == null ? null : wearable.getAwakeMinutes(),
                wearable == null ? null : wearable.getAwakeCount(),
                wearable == null ? null : wearable.getSleepScore(),
                wearable == null ? null : wearable.getRestingHeartRate(),
                wearable == null ? null : wearable.getAverageHeartRate(),
                wearable == null ? null : wearable.getMaximumHeartRate(),
                manual == null ? null : manual.getWeightKg(),
                manual == null ? null : manual.getExerciseIntensity(),
                manual == null ? null : manual.getExerciseMinutes(),
                wearable == null ? null : wearable.getSteps(),
                wearable == null ? null : wearable.getActiveMinutes(),
                wearable == null ? null : wearable.getCaloriesKcal()
        );
    }

    private HealthWarning evaluateWarning(List<DailyDashboardItem> records) {
        List<DailyDashboardItem> recordsWithSleepData = records.stream()
                .filter(this::hasSleepData)
                .toList();
        if (recordsWithSleepData.isEmpty()) {
            return new HealthWarning(
                    "INFO",
                    "数据不足",
                    "当前记录中没有足够的睡眠数据进行风险判断。",
                    "导入睡眠时长或睡眠评分后，可以获得更准确的恢复建议。"
            );
        }

        return recordsWithSleepData.stream()
                .filter(this::hasPoorSleepAndHighIntensity)
                .max(java.util.Comparator.comparing(DailyDashboardItem::recordDate))
                .map(item -> new HealthWarning(
                        "HIGH",
                        "恢复风险提醒",
                        String.format(Locale.ROOT, "%s 睡眠 %s 小时、睡眠评分 %s，且运动强度为 %d 级。",
                                item.recordDate(), formatSleepHours(item.sleepHours()), formatInteger(item.sleepScore()),
                                item.exerciseIntensity()),
                        "建议将训练调整为低强度恢复活动，减少时长，并优先补充睡眠。"
                ))
                .orElseGet(() -> recordsWithSleepData.stream()
                        .filter(this::hasPoorSleep)
                        .max(java.util.Comparator.comparing(DailyDashboardItem::recordDate))
                        .map(item -> new HealthWarning(
                                "MEDIUM",
                                "睡眠恢复建议",
                                String.format(Locale.ROOT, "%s 睡眠 %s 小时、睡眠评分 %s，恢复状态偏低。",
                                        item.recordDate(), formatSleepHours(item.sleepHours()), formatInteger(item.sleepScore())),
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
        return item.sleepHours() != null
                && item.sleepScore() != null
                && item.exerciseIntensity() != null
                && item.exerciseIntensity() >= 4
                && hasPoorSleep(item);
    }

    private boolean hasPoorSleep(DailyDashboardItem item) {
        return (item.sleepHours() != null && item.sleepHours() < 6.0)
                || (item.sleepScore() != null && item.sleepScore() < 60);
    }

    private boolean hasSleepData(DailyDashboardItem item) {
        return item.sleepHours() != null || item.sleepScore() != null;
    }

    private String formatSleepHours(Double value) {
        return value == null ? "--" : String.format(Locale.ROOT, "%.1f", value);
    }

    private String formatInteger(Integer value) {
        return value == null ? "--" : String.valueOf(value);
    }
}
