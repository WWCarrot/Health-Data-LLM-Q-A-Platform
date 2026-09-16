package com.healthmanager.model;

public enum WearableDataSource {
    SIMULATED(0),
    FILE_IMPORT(1),
    PROVIDER_API(2);

    private final int priority;

    WearableDataSource(int priority) {
        this.priority = priority;
    }

    public int getPriority() {
        return priority;
    }
}
