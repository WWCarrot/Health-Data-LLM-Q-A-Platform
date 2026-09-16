package com.healthmanager.service;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.healthmanager.dto.WearableImportIssue;
import com.healthmanager.dto.WearableImportResponse;
import com.healthmanager.model.WearableDailyMetrics;
import com.healthmanager.model.WearableDailyRecord;
import com.healthmanager.model.WearableDataSource;
import com.healthmanager.repository.WearableDailyRecordRepository;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Paths;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

@Service
public class WearableImportService {
    private static final long MAX_FILE_BYTES = 10L * 1024 * 1024;
    private static final int MAX_RECORDS = 10_000;
    private static final int MAX_ERRORS = 100;
    private static final int MAX_WARNINGS = 50;
    private static final Map<String, String> FIELD_ALIASES = createFieldAliases();

    private final ObjectMapper objectMapper;
    private final WearableDailyRecordRepository wearableDailyRecordRepository;

    public WearableImportService(ObjectMapper objectMapper,
                                 WearableDailyRecordRepository wearableDailyRecordRepository) {
        this.objectMapper = objectMapper;
        this.wearableDailyRecordRepository = wearableDailyRecordRepository;
    }

    @Transactional
    public WearableImportResponse importFile(MultipartFile file) {
        if (file == null || file.isEmpty()) {
            throw new WearableImportException(HttpStatus.BAD_REQUEST, "请选择非空的 CSV 或 JSON 文件");
        }
        if (file.getSize() > MAX_FILE_BYTES) {
            throw new WearableImportException(HttpStatus.PAYLOAD_TOO_LARGE, "文件大小不能超过 10 MB");
        }

        String fileName = safeFileName(file.getOriginalFilename());
        String extension = extensionOf(fileName);
        if (!extension.equals("csv") && !extension.equals("json")) {
            throw new WearableImportException(HttpStatus.UNSUPPORTED_MEDIA_TYPE, "仅支持 .csv 和 .json 文件");
        }

        byte[] content;
        try {
            content = file.getBytes();
        } catch (IOException exception) {
            throw new WearableImportException(HttpStatus.BAD_REQUEST, "无法读取上传文件");
        }
        String fileHash = sha256(content);
        ParsedFile parsedFile = extension.equals("csv") ? parseCsv(content) : parseJson(content);
        List<WearableImportIssue> errors = new ArrayList<>();
        List<String> warnings = new ArrayList<>(parsedFile.warnings());
        Map<LocalDate, WearableDailyMetrics> latestByDate = new LinkedHashMap<>();
        int skipped = 0;

        for (ParsedRow row : parsedFile.rows()) {
            try {
                WearableDailyMetrics metrics = toMetrics(row.values(), fileHash);
                if (latestByDate.put(metrics.recordDate(), metrics) != null) {
                    addWarning(warnings, "第 " + row.rowNumber() + " 行与前面记录日期重复，已采用最后一行");
                }
            } catch (RowValidationException exception) {
                skipped++;
                addError(errors, new WearableImportIssue(row.rowNumber(), exception.field, exception.getMessage()));
            }
        }

        if (latestByDate.isEmpty()) {
            if (!errors.isEmpty()) {
                return new WearableImportResponse(fileName, 0, 0, skipped, errors, warnings);
            }
            throw new WearableImportException(HttpStatus.UNPROCESSABLE_ENTITY, "文件中没有可导入的有效记录");
        }

        int imported = 0;
        int updated = 0;
        for (WearableDailyMetrics metrics : latestByDate.values()) {
            WearableDailyRecord existing = wearableDailyRecordRepository.findByRecordDate(metrics.recordDate())
                    .orElse(null);
            if (existing != null && existing.getDataSource() != null
                    && existing.getDataSource().getPriority() > WearableDataSource.FILE_IMPORT.getPriority()) {
                skipped++;
                addWarning(warnings, metrics.recordDate() + " 已有更高优先级数据，已跳过文件记录");
                continue;
            }
            if (existing == null) {
                wearableDailyRecordRepository.save(new WearableDailyRecord(metrics));
                imported++;
            } else {
                existing.update(metrics);
                wearableDailyRecordRepository.save(existing);
                updated++;
            }
        }

        return new WearableImportResponse(fileName, imported, updated, skipped, errors, warnings);
    }

