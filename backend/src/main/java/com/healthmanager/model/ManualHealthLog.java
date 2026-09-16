package com.healthmanager.model;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import java.time.LocalDate;

@Entity
@Table(name = "manual_health_log")
public class ManualHealthLog {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "record_date", nullable = false, unique = true)
    private LocalDate recordDate;

    @Column(nullable = false)
    private Double weightKg;

    @Column(nullable = false)
    private Integer exerciseIntensity;

    @Column(nullable = false)
    private Integer exerciseMinutes;

    protected ManualHealthLog() {
    }

    public ManualHealthLog(LocalDate recordDate, Double weightKg, Integer exerciseIntensity, Integer exerciseMinutes) {
        this.recordDate = recordDate;
        this.weightKg = weightKg;
        this.exerciseIntensity = exerciseIntensity;
        this.exerciseMinutes = exerciseMinutes;
    }

    public Long getId() {
        return id;
    }

    public LocalDate getRecordDate() {
        return recordDate;
    }

    public Double getWeightKg() {
        return weightKg;
    }

    public Integer getExerciseIntensity() {
        return exerciseIntensity;
    }

    public Integer getExerciseMinutes() {
        return exerciseMinutes;
    }

    public void update(Double weightKg, Integer exerciseIntensity, Integer exerciseMinutes) {
        this.weightKg = weightKg;
        this.exerciseIntensity = exerciseIntensity;
        this.exerciseMinutes = exerciseMinutes;
    }
}

