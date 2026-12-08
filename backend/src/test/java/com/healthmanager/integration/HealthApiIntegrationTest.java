package com.healthmanager.integration;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.healthmanager.config.AiProperties;
import com.healthmanager.config.ApiExceptionHandler;
import com.healthmanager.config.BootstrapConfig;
import com.healthmanager.config.SqliteDataSourceConfig;
import com.healthmanager.controller.HealthController;
import com.healthmanager.model.ManualHealthLog;
import com.healthmanager.model.WearableDailyMetrics;
import com.healthmanager.model.WearableDailyRecord;
import com.healthmanager.model.WearableDataSource;
import com.healthmanager.repository.ManualHealthLogRepository;
import com.healthmanager.repository.WearableDailyRecordRepository;
import com.healthmanager.service.AiConsultationService;
import com.healthmanager.service.HealthDashboardService;
import com.healthmanager.service.OpenAiCompatibleClient;
import com.healthmanager.service.WearableImportService;
import com.healthmanager.service.WearableSimulationService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.sqlite.SQLiteDataSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.autoconfigure.EnableAutoConfiguration;
import org.springframework.boot.autoconfigure.domain.EntityScan;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.client.TestRestTemplate;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.context.ApplicationContext;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Import;
import org.springframework.core.io.ByteArrayResource;
import org.springframework.data.jpa.repository.config.EnableJpaRepositories;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.annotation.DirtiesContext;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.util.LinkedMultiValueMap;

import javax.sql.DataSource;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.time.LocalDate;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;

@SpringBootTest(classes = HealthApiIntegrationTest.IsolatedApplication.class,
        webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
        properties = "spring.config.location=classpath:/application-integration-test.yml")
@DirtiesContext(classMode = DirtiesContext.ClassMode.AFTER_CLASS)
class HealthApiIntegrationTest {
    private static final Path PROJECT_ROOT = projectRoot();
    private static final Path TEST_DIRECTORY = createTestDirectory();
    private static final Path DATABASE = TEST_DIRECTORY.resolve("isolated.db");
    private static final Path UPLOADS = TEST_DIRECTORY.resolve("uploads");

    @Autowired
    private TestRestTemplate http;
    @Autowired
    private DataSource dataSource;
    @Autowired
    private ApplicationContext applicationContext;
    @Autowired
    private WearableDailyRecordRepository wearableRepository;
    @Autowired
    private ManualHealthLogRepository manualRepository;
    @Autowired
    private JdbcTemplate jdbc;
    @Autowired
    private AiProperties aiProperties;
    @LocalServerPort
    private int port;

    @DynamicPropertySource
    static void runtimeDirectories(DynamicPropertyRegistry registry) {
        registry.add("spring.servlet.multipart.location", UPLOADS::toString);
        registry.add("server.tomcat.basedir", () -> TEST_DIRECTORY.resolve("tomcat").toString());
    }

    @BeforeEach
    void clearIsolatedRecords() {
        wearableRepository.deleteAll();
        manualRepository.deleteAll();
    }

    @Test
    void usesOnlyProjectLocalTestDatabaseWithoutProductionBootstrapOrSecrets() throws Exception {
        assertThat(applicationContext.getBeansOfType(SqliteDataSourceConfig.class)).isEmpty();
        assertThat(applicationContext.getBeansOfType(BootstrapConfig.class)).isEmpty();
        assertThat(applicationContext.getBeansOfType(DataSource.class)).hasSize(1);
        try (var connection = dataSource.getConnection()) {
            assertThat(connection.getMetaData().getURL())
                    .isEqualTo("jdbc:sqlite:" + DATABASE.toString().replace('\\', '/'));
        }
        assertThat(DATABASE).startsWith(PROJECT_ROOT.resolve("backend/target/integration-tests"));
        assertThat(DATABASE).isNotEqualTo(PROJECT_ROOT.resolve("data/health-manager.db"));
        assertThat(aiProperties.isEnabled()).isFalse();
        assertThat(aiProperties.getApiKey() == null || aiProperties.getApiKey().isBlank()).isTrue();
        assertThat(applicationContext.getEnvironment().getProperty("spring.config.import")).isNull();
        assertThat(wearableRepository.count()).isZero();
        assertThat(manualRepository.count()).isZero();
    }

