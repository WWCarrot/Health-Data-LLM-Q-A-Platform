package com.healthmanager.service;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.healthmanager.model.WearableDailyMetrics;
import com.healthmanager.model.WearableDailyRecord;
import com.healthmanager.model.WearableDataSource;
import com.healthmanager.repository.WearableDailyRecordRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockMultipartFile;

import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.util.HashMap;
import java.util.Map;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class WearableImportServiceTest {
    private WearableDailyRecordRepository repository;
    private WearableImportService service;
    private Map<LocalDate, WearableDailyRecord> stored;

    @BeforeEach
    void setUp() {
        repository = mock(WearableDailyRecordRepository.class);
        stored = new HashMap<>();
        when(repository.findByRecordDate(any())).thenAnswer(invocation ->
                Optional.ofNullable(stored.get(invocation.getArgument(0))));
        when(repository.save(any())).thenAnswer(invocation -> {
            WearableDailyRecord record = invocation.getArgument(0);
            stored.put(record.getRecordDate(), record);
            return record;
        });
        service = new WearableImportService(new ObjectMapper(), repository);
    }

    @Test
    void importsUtf8BomCsvWithChineseHeadersAndSkipsInvalidRows() {
        String csv = "\uFEFF日期,睡眠时长,睡眠评分,步数\n"
                + "2026-09-15,7.5,82,8000\n"
                + "2026-09-16,not-a-number,80,7000\n";
        MockMultipartFile file = multipart("health.csv", "text/csv", csv);

        var response = service.importFile(file);

        assertThat(response.fileName()).isEqualTo("health.csv");
        assertThat(response.imported()).isEqualTo(1);
        assertThat(response.updated()).isZero();
        assertThat(response.skipped()).isEqualTo(1);
        assertThat(response.errors()).singleElement()
                .satisfies(error -> {
                    assertThat(error.row()).isEqualTo(3);
                    assertThat(error.field()).isEqualTo("sleepHours");
                });
        assertThat(stored.get(LocalDate.of(2026, 9, 15)).getDataSource())
                .isEqualTo(WearableDataSource.FILE_IMPORT);
        assertThat(stored.get(LocalDate.of(2026, 9, 15)).getSourceFileHash()).hasSize(64);
    }

    @Test
    void importsJsonRecordsAndRepeatedImportIsIdempotentUpdate() {
        String json = "{\"records\":[{\"recordDate\":\"2026-09-15\","
                + "\"steps\":9000,\"activeMinutes\":42}]}";
        MockMultipartFile file = multipart("health.json", "application/json", json);

        var first = service.importFile(file);
        var second = service.importFile(file);

        assertThat(first.imported()).isEqualTo(1);
        assertThat(second.imported()).isZero();
        assertThat(second.updated()).isEqualTo(1);
        assertThat(stored.get(LocalDate.of(2026, 9, 15)).getSteps()).isEqualTo(9_000);
    }

    @Test
    void providerApiDataHasPriorityOverFileImport() {
        LocalDate date = LocalDate.of(2026, 9, 15);
        stored.put(date, new WearableDailyRecord(new WearableDailyMetrics(
                date, WearableDataSource.PROVIDER_API, "云端设备", null, null, "Asia/Shanghai",
                8.0, null, null, null, null, null, 90,
                null, null, null, 12_000, null, null
        )));

        var response = service.importFile(multipart(
                "health.csv", "text/csv", "recordDate,steps\n2026-09-15,8000\n"));

        assertThat(response.imported()).isZero();
        assertThat(response.updated()).isZero();
        assertThat(response.skipped()).isEqualTo(1);
        assertThat(stored.get(date).getDataSource()).isEqualTo(WearableDataSource.PROVIDER_API);
    }

    @Test
    void emptyFileIsRejectedBeforeDatabaseWrite() {
        MockMultipartFile file = new MockMultipartFile("file", "empty.csv", "text/csv", new byte[0]);

        assertThatThrownBy(() -> service.importFile(file))
                .isInstanceOf(WearableImportException.class)
                .hasMessageContaining("非空");
        verify(repository, never()).save(any());
    }

    @Test
    void invalidDateIsReturnedAsRowErrorWithoutDatabaseWrite() {
        var response = service.importFile(multipart(
                "health.csv", "text/csv", "recordDate,steps\n2026/09/15,8000\n"));

        assertThat(response.imported()).isZero();
        assertThat(response.skipped()).isEqualTo(1);
        assertThat(response.errors()).singleElement()
                .satisfies(error -> {
                    assertThat(error.row()).isEqualTo(2);
                    assertThat(error.field()).isEqualTo("recordDate");
                });
        verify(repository, never()).save(any());
    }

    @Test
    void oversizedFileIsRejectedBeforeReadingContent() {
        MockMultipartFile file = new MockMultipartFile(
                "file", "large.csv", "text/csv", new byte[10 * 1024 * 1024 + 1]);

        assertThatThrownBy(() -> service.importFile(file))
                .isInstanceOf(WearableImportException.class)
                .hasMessageContaining("10 MB");
        verify(repository, never()).save(any());
    }

    @Test
    void rootJsonArrayAndUnknownFieldsProduceWarning() {
        String json = "[{\"recordDate\":\"2026-09-15\",\"steps\":1000,\"unknown\":\"ignored\"}]";

        var response = service.importFile(multipart("health.json", "application/json", json));

        assertThat(response.imported()).isEqualTo(1);
        assertThat(response.warnings()).anyMatch(warning -> warning.contains("unknown"));
    }

    private MockMultipartFile multipart(String name, String contentType, String content) {
        return new MockMultipartFile("file", name, contentType, content.getBytes(StandardCharsets.UTF_8));
    }
}
