package com.healthmanager.dto;

public record WearableImportIssue(
        int row,
        String field,
        String message
) {
}