    private ParsedFile parseCsv(byte[] content) {
        String text = new String(content, StandardCharsets.UTF_8);
        if (!text.isEmpty() && text.charAt(0) == '\uFEFF') {
            text = text.substring(1);
        }
        List<List<String>> rows = parseCsvRows(text);
        if (rows.isEmpty() || rows.get(0).stream().allMatch(value -> value == null || value.isBlank())) {
            throw new WearableImportException(HttpStatus.BAD_REQUEST, "CSV 文件缺少表头");
        }

        List<String> headerMappings = new ArrayList<>();
        Set<String> seenCanonicalFields = new java.util.HashSet<>();
        List<String> warnings = new ArrayList<>();
        for (String header : rows.get(0)) {
            String canonical = FIELD_ALIASES.get(normalizeKey(header));
            if (canonical != null && !seenCanonicalFields.add(canonical)) {
                throw new WearableImportException(HttpStatus.BAD_REQUEST, "CSV 表头存在重复字段: " + header);
            }
            if (canonical == null && header != null && !header.isBlank()) {
                addWarning(warnings, "未识别的字段已忽略: " + header.trim());
            }
            headerMappings.add(canonical);
        }
        if (!seenCanonicalFields.contains("recordDate")) {
            throw new WearableImportException(HttpStatus.BAD_REQUEST, "CSV 必须包含 recordDate 或日期字段");
        }
        if (rows.size() - 1 > MAX_RECORDS) {
            throw new WearableImportException(HttpStatus.PAYLOAD_TOO_LARGE, "单个文件最多支持 10,000 条记录");
        }

        List<ParsedRow> parsedRows = new ArrayList<>();
        for (int index = 1; index < rows.size(); index++) {
            List<String> values = rows.get(index);
            Map<String, String> row = new LinkedHashMap<>();
            for (int column = 0; column < headerMappings.size(); column++) {
                String canonical = headerMappings.get(column);
                if (canonical != null) {
                    row.put(canonical, column < values.size() ? values.get(column) : "");
                }
            }
            parsedRows.add(new ParsedRow(index + 1, row));
        }
        return new ParsedFile(parsedRows, warnings);
    }

    private ParsedFile parseJson(byte[] content) {
        JsonNode root;
        try {
            root = objectMapper.readTree(content);
        } catch (IOException exception) {
            throw new WearableImportException(HttpStatus.BAD_REQUEST, "JSON 文件格式无效");
        }
        JsonNode records = root != null && root.isArray() ? root : root == null ? null : root.get("records");
        if (records == null || !records.isArray()) {
            throw new WearableImportException(HttpStatus.BAD_REQUEST, "JSON 须为数组或包含 records 数组");
        }
        if (records.size() > MAX_RECORDS) {
            throw new WearableImportException(HttpStatus.PAYLOAD_TOO_LARGE, "单个文件最多支持 10,000 条记录");
        }

        List<ParsedRow> parsedRows = new ArrayList<>();
        List<String> warnings = new ArrayList<>();
        for (int index = 0; index < records.size(); index++) {
            JsonNode item = records.get(index);
            Map<String, String> row = new LinkedHashMap<>();
            if (item != null && item.isObject()) {
                item.fieldNames().forEachRemaining(field -> {
                    String canonical = FIELD_ALIASES.get(normalizeKey(field));
                    if (canonical == null) {
                        addWarning(warnings, "未识别的字段已忽略: " + field);
                    } else {
                        JsonNode value = item.get(field);
                        row.put(canonical, value == null || value.isNull() ? "" : value.asText());
                    }
                });
            }
            parsedRows.add(new ParsedRow(index + 1, row));
        }
        return new ParsedFile(parsedRows, warnings);
    }

