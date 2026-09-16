package com.healthmanager.model;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import java.time.LocalDate;

@Entity
@Table(name = "wearable_daily_record")
public class WearableDailyRecord {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "record_date", nullable = false, unique = true)
    private LocalDate recordDate;

    @Enumerated(EnumType.STRING)
    @Column(name = "data_source", nullable = false, length = 32)
    private WearableDataSource dataSource;

    @Column(name = "source_device", length = 120)
    private String sourceDevice;

    @Column(name = "source_record_id", length = 255)
    private String sourceRecordId;

    @Column(name = "source_file_hash", length = 64)
    private String sourceFileHash;

    @Column(length = 80)
    private String timezone;

    private Double sleepHours;
    private Double deepSleepHours;
    private Double lightSleepHours;
    private Double remSleepHours;
    private Integer awakeMinutes;
    private Integer awakeCount;
    private Integer sleepScore;
    private Integer restingHeartRate;
    private Integer averageHeartRate;
    private Integer maximumHeartRate;
    private Integer steps;
    private Integer activeMinutes;
    private Double caloriesKcal;

    protected WearableDailyRecord() {
    }

    public WearableDailyRecord(WearableDailyMetrics metrics) {
        update(metrics);
    }

    public void update(WearableDailyMetrics metrics) {
        this.recordDate = metrics.recordDate();
        this.dataSource = metrics.dataSource();
        this.sourceDevice = metrics.sourceDevice();
        this.sourceRecordId = metrics.sourceRecordId();
        this.sourceFileHash = metrics.sourceFileHash();
        this.timezone = metrics.timezone();
        this.sleepHours = metrics.sleepHours();
        this.deepSleepHours = metrics.deepSleepHours();
        this.lightSleepHours = metrics.lightSleepHours();
        this.remSleepHours = metrics.remSleepHours();
        this.awakeMinutes = metrics.awakeMinutes();
        this.awakeCount = metrics.awakeCount();
        this.sleepScore = metrics.sleepScore();
        this.restingHeartRate = metrics.restingHeartRate();
        this.averageHeartRate = metrics.averageHeartRate();
        this.maximumHeartRate = metrics.maximumHeartRate();
        this.steps = metrics.steps();
        this.activeMinutes = metrics.activeMinutes();
        this.caloriesKcal = metrics.caloriesKcal();
    }

    public Long getId() {
        return id;
    }

    public LocalDate getRecordDate() {
        return recordDate;
    }

    public WearableDataSource getDataSource() {
        return dataSource;
    }

    public String getSourceDevice() {
        return sourceDevice;
    }

    public String getSourceRecordId() {
        return sourceRecordId;
    }

    public String getSourceFileHash() {
        return sourceFileHash;
    }

    public String getTimezone() {
        return timezone;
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

    public Integer getSteps() {
        return steps;
    }

    public Integer getActiveMinutes() {
        return activeMinutes;
    }

    public Double getCaloriesKcal() {
        return caloriesKcal;
    }
}
