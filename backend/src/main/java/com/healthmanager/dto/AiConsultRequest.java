package com.healthmanager.dto;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public record AiConsultRequest(
        @NotBlank(message = "问题不能为空")
        @Size(max = 1000, message = "问题不能超过 1000 个字符")
        String question,
        @Min(value = 7, message = "数据范围不能少于 7 天")
        @Max(value = 90, message = "数据范围不能超过 90 天")
        Integer days
) {
}