    private WearableDailyMetrics toMetrics(Map<String, String> values, String fileHash) {
        LocalDate recordDate = parseDate(values, "recordDate");
        Double sleepHours = parseDouble(values, "sleepHours");
        Double deepSleepHours = parseDouble(values, "deepSleepHours");
        Double lightSleepHours = parseDouble(values, "lightSleepHours");
        Double remSleepHours = parseDouble(values, "remSleepHours");
        Integer awakeMinutes = parseInteger(values, "awakeMinutes");
        Integer awakeCount = parseInteger(values, "awakeCount");
        Integer sleepScore = parseInteger(values, "sleepScore");
        Integer restingHeartRate = parseInteger(values, "restingHeartRate");
        Integer averageHeartRate = parseInteger(values, "averageHeartRate");
        Integer maximumHeartRate = parseInteger(values, "maximumHeartRate");
        Integer steps = parseInteger(values, "steps");
        Integer activeMinutes = parseInteger(values, "activeMinutes");
        Double caloriesKcal = parseDouble(values, "caloriesKcal");

        if (recordDate == null) {
            throw new RowValidationException("recordDate", "日期不能为空，且必须使用 yyyy-MM-dd 格式");
        }
        if (sleepHours == null && deepSleepHours == null && lightSleepHours == null && remSleepHours == null
                && awakeMinutes == null && awakeCount == null && sleepScore == null
                && restingHeartRate == null && averageHeartRate == null && maximumHeartRate == null
                && steps == null && activeMinutes == null && caloriesKcal == null) {
            throw new RowValidationException("record", "除日期外至少需要一个健康指标");
        }

        validateNonNegative("sleepHours", sleepHours);
        validateNonNegative("deepSleepHours", deepSleepHours);
        validateNonNegative("lightSleepHours", lightSleepHours);
        validateNonNegative("remSleepHours", remSleepHours);
        validateNonNegative("awakeMinutes", awakeMinutes);
        validateNonNegative("awakeCount", awakeCount);
        validateRange("sleepScore", sleepScore, 0, 100);
        validateRange("restingHeartRate", restingHeartRate, 20, 250);
        validateRange("averageHeartRate", averageHeartRate, 20, 250);
        validateRange("maximumHeartRate", maximumHeartRate, 20, 250);
        validateRange("steps", steps, 0, 1_000_000);
        validateRange("activeMinutes", activeMinutes, 0, 1_440);
        validateRange("caloriesKcal", caloriesKcal, 0, 20_000);

        String timezone = value(values, "timezone");
        return new WearableDailyMetrics(
                recordDate,
                WearableDataSource.FILE_IMPORT,
                value(values, "sourceDevice"),
                value(values, "sourceRecordId"),
                fileHash,
                timezone == null ? ZoneId.systemDefault().getId() : timezone,
                sleepHours,
                deepSleepHours,
                lightSleepHours,
                remSleepHours,
                awakeMinutes,
                awakeCount,
                sleepScore,
                restingHeartRate,
                averageHeartRate,
                maximumHeartRate,
                steps,
                activeMinutes,
                caloriesKcal
        );
    }

    private LocalDate parseDate(Map<String, String> values, String field) {
        String raw = value(values, field);
        if (raw == null) {
            return null;
        }
        try {
            return LocalDate.parse(raw);
        } catch (DateTimeParseException exception) {
            throw new RowValidationException(field, "日期必须使用 yyyy-MM-dd 格式");
        }
    }

    private Double parseDouble(Map<String, String> values, String field) {
        String raw = value(values, field);
        if (raw == null) {
            return null;
        }
        try {
            double value = Double.parseDouble(raw);
            if (!Double.isFinite(value)) {
                throw new NumberFormatException();
            }
            return value;
        } catch (NumberFormatException exception) {
            throw new RowValidationException(field, "必须是有效数字");
        }
    }

    private Integer parseInteger(Map<String, String> values, String field) {
        String raw = value(values, field);
        if (raw == null) {
            return null;
        }
        try {
            return Integer.valueOf(raw);
        } catch (NumberFormatException exception) {
            throw new RowValidationException(field, "必须是整数");
        }
    }

    private void validateNonNegative(String field, Number value) {
        if (value != null && value.doubleValue() < 0) {
            throw new RowValidationException(field, "不能小于 0");
        }
    }

    private void validateRange(String field, Number value, double minimum, double maximum) {
        if (value != null && (value.doubleValue() < minimum || value.doubleValue() > maximum)) {
            throw new RowValidationException(field, "数值必须在 " + minimum + " 到 " + maximum + " 之间");
        }
    }

    private String value(Map<String, String> values, String field) {
        String value = values.get(field);
        return value == null || value.isBlank() ? null : value.trim();
    }

    private List<List<String>> parseCsvRows(String text) {
        List<List<String>> rows = new ArrayList<>();
        List<String> row = new ArrayList<>();
        StringBuilder value = new StringBuilder();
        boolean inQuotes = false;
        for (int index = 0; index < text.length(); index++) {
            char character = text.charAt(index);
            if (inQuotes) {
                if (character == '"') {
                    if (index + 1 < text.length() && text.charAt(index + 1) == '"') {
                        value.append('"');
                        index++;
                    } else {
                        inQuotes = false;
                    }
                } else {
                    value.append(character);
                }
            } else if (character == '"') {
                inQuotes = true;
            } else if (character == ',') {
                row.add(value.toString());
                value.setLength(0);
            } else if (character == '\r' || character == '\n') {
                row.add(value.toString());
                value.setLength(0);
                if (!row.stream().allMatch(item -> item == null || item.isBlank())) {
                    rows.add(row);
                }
                row = new ArrayList<>();
                if (character == '\r' && index + 1 < text.length() && text.charAt(index + 1) == '\n') {
                    index++;
                }
            } else {
                value.append(character);
            }
        }
        if (inQuotes) {
            throw new WearableImportException(HttpStatus.BAD_REQUEST, "CSV 文件包含未闭合的引号");
        }
        if (!row.isEmpty() || value.length() > 0) {
            row.add(value.toString());
            if (!row.stream().allMatch(item -> item == null || item.isBlank())) {
                rows.add(row);
            }
        }
        return rows;
    }

