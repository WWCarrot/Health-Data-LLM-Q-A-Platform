package com.healthmanager.repository;

import com.healthmanager.model.ManualHealthLog;
import org.springframework.data.jpa.repository.JpaRepository;

import java.time.LocalDate;
import java.util.List;
import java.util.Optional;

public interface ManualHealthLogRepository extends JpaRepository<ManualHealthLog, Long> {
    List<ManualHealthLog> findByRecordDateBetweenOrderByRecordDateAsc(LocalDate startDate, LocalDate endDate);

    Optional<ManualHealthLog> findByRecordDate(LocalDate recordDate);
}

