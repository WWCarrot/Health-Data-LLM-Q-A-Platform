package com.healthmanager.dto;

import java.util.List;

public record WearableImportResponse(
        String fileName,
        int imported,
        int updated,
        int skipped,
        List<WearableImportIssue> errors,
        List<String> warnings
) {
}
