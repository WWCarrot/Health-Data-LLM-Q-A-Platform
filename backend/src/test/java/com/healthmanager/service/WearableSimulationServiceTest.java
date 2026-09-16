package com.healthmanager.service;

import com.healthmanager.model.WearableDailyMetrics;
import com.healthmanager.model.WearableDailyRecord;
import com.healthmanager.model.WearableDataSource;
import com.healthmanager.repository.WearableDailyRecordRepository;
import jakarta.persistence.EntityManager;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import java.time.LocalDate;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyCollection;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class WearableSimulationServiceTest {
    private WearableDailyRecordRepository repository;
    private EntityManager entityManager;
    private WearableSimulationService service;

    @BeforeEach
    void setUp() {
        repository = mock(WearableDailyRecordRepository.class);
        entityManager = mock(EntityManager.class);
        service = new WearableSimulationService(repository, entityManager, true);
    }

    @Test
    void regenerateDeletesOnlySimulatedRowsAndPreservesRealDates() {
        LocalDate today = LocalDate.now();
        LocalDate providerDate = today.minusDays(1);
        LocalDate fileDate = today;
        when(repository.findByRecordDateBetweenOrderByRecordDateAsc(any(), any()))
                .thenReturn(List.of(
                        record(providerDate, WearableDataSource.PROVIDER_API),
                        record(fileDate, WearableDataSource.FILE_IMPORT),
                        record(today.minusDays(2), WearableDataSource.SIMULATED)
                ));

        service.regenerate(7);

        verify(repository).deleteAllByDataSource(WearableDataSource.SIMULATED);
        verify(entityManager).flush();
        verify(entityManager).clear();
        ArgumentCaptor<List<WearableDailyRecord>> captor = ArgumentCaptor.forClass(List.class);
        verify(repository).saveAll(captor.capture());
        assertThat(captor.getValue()).noneMatch(item ->
                item.getRecordDate().equals(providerDate) || item.getRecordDate().equals(fileDate));
    }

    @Test
    void existingRealDataDisablesStartupDemoGeneration() {
        when(repository.existsByDataSourceIn(anyCollection())).thenReturn(true);

        service.ensureInitialData();

        verify(repository, never()).findByRecordDateBetweenOrderByRecordDateAsc(any(), any());
        verify(repository, never()).deleteAllByDataSource(any());
    }

    private WearableDailyRecord record(LocalDate date, WearableDataSource source) {
        return new WearableDailyRecord(new WearableDailyMetrics(
                date, source, "测试设备", null, null, "Asia/Shanghai",
                7.0, 1.2, 4.2, 1.6, 20, 2, 80,
                60, 70, 120, 8_000, 40, 300.0
        ));
    }
}
