package com.healthmanager.model;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import java.time.LocalDate;

@Entity
@Table(name = "wearable_data")
public class WearableData {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "record_date", nullable = false, unique = true)
    private LocalDate recordDate;

    @Column(nullable = false)
    private Double sleepHours;

    @Column(nullable = false)
    private Double deepSleepHours;

    @Column
    private Double lightSleepHours;

    @Column
    private Double remSleepHours;

    @Column
    private Integer awakeMinutes;

    @Column
    private Integer awakeCount;

    @Column(nullable = false)
    private Integer sleepScore;

    @Column(nullable = false)
    private Integer restingHeartRate;

    @Column(nullable = false)
    private Integer averageHeartRate;

    @Column(nullable = false)
    private Integer maximumHeartRate;

    protected WearableData() {
    }

    public WearableData(LocalDate recordDate, Double sleepHours, Double deepSleepHours, Double lightSleepHours,
                        Double remSleepHours, Integer awakeMinutes, Integer awakeCount, Integer sleepScore,
                        Integer restingHeartRate, Integer averageHeartRate, Integer maximumHeartRate) {
        this.recordDate = recordDate;
        this.sleepHours = sleepHours;
        this.deepSleepHours = deepSleepHours;
        this.lightSleepHours = lightSleepHours;
        this.remSleepHours = remSleepHours;
        this.awakeMinutes = awakeMinutes;
        this.awakeCount = awakeCount;
        this.sleepScore = sleepScore;
        this.restingHeartRate = restingHeartRate;
        this.averageHeartRate = averageHeartRate;
        this.maximumHeartRate = maximumHeartRate;
    }

    public Long getId() {
        return id;
    }

    public LocalDate getRecordDate() {
        return recordDate;
    }

    public Double getSleepHours() {
        return sleepHours;
    }

    public Double getDeepSleepHours() {
        return deepSleepHours;
    }

    public Double getLightSleepHours() {
        return lightSleepHours;
    }

    public Double getRemSleepHours() {
        return remSleepHours;
    }

    public Integer getAwakeMinutes() {
        return awakeMinutes;
    }

    public Integer getAwakeCount() {
        return awakeCount;
    }

    public Integer getSleepScore() {
        return sleepScore;
    }

    public Integer getRestingHeartRate() {
        return restingHeartRate;
    }

    public Integer getAverageHeartRate() {
        return averageHeartRate;
    }

    public Integer getMaximumHeartRate() {
        return maximumHeartRate;
    }
}