    @Test
    void uploadsChineseBomCsvCommitsValidRowAndDisplaysItOnDashboard() {
        LocalDate date = LocalDate.now();
        String csv = "\uFEFF日期,睡眠时长,睡眠评分,步数,运动分钟\n"
                + date + ",7.5,82,8000,42\n"
                + date.minusDays(1) + ",bad-number,80,7000,30\n";

        JsonNode result = body(upload("learning.csv", csv), HttpStatus.OK);

        assertThat(result.path("imported").asInt()).isEqualTo(1);
        assertThat(result.path("updated").asInt()).isZero();
        assertThat(result.path("skipped").asInt()).isEqualTo(1);
        assertThat(result.path("errors").size()).isEqualTo(1);
        assertThat(result.path("errors").get(0).path("row").asInt()).isEqualTo(3);
        assertThat(result.path("errors").get(0).path("field").asText()).isEqualTo("sleepHours");
        assertThat(jdbc.queryForObject("SELECT steps FROM wearable_daily_record", Integer.class)).isEqualTo(8000);
        assertThat(wearableRepository.findByRecordDate(date).orElseThrow().getSourceFileHash()).hasSize(64);
        JsonNode record = dashboard(14).path("records").get(0);
        assertThat(record.path("recordDate").asText()).isEqualTo(date.toString());
        assertThat(record.path("dataSource").asText()).isEqualTo("FILE_IMPORT");
        assertThat(record.path("sleepHours").asDouble()).isEqualTo(7.5);
        assertThat(record.path("sleepScore").asInt()).isEqualTo(82);
        assertThat(record.path("steps").asInt()).isEqualTo(8000);
        assertThat(record.path("activeMinutes").asInt()).isEqualTo(42);
        assertThat(record.has("exerciseMinutes")).isFalse();
    }

    @Test
    void standardLearningTemplatesContainImportableSyntheticRecords() throws IOException {
        String csv = Files.readString(PROJECT_ROOT.resolve("docs/wearable-data-template.csv"), StandardCharsets.UTF_8);
        String csvDate = csv.lines().skip(1).findFirst().orElseThrow().split(",")[0];
        String json = Files.readString(PROJECT_ROOT.resolve("docs/wearable-data-template.json"), StandardCharsets.UTF_8);
        JsonNode examples = new ObjectMapper().readTree(json).path("records");
        assertThat(examples.size()).isEqualTo(1);
        String jsonDate = examples.get(0).path("recordDate").asText();
        assertThat(LocalDate.parse(csvDate)).isEqualTo(LocalDate.parse(jsonDate));
        String today = LocalDate.now().toString();

        JsonNode csvResult = body(upload("template.csv", csv.replace(csvDate, today)), HttpStatus.OK);
        JsonNode jsonResult = body(upload("template.json", json.replace(jsonDate, today)), HttpStatus.OK);

        assertThat(csvResult.path("imported").asInt()).isEqualTo(1);
        assertThat(csvResult.path("errors").size()).isZero();
        assertThat(jsonResult.path("updated").asInt()).isEqualTo(1);
        assertThat(jsonResult.path("errors").size()).isZero();
        assertThat(wearableRepository.count()).isEqualTo(1);
        JsonNode record = dashboard(14).path("records").get(0);
        assertThat(record.path("sourceDevice").asText()).isEqualTo("LearningBand");
        assertThat(record.path("steps").asInt()).isEqualTo(8000);
        assertThat(record.path("sleepHours").asDouble()).isEqualTo(7.5);
    }

