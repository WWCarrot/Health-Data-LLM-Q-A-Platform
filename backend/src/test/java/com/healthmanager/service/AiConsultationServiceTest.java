package com.healthmanager.service;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.healthmanager.config.AiProperties;
import com.healthmanager.dto.DailyDashboardItem;
import com.healthmanager.dto.DashboardResponse;
import com.healthmanager.dto.HealthWarning;
import com.healthmanager.dto.AiConsultRequest;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import java.time.LocalDate;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

class AiConsultationServiceTest {
    private HealthDashboardService dashboardService;
    private AiProviderClient providerClient;
    private AiProperties properties;
    private AiConsultationService service;

    @BeforeEach
    void setUp() {
        dashboardService = mock(HealthDashboardService.class);
        providerClient = mock(AiProviderClient.class);
        properties = new AiProperties();
        properties.setEnabled(true);
        properties.setProvider("deepseek");
        properties.setBaseUrl("https://api.deepseek.com");
        properties.setApiKey("test-key");
        properties.setModel("deepseek-chat");
        service = new AiConsultationService(new ObjectMapper().findAndRegisterModules(),
                dashboardService, properties, providerClient);
    }

    @Test
    void successfulConsultationUsesDashboardContextAndDefaultDays() {
        LocalDate date = LocalDate.of(2026, 9, 15);
        DashboardResponse dashboard = new DashboardResponse(
                List.of(new DailyDashboardItem(
                        date, "FILE_IMPORT", "测试设备", 7.5, null, null, null,
                        null, null, 82, 58, 72, 110, 70.0, 2, 30,
                        8_000, 40, 320.0
                )),
                new HealthWarning("NORMAL", "状态平稳", "无明显风险", "保持规律作息")
        );
        when(dashboardService.getDashboard(14)).thenReturn(dashboard);
        when(providerClient.chat(anyString(), eq("我今天适合运动吗？"), anyString()))
                .thenReturn("建议先进行中等强度运动，并观察身体感受。");

        var response = service.consult(new AiConsultRequest("我今天适合运动吗？", null));

        assertThat(response.answer()).contains("中等强度");
        assertThat(response.provider()).isEqualTo("deepseek");
        assertThat(response.model()).isEqualTo("deepseek-chat");
        assertThat(response.dataStartDate()).isEqualTo(date);
        assertThat(response.dataEndDate()).isEqualTo(date);
        assertThat(response.recordCount()).isEqualTo(1);
        assertThat(response.disclaimer()).contains("不能替代医生诊断");
        verify(dashboardService).getDashboard(14);
        ArgumentCaptor<String> contextCaptor = ArgumentCaptor.forClass(String.class);
        verify(providerClient).chat(anyString(), eq("我今天适合运动吗？"), contextCaptor.capture());
        assertThat(contextCaptor.getValue()).contains("2026");
    }

    @Test
    void missingConfigurationFailsWithoutCallingProvider() {
        properties.setEnabled(false);

        assertThatThrownBy(() -> service.consult(new AiConsultRequest("给我建议", 7)))
                .isInstanceOf(AiServiceException.class)
                .satisfies(exception -> assertThat(((AiServiceException) exception).getCode())
                        .isEqualTo("AI_NOT_CONFIGURED"));
        verifyNoInteractions(dashboardService, providerClient);
    }

    @Test
    void providerErrorsAreNotReplacedWithFakeAnswers() {
        when(dashboardService.getDashboard(7)).thenReturn(
                new DashboardResponse(List.of(), new HealthWarning("INFO", "数据不足", "", "")));
        doThrow(new AiServiceException(org.springframework.http.HttpStatus.GATEWAY_TIMEOUT,
                "AI_TIMEOUT", "AI 服务响应超时，请稍后重试"))
                .when(providerClient).chat(anyString(), eq("测试超时"), anyString());

        assertThatThrownBy(() -> service.consult(new AiConsultRequest("测试超时", 7)))
                .isInstanceOf(AiServiceException.class)
                .hasMessageContaining("超时");
    }
}
