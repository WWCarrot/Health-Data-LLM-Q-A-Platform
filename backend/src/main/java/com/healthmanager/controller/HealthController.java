package com.healthmanager.controller;

import com.healthmanager.dto.DashboardResponse;
import com.healthmanager.dto.ManualHealthLogRequest;
import com.healthmanager.service.HealthDashboardService;
import com.healthmanager.service.WearableSimulationService;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping
public class HealthController {
    private final HealthDashboardService healthDashboardService;
    private final WearableSimulationService wearableSimulationService;

    public HealthController(HealthDashboardService healthDashboardService,
                            WearableSimulationService wearableSimulationService) {
        this.healthDashboardService = healthDashboardService;
        this.wearableSimulationService = wearableSimulationService;
    }

    @GetMapping("/dashboard")
    public DashboardResponse dashboard(@RequestParam(defaultValue = "14") int days) {
        return healthDashboardService.getDashboard(days);
    }

    @PostMapping("/health-logs")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void saveManualLog(@Valid @RequestBody ManualHealthLogRequest request) {
        healthDashboardService.saveManualLog(request);
    }

    @PostMapping("/wearable-data/regenerate")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void regenerateWearableData(@RequestParam(defaultValue = "14") int days) {
        wearableSimulationService.regenerate(days);
    }
}