    @Test
    void repeatedJsonImportUpdatesOneDateClearsOmittedMetricsAndPreservesManualRecord() {
        LocalDate date = LocalDate.now();
        assertThat(saveManual(date, 65.5, 3).getStatusCode()).isEqualTo(HttpStatus.NO_CONTENT);
        String json = "{\"records\":[{\"recordDate\":\"" + date
                + "\",\"sleepHours\":7.5,\"sleepScore\":82,\"steps\":8000,\"activeMinutes\":42}]}";
        assertThat(body(upload("learning.json", json), HttpStatus.OK).path("imported").asInt()).isEqualTo(1);
        assertThat(body(upload("learning.json", json), HttpStatus.OK).path("updated").asInt()).isEqualTo(1);

        JsonNode update = body(upload("steps.json", "[{\"recordDate\":\"" + date + "\",\"steps\":9000}]"), HttpStatus.OK);

        assertThat(update.path("imported").asInt()).isZero();
        assertThat(update.path("updated").asInt()).isEqualTo(1);
        assertThat(wearableRepository.count()).isEqualTo(1);
        assertThat(manualRepository.count()).isEqualTo(1);
        JsonNode record = dashboard(14).path("records").get(0);
        assertThat(record.path("steps").asInt()).isEqualTo(9000);
        assertThat(record.has("sleepHours")).isFalse();
        assertThat(record.has("sleepScore")).isFalse();
        assertThat(record.has("activeMinutes")).isFalse();
        assertThat(record.path("weightKg").asDouble()).isEqualTo(65.5);
        assertThat(record.path("exerciseMinutes").asInt()).isEqualTo(30);
        assertThat(record.path("exerciseIntensity").asInt()).isEqualTo(3);
        assertThat(dashboard(14).path("warning").path("level").asText()).isEqualTo("INFO");
    }

    @Test
    void manualOnlyDateAndWearableDateFormASortedUnionAndManualSaveIsAnUpdate() {
        LocalDate date = LocalDate.now();
        body(upload("steps.csv", "recordDate,steps\n" + date.minusDays(1) + ",8000\n"), HttpStatus.OK);
        assertThat(saveManual(date, 65.5, 3).getStatusCode()).isEqualTo(HttpStatus.NO_CONTENT);
        assertThat(saveManual(date, 66.0, 3).getStatusCode()).isEqualTo(HttpStatus.NO_CONTENT);

        JsonNode records = dashboard(14).path("records");

        assertThat(records.size()).isEqualTo(2);
        assertThat(records.get(0).path("recordDate").asText()).isEqualTo(date.minusDays(1).toString());
        assertThat(records.get(1).path("recordDate").asText()).isEqualTo(date.toString());
        assertThat(records.get(1).path("weightKg").asDouble()).isEqualTo(66.0);
        assertThat(records.get(1).has("dataSource")).isFalse();
        assertThat(records.get(1).has("sleepHours")).isFalse();
        assertThat(manualRepository.count()).isEqualTo(1);
        assertThat(dashboard(14).path("warning").path("level").asText()).isEqualTo("INFO");
    }

    @Test
    void historicalImportAppearsOnlyWhenRequestedDaysIncludeItsDate() {
        LocalDate date = LocalDate.now().minusDays(20);
        body(upload("history.json", "[{\"recordDate\":\"" + date + "\",\"steps\":8000}]"), HttpStatus.OK);

        assertThat(dashboard(7).path("records").size()).isZero();
        assertThat(dashboard(14).path("records").size()).isZero();
        assertThat(dashboard(30).path("records").size()).isEqualTo(1);
        assertThat(dashboard(90).path("records").get(0).path("recordDate").asText()).isEqualTo(date.toString());
    }

    @Test
    void structuralErrorsDoNotWriteOrModifyPreviouslyCommittedRecords() {
        LocalDate date = LocalDate.now();
        body(upload("valid.csv", "recordDate,steps\n" + date + ",8000\n"), HttpStatus.OK);

        JsonNode csvError = body(upload("broken.csv", "recordDate,steps\n" + date + ",9000\n\"unclosed"), HttpStatus.BAD_REQUEST);
        assertThat(csvError.path("code").asText()).isEqualTo("WEARABLE_IMPORT_ERROR");
        body(upload("broken.json", "[{\"recordDate\":\"" + date + "\",\"steps\":9000}"), HttpStatus.BAD_REQUEST);

        assertThat(wearableRepository.count()).isEqualTo(1);
        assertThat(jdbc.queryForObject("SELECT steps FROM wearable_daily_record", Integer.class)).isEqualTo(8000);
        assertThat(dashboard(14).path("records").get(0).path("steps").asInt()).isEqualTo(8000);
    }

    @Test
    void zeroValidRowsReturnIssueDetailsWithoutPretendingToWriteData() {
        JsonNode result = body(upload("invalid.csv", "recordDate,steps\nnot-a-date,8000\n"), HttpStatus.OK);

        assertThat(result.path("imported").asInt()).isZero();
        assertThat(result.path("updated").asInt()).isZero();
        assertThat(result.path("skipped").asInt()).isEqualTo(1);
        assertThat(result.path("errors").get(0).path("field").asText()).isEqualTo("recordDate");
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM wearable_daily_record", Integer.class)).isZero();
        assertThat(dashboard(14).path("records").size()).isZero();
    }

