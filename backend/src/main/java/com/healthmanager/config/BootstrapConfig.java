package com.healthmanager.config;

import com.healthmanager.service.WearableSimulationService;
import org.springframework.boot.CommandLineRunner;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration
public class BootstrapConfig {
    @Bean
    CommandLineRunner loadDemoWearableData(WearableSimulationService wearableSimulationService) {
        return args -> wearableSimulationService.ensureInitialData();
    }
}