    private String safeFileName(String originalFilename) {
        if (originalFilename == null || originalFilename.isBlank()) {
            return "uploaded-file";
        }
        return Paths.get(originalFilename).getFileName().toString();
    }

    private String extensionOf(String fileName) {
        int dot = fileName.lastIndexOf('.');
        return dot < 0 ? "" : fileName.substring(dot + 1).toLowerCase(Locale.ROOT);
    }

    private String normalizeKey(String value) {
        return value == null ? "" : value.trim().replace("\uFEFF", "")
                .replaceAll("[\\s_\\-]", "").toLowerCase(Locale.ROOT);
    }

    private String sha256(byte[] content) {
        try {
            return java.util.HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(content));
        } catch (NoSuchAlgorithmException exception) {
            throw new IllegalStateException("SHA-256 不可用", exception);
        }
    }

    private void addError(List<WearableImportIssue> errors, WearableImportIssue issue) {
        if (errors.size() < MAX_ERRORS) {
            errors.add(issue);
        }
    }

    private void addWarning(List<String> warnings, String warning) {
        if (warnings.size() < MAX_WARNINGS) {
            warnings.add(warning);
        }
    }

    private static Map<String, String> createFieldAliases() {
        Map<String, String> aliases = new LinkedHashMap<>();
        addAliases(aliases, "recordDate", "recordDate", "record_date", "date", "日期");
        addAliases(aliases, "sourceDevice", "sourceDevice", "source_device", "device", "设备");
        addAliases(aliases, "sourceRecordId", "sourceRecordId", "source_record_id", "recordId", "记录编号");
        addAliases(aliases, "timezone", "timezone", "time_zone", "时区");
        addAliases(aliases, "sleepHours", "sleepHours", "sleep_hours", "sleepDurationHours", "睡眠时长", "睡眠小时");
        addAliases(aliases, "deepSleepHours", "deepSleepHours", "deep_sleep_hours", "深睡", "深睡时长");
        addAliases(aliases, "lightSleepHours", "lightSleepHours", "light_sleep_hours", "浅睡", "浅睡时长");
        addAliases(aliases, "remSleepHours", "remSleepHours", "rem_sleep_hours", "remSleep", "快速眼动");
        addAliases(aliases, "awakeMinutes", "awakeMinutes", "awake_minutes", "awakeDuration", "清醒分钟");
        addAliases(aliases, "awakeCount", "awakeCount", "awake_count", "awakenings", "清醒次数");
        addAliases(aliases, "sleepScore", "sleepScore", "sleep_score", "睡眠评分");
        addAliases(aliases, "restingHeartRate", "restingHeartRate", "resting_heart_rate", "restingHr", "静息心率");
        addAliases(aliases, "averageHeartRate", "averageHeartRate", "average_heart_rate", "averageHr", "平均心率");
        addAliases(aliases, "maximumHeartRate", "maximumHeartRate", "maximum_heart_rate", "maxHeartRate", "最高心率");
        addAliases(aliases, "steps", "steps", "stepCount", "步数");
        addAliases(aliases, "activeMinutes", "activeMinutes", "active_minutes", "运动分钟");
        addAliases(aliases, "caloriesKcal", "caloriesKcal", "calories_kcal", "calories", "热量", "卡路里");
        return Map.copyOf(aliases);
    }

    private static void addAliases(Map<String, String> aliases, String canonical, String... values) {
        for (String value : values) {
            aliases.put(value.trim().replaceAll("[\\s_\\-]", "").toLowerCase(Locale.ROOT), canonical);
        }
    }

    private record ParsedFile(List<ParsedRow> rows, List<String> warnings) {
    }

    private record ParsedRow(int rowNumber, Map<String, String> values) {
    }

    private static class RowValidationException extends RuntimeException {
        private final String field;

        private RowValidationException(String field, String message) {
            super(message);
            this.field = field;
        }
    }
}