    @Test
    void providerSourceHasPriorityOverHttpFileImport() {
        LocalDate date = LocalDate.now();
        seedWearable(date, WearableDataSource.PROVIDER_API, 12000);

        JsonNode result = body(upload("steps.csv", "recordDate,steps\n" + date + ",8000\n"), HttpStatus.OK);

        assertThat(result.path("imported").asInt()).isZero();
        assertThat(result.path("updated").asInt()).isZero();
        assertThat(result.path("skipped").asInt()).isEqualTo(1);
        assertThat(result.path("warnings").size()).isEqualTo(1);
        assertThat(dashboard(14).path("records").get(0).path("steps").asInt()).isEqualTo(12000);
        assertThat(wearableRepository.findByRecordDate(date).orElseThrow().getDataSource()).isEqualTo(WearableDataSource.PROVIDER_API);
    }

    @Test
    void regenerateEndpointPreservesImportedAndProviderDatesInSQLite() {
        LocalDate date = LocalDate.now();
        body(upload("steps.csv", "recordDate,steps\n" + date + ",8000\n"), HttpStatus.OK);
        seedWearable(date.minusDays(1), WearableDataSource.PROVIDER_API, 12000);

        var response = http.postForEntity(url("/wearable-data/regenerate?days=30"), null, String.class);

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.NO_CONTENT);
        assertThat(wearableRepository.count()).isEqualTo(30);
        assertThat(wearableRepository.findByRecordDate(date).orElseThrow().getSteps()).isEqualTo(8000);
        assertThat(wearableRepository.findByRecordDate(date).orElseThrow().getDataSource()).isEqualTo(WearableDataSource.FILE_IMPORT);
        assertThat(wearableRepository.findByRecordDate(date.minusDays(1)).orElseThrow().getSteps()).isEqualTo(12000);
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM wearable_daily_record WHERE data_source = 'SIMULATED'", Integer.class)).isEqualTo(28);
    }

    @Test
    void realControllerValidationAndAiNotConfiguredKeepPublicErrorContracts() {
        JsonNode invalidManual = body(saveManual(LocalDate.now(), 65.5, 6), HttpStatus.BAD_REQUEST);
        assertThat(invalidManual.path("code").asText()).isEqualTo("VALIDATION_ERROR");
        assertThat(invalidManual.path("details").toString()).contains("exerciseIntensity");
        assertThat(manualRepository.count()).isZero();
        JsonNode invalidAi = body(http.postForEntity(url("/ai/consult"), Map.of("question", "", "days", 14), JsonNode.class), HttpStatus.BAD_REQUEST);
        assertThat(invalidAi.path("code").asText()).isEqualTo("VALIDATION_ERROR");
        JsonNode unconfigured = body(http.postForEntity(url("/ai/consult"), Map.of("question", "合成测试问题", "days", 14), JsonNode.class), HttpStatus.SERVICE_UNAVAILABLE);
        assertThat(unconfigured.path("code").asText()).isEqualTo("AI_NOT_CONFIGURED");
        assertThat(unconfigured.has("answer")).isFalse();
    }

    @Test
    void emptyFileIsRejectedAndMultipartTemporaryFilesAreCleaned() {
        JsonNode empty = body(upload("empty.csv", ""), HttpStatus.BAD_REQUEST);
        assertThat(empty.path("code").asText()).isEqualTo("WEARABLE_IMPORT_ERROR");
        body(upload("steps.csv", "recordDate,steps\n" + LocalDate.now() + ",8000\n"), HttpStatus.OK);

        await().atMost(Duration.ofSeconds(2)).untilAsserted(() -> {
            try (var temporaryFiles = Files.list(UPLOADS)) {
                assertThat(temporaryFiles.toList()).isEmpty();
            }
        });
    }

    @Test
    void databaseFailureRollsBackAllRowsAndReturnsSanitizedError() {
        jdbc.execute("CREATE TRIGGER reject_synthetic_steps BEFORE INSERT ON wearable_daily_record "
                + "WHEN NEW.steps = 999999 BEGIN SELECT RAISE(ABORT, 'synthetic write failure'); END");
        try {
            String csv = "recordDate,steps\n" + LocalDate.now().minusDays(1) + ",8000\n"
                    + LocalDate.now() + ",999999\n";

            JsonNode error = body(upload("rollback.csv", csv), HttpStatus.INTERNAL_SERVER_ERROR);

            assertThat(error.path("code").asText()).isEqualTo("INTERNAL_ERROR");
            assertThat(error.path("message").asText()).isEqualTo("服务器内部错误");
            assertThat(error.toString()).doesNotContain("synthetic write failure", "SQLiteException");
            assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM wearable_daily_record", Integer.class)).isZero();
            assertThat(dashboard(14).path("records").size()).isZero();
        } finally {
            jdbc.execute("DROP TRIGGER reject_synthetic_steps");
        }
    }

    private ResponseEntity<JsonNode> saveManual(LocalDate date, double weight, int intensity) {
        return http.postForEntity(url("/health-logs"), Map.of(
                "recordDate", date.toString(), "weightKg", weight,
                "exerciseIntensity", intensity, "exerciseMinutes", 30), JsonNode.class);
    }

    private ResponseEntity<JsonNode> upload(String fileName, String content) {
        var parts = new LinkedMultiValueMap<String, Object>();
        parts.add("file", new ByteArrayResource(content.getBytes(StandardCharsets.UTF_8)) {
            @Override
            public String getFilename() {
                return fileName;
            }
        });
        var headers = new HttpHeaders();
        headers.setContentType(MediaType.MULTIPART_FORM_DATA);
        return http.postForEntity(url("/wearable-data/import"), new HttpEntity<>(parts, headers), JsonNode.class);
    }

    private JsonNode dashboard(int days) {
        return body(http.getForEntity(url("/dashboard?days=" + days), JsonNode.class), HttpStatus.OK);
    }

    private JsonNode body(ResponseEntity<JsonNode> response, HttpStatus status) {
        assertThat(response.getStatusCode()).isEqualTo(status);
        assertThat(response.getBody()).isNotNull();
        return response.getBody();
    }

    private String url(String path) {
        return "http://127.0.0.1:" + port + "/api" + path;
    }

    private void seedWearable(LocalDate date, WearableDataSource source, int steps) {
        wearableRepository.save(new WearableDailyRecord(new WearableDailyMetrics(
                date, source, "合成设备", null, null, "Asia/Shanghai",
                8.0, null, null, null, null, null, 90,
                null, null, null, steps, 42, null)));
    }

    private static Path projectRoot() {
        Path working = Path.of(System.getProperty("user.dir")).toAbsolutePath().normalize();
        return working.getFileName().toString().equals("backend") ? working.getParent() : working;
    }

    private static Path createTestDirectory() {
        try {
            Path base = PROJECT_ROOT.resolve("backend/target/integration-tests");
            Files.createDirectories(base);
            Path directory = Files.createTempDirectory(base, "health-api-");
            Files.createDirectories(directory.resolve("uploads"));
            // SQLite JDBC extracts a native library; keep it in the project as well.
            System.setProperty("org.sqlite.tmpdir", directory.toString());
            return directory;
        } catch (IOException exception) {
            throw new IllegalStateException("Cannot create project-local integration test directory", exception);
        }
    }

    @Configuration(proxyBeanMethods = false)
    @EnableAutoConfiguration
    @EntityScan(basePackageClasses = ManualHealthLog.class)
    @EnableJpaRepositories(basePackageClasses = ManualHealthLogRepository.class)
    @EnableConfigurationProperties(AiProperties.class)
    @Import({HealthController.class, ApiExceptionHandler.class, HealthDashboardService.class,
            WearableImportService.class, WearableSimulationService.class,
            AiConsultationService.class, OpenAiCompatibleClient.class})
    static class IsolatedApplication {
        @Bean
        DataSource dataSource() {
            if (!DATABASE.startsWith(PROJECT_ROOT.resolve("backend/target/integration-tests"))) {
                throw new IllegalStateException("Test database is outside the project test directory");
            }
            SQLiteDataSource source = new SQLiteDataSource();
            source.setUrl("jdbc:sqlite:" + DATABASE.toString().replace('\\', '/'));
            return source;
        }
    }
}
