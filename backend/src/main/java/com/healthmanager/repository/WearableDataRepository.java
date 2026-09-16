package com.healthmanager.repository;

import com.healthmanager.model.WearableData;
import org.springframework.data.jpa.repository.JpaRepository;

import java.time.LocalDate;
import java.util.List;
import java.util.Optional;

public interface WearableDataRepository extends JpaRepository<WearableData, Long> {
    List<WearableData> findByRecordDateBetweenOrderByRecordDateAsc(LocalDate startDate, LocalDate endDate);

    Optional<WearableData> findByRecordDate(LocalDate recordDate);

    Optional<WearableData> findTopByOrderByRecordDateAsc();
}
