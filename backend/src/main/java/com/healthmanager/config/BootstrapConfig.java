package com.healthmanager.config;

import com.healthmanager.service.WearableSimulationService;
import com.healthmanager.service.WearableDataMigrationService;
import org.springframework.boot.CommandLineRunner;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration
public class BootstrapConfig {
    @Bean
    CommandLineRunner loadDemoWearableData(WearableDataMigrationService migrationService,
                                           WearableSimulationService wearableSimulationService) {
        return args -> {
            migrationService.migrateLegacyData();
            wearableSimulationService.ensureInitialData();
        };
    }
}
