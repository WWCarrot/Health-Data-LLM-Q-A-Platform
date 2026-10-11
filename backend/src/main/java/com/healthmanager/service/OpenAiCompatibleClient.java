package com.healthmanager.service;

import com.healthmanager.config.AiProperties;
import org.springframework.ai.chat.messages.SystemMessage;
import org.springframework.ai.chat.messages.UserMessage;
import org.springframework.ai.chat.model.ChatResponse;
import org.springframework.ai.chat.prompt.Prompt;
import org.springframework.ai.openai.OpenAiChatModel;
import org.springframework.ai.openai.OpenAiChatOptions;
import org.springframework.ai.openai.api.OpenAiApi;
import org.springframework.ai.model.tool.ToolCallingManager;
import org.springframework.http.HttpStatus;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.retry.support.RetryTemplate;
import org.springframework.stereotype.Service;
import org.springframework.web.client.DefaultResponseErrorHandler;
import org.springframework.web.client.ResourceAccessException;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;
import org.springframework.web.client.RestClientResponseException;
import org.springframework.web.reactive.function.client.WebClient;

import io.micrometer.observation.ObservationRegistry;

import java.net.SocketTimeoutException;
import java.time.Duration;
import java.util.List;

@Service
public class OpenAiCompatibleClient implements AiProviderClient {
    private final AiProperties aiProperties;

    public OpenAiCompatibleClient(AiProperties aiProperties) {
        this.aiProperties = aiProperties;
    }

    @Override
    public String chat(String systemPrompt, String question, String context) {
        String userPrompt = "用户问题：\n" + question
                + "\n\n<health-data>\n" + context + "\n</health-data>";

        try {
            ChatResponse response = createClient().call(new Prompt(
                    List.of(new SystemMessage(systemPrompt), new UserMessage(userPrompt)),
                    OpenAiChatOptions.builder()
                            .model(aiProperties.getModel().trim())
                            .temperature(clampTemperature(aiProperties.getTemperature()))
                            .maxTokens(clampMaxTokens(aiProperties.getMaxTokens()))
                            .build()
            ));
            return extractAnswer(response);
        } catch (RestClientResponseException exception) {
            if (exception.getStatusCode().value() == 429) {
                throw new AiServiceException(HttpStatus.SERVICE_UNAVAILABLE, "AI_RATE_LIMITED",
                        "AI 服务当前请求过多，请稍后重试");
            }
            throw new AiServiceException(HttpStatus.BAD_GATEWAY, "AI_PROVIDER_ERROR",
                    "AI 服务暂时无法完成请求");
        } catch (ResourceAccessException exception) {
            if (hasCause(exception, SocketTimeoutException.class)) {
                throw new AiServiceException(HttpStatus.GATEWAY_TIMEOUT, "AI_TIMEOUT",
                        "AI 服务响应超时，请稍后重试");
            }
            throw new AiServiceException(HttpStatus.BAD_GATEWAY, "AI_PROVIDER_ERROR",
                    "AI 服务暂时无法连接");
        } catch (RestClientException exception) {
            if (hasCause(exception, SocketTimeoutException.class)) {
                throw new AiServiceException(HttpStatus.GATEWAY_TIMEOUT, "AI_TIMEOUT",
                        "AI 服务响应超时，请稍后重试");
            }
            throw new AiServiceException(HttpStatus.BAD_GATEWAY, "AI_PROVIDER_ERROR",
                    "AI 服务暂时无法完成请求");
        }
    }

    private String extractAnswer(ChatResponse response) {
        if (response == null || response.getResults() == null || response.getResults().isEmpty()
                || response.getResult() == null || response.getResult().getOutput() == null) {
            throw new AiServiceException(HttpStatus.BAD_GATEWAY, "AI_INVALID_RESPONSE", "AI 服务返回格式无法识别");
        }
        String answer = response.getResult().getOutput().getText();
        answer = answer == null ? "" : answer.trim();
        if (answer.isBlank()) {
            throw new AiServiceException(HttpStatus.BAD_GATEWAY, "AI_EMPTY_RESPONSE", "AI 服务没有返回有效回答");
        }
        return answer;
    }

    private OpenAiChatModel createClient() {
        SimpleClientHttpRequestFactory requestFactory = new SimpleClientHttpRequestFactory();
        int timeoutMillis = Math.max(1_000, Math.min(120_000, aiProperties.getTimeoutSeconds() * 1_000));
        requestFactory.setConnectTimeout(Duration.ofMillis(timeoutMillis));
        requestFactory.setReadTimeout(Duration.ofMillis(timeoutMillis));

        OpenAiApi api = OpenAiApi.builder()
                .baseUrl(aiProperties.getBaseUrl().trim())
                .apiKey(aiProperties.getApiKey().trim())
                .completionsPath(normalizeCompletionsPath())
                .restClientBuilder(RestClient.builder().requestFactory(requestFactory))
                .webClientBuilder(WebClient.builder())
                .responseErrorHandler(new DefaultResponseErrorHandler())
                .build();

        return new OpenAiChatModel(
                api,
                OpenAiChatOptions.builder()
                        .model(aiProperties.getModel().trim())
                        .temperature(clampTemperature(aiProperties.getTemperature()))
                        .maxTokens(clampMaxTokens(aiProperties.getMaxTokens()))
                        .build(),
                ToolCallingManager.builder().build(),
                RetryTemplate.builder().maxAttempts(1).build(),
                ObservationRegistry.NOOP
        );
    }

    private String normalizeCompletionsPath() {
        String path = aiProperties.getChatCompletionsPath();
        if (path == null || path.isBlank()) {
            return "/chat/completions";
        }
        return path.startsWith("/") ? path : "/" + path;
    }

    private double clampTemperature(double temperature) {
        return Math.max(0.0, Math.min(1.0, temperature));
    }

    private int clampMaxTokens(int maxTokens) {
        return Math.max(1, Math.min(4_000, maxTokens));
    }

    private boolean hasCause(Throwable exception, Class<? extends Throwable> type) {
        Throwable current = exception;
        while (current != null) {
            if (type.isInstance(current)) {
                return true;
            }
            current = current.getCause();
        }
        return false;
    }
}
