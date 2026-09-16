package com.healthmanager.config;

import org.sqlite.SQLiteDataSource;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import javax.sql.DataSource;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

@Configuration
public class SqliteDataSourceConfig {
    @Bean
    DataSource dataSource() throws IOException {
        Path workingDirectory = Path.of(System.getProperty("user.dir")).toAbsolutePath().normalize();
        Path projectRoot = workingDirectory.getFileName().toString().equals("backend")
                ? workingDirectory.getParent()
                : workingDirectory;
        Path databasePath = projectRoot.resolve("data").resolve("health-manager.db");
        Files.createDirectories(databasePath.getParent());

        SQLiteDataSource dataSource = new SQLiteDataSource();
        dataSource.setUrl("jdbc:sqlite:" + databasePath.toString().replace('\\', '/'));
        return dataSource;
    }
}
