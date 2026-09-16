package com.healthmanager.service;

import org.springframework.http.HttpStatus;

public class WearableImportException extends RuntimeException {
    private final HttpStatus status;

    public WearableImportException(HttpStatus status, String message) {
        super(message);
        this.status = status;
    }

    public HttpStatus getStatus() {
        return status;
    }
}
