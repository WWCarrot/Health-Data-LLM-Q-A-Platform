package com.healthmanager.service;

import com.healthmanager.dto.DailyDashboardItem;
import com.healthmanager.dto.DashboardResponse;
import com.healthmanager.model.ManualHealthLog;
import com.healthmanager.model.WearableDailyMetrics;
import com.healthmanager.model.WearableDailyRecord;
import com.healthmanager.model.WearableDataSource;
import com.healthmanager.repository.ManualHealthLogRepository;
import com.healthmanager.repository.WearableDailyRecordRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.LocalDate;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class HealthDashboardServiceTest {
    @Mock
    private WearableDailyRecordRepository wearableRepository;

    @Mock
    private ManualHealthLogRepository manualRepository;

    private HealthDashboardService service;

    @BeforeEach
    void setUp() {
        service = new HealthDashboardService(wearableRepository, manualRepository);
    }

    @Test
    void dashboardUsesUnionOfWearableAndManualDates() {
        LocalDate endDate = LocalDate.now();
        LocalDate wearableDate = endDate.minusDays(1);
        LocalDate manualDate = endDate;
        when(wearableRepository.findByRecordDateBetweenOrderByRecordDateAsc(any(), any()))
                .thenReturn(List.of(wearable(wearableDate, 7.2, 82, 8_000)));
        when(manualRepository.findByRecordDateBetweenOrderByRecordDateAsc(any(), any()))
                .thenReturn(List.of(new ManualHealthLog(manualDate, 70.5, 2, 30)));

        DashboardResponse response = service.getDashboard(14);

        assertThat(response.records()).extracting(DailyDashboardItem::recordDate)
                .containsExactly(wearableDate, manualDate);
        assertThat(response.records().get(1).weightKg()).isEqualTo(70.5);
        assertThat(response.records().get(1).sleepHours()).isNull();
    }

    @Test
    void manualOnlyDateIsStillDisplayed() {
        LocalDate date = LocalDate.now();
        when(wearableRepository.findByRecordDateBetweenOrderByRecordDateAsc(any(), any()))
                .thenReturn(List.of());
        when(manualRepository.findByRecordDateBetweenOrderByRecordDateAsc(any(), any()))
                .thenReturn(List.of(new ManualHealthLog(date, 68.0, 1, 20)));

        DashboardResponse response = service.getDashboard(7);

        assertThat(response.records()).hasSize(1);
        assertThat(response.records().getFirst().recordDate()).isEqualTo(date);
        assertThat(response.records().getFirst().exerciseIntensity()).isEqualTo(1);
        assertThat(response.warning().level()).isEqualTo("INFO");
    }

    @Test
    void missingSleepMetricsDoNotTriggerHighRisk() {
        LocalDate date = LocalDate.now();
        when(wearableRepository.findByRecordDateBetweenOrderByRecordDateAsc(any(), any()))
                .thenReturn(List.of(wearable(date, null, null, 10_000)));
        when(manualRepository.findByRecordDateBetweenOrderByRecordDateAsc(any(), any()))
                .thenReturn(List.of(new ManualHealthLog(date, 70.0, 5, 60)));

        DashboardResponse response = service.getDashboard(7);

        assertThat(response.warning().level()).isEqualTo("INFO");
        assertThat(response.warning().title()).isEqualTo("数据不足");
    }

    @Test
    void completePoorSleepAndHighIntensityTriggersHighRisk() {
        LocalDate date = LocalDate.now();
        when(wearableRepository.findByRecordDateBetweenOrderByRecordDateAsc(any(), any()))
                .thenReturn(List.of(wearable(date, 5.5, 55, 5_000)));
        when(manualRepository.findByRecordDateBetweenOrderByRecordDateAsc(any(), any()))
                .thenReturn(List.of(new ManualHealthLog(date, 70.0, 5, 60)));

        DashboardResponse response = service.getDashboard(7);

        assertThat(response.warning().level()).isEqualTo("HIGH");
    }

    private WearableDailyRecord wearable(LocalDate date, Double sleepHours, Integer sleepScore, Integer steps) {
        return new WearableDailyRecord(new WearableDailyMetrics(
                date, WearableDataSource.SIMULATED, "测试设备", null, null, "Asia/Shanghai",
                sleepHours, null, null, null, null, null, sleepScore,
                null, null, null, steps, null, null
        ));
    }
}
