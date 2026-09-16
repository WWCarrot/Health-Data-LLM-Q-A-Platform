package com.healthmanager.dto;

import java.util.List;

public record DashboardResponse(
        List<DailyDashboardItem> records,
        HealthWarning warning
) {
}
