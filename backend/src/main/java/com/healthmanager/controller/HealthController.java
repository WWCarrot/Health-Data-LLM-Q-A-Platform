package com.healthmanager.controller;

import com.healthmanager.dto.AiConsultRequest;
import com.healthmanager.dto.AiConsultResponse;
import com.healthmanager.dto.DashboardResponse;
import com.healthmanager.dto.ManualHealthLogRequest;
import com.healthmanager.dto.WearableImportResponse;
import com.healthmanager.service.AiConsultationService;
import com.healthmanager.service.HealthDashboardService;
import com.healthmanager.service.WearableImportService;
import com.healthmanager.service.WearableSimulationService;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RequestPart;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

@RestController
@RequestMapping
public class HealthController {
    private final HealthDashboardService healthDashboardService;
    private final WearableSimulationService wearableSimulationService;
    private final WearableImportService wearableImportService;
    private final AiConsultationService aiConsultationService;

    public HealthController(HealthDashboardService healthDashboardService,
                            WearableSimulationService wearableSimulationService,
                            WearableImportService wearableImportService,
                            AiConsultationService aiConsultationService) {
        this.healthDashboardService = healthDashboardService;
        this.wearableSimulationService = wearableSimulationService;
        this.wearableImportService = wearableImportService;
        this.aiConsultationService = aiConsultationService;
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

    @PostMapping("/ai/consult")
    public AiConsultResponse consult(@Valid @RequestBody AiConsultRequest request) {
        return aiConsultationService.consult(request);
    }

    @PostMapping(value = "/wearable-data/import", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public WearableImportResponse importWearableData(@RequestPart("file") MultipartFile file) {
        return wearableImportService.importFile(file);
    }

    @PostMapping("/wearable-data/regenerate")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void regenerateWearableData(@RequestParam(defaultValue = "14") int days) {
        wearableSimulationService.regenerate(days);
    }
}
