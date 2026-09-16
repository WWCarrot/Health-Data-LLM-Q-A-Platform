package com.healthmanager.repository;

import com.healthmanager.model.WearableDailyRecord;
import com.healthmanager.model.WearableDataSource;
import org.springframework.data.jpa.repository.JpaRepository;

import java.time.LocalDate;
import java.util.Collection;
import java.util.List;
import java.util.Optional;

public interface WearableDailyRecordRepository extends JpaRepository<WearableDailyRecord, Long> {
    List<WearableDailyRecord> findByRecordDateBetweenOrderByRecordDateAsc(LocalDate startDate, LocalDate endDate);

    Optional<WearableDailyRecord> findByRecordDate(LocalDate recordDate);

    Optional<WearableDailyRecord> findTopByOrderByRecordDateAsc();

    boolean existsByDataSourceIn(Collection<WearableDataSource> dataSources);

    long deleteAllByDataSource(WearableDataSource dataSource);
}
