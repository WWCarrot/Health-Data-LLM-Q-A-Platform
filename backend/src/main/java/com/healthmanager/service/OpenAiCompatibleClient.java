package com.healthmanager.service;

import com.fasterxml.jackson.databind.JsonNode;
import com.healthmanager.config.AiProperties;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.stereotype.Service;
import org.springframework.web.client.ResourceAccessException;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;
import org.springframework.web.client.RestClientResponseException;

import java.util.List;
import java.util.Map;

@Service
public class OpenAiCompatibleClient implements AiProviderClient {
    private final AiProperties aiProperties;

    public OpenAiCompatibleClient(AiProperties aiProperties) {
        this.aiProperties = aiProperties;
    }

    @Override
    public String chat(String systemPrompt, String question, String context) {
        RestClient client = createClient();
        String path = aiProperties.getChatCompletionsPath();
        if (path == null || path.isBlank()) {
            path = "/chat/completions";
        }
        if (!path.startsWith("/")) {
            path = "/" + path;
        }
        String userPrompt = "用户问题：\n" + question
                + "\n\n<health-data>\n" + context + "\n</health-data>";
        Map<String, Object> payload = Map.of(
                "model", aiProperties.getModel().trim(),
                "messages", List.of(
                        Map.of("role", "system", "content", systemPrompt),
                        Map.of("role", "user", "content", userPrompt)
                ),
                "temperature", Math.max(0.0, Math.min(1.0, aiProperties.getTemperature())),
                "max_tokens", Math.max(1, Math.min(4_000, aiProperties.getMaxTokens()))
        );

        try {
            JsonNode response = client.post()
                    .uri(path)
                    .header(HttpHeaders.AUTHORIZATION, "Bearer " + aiProperties.getApiKey().trim())
                    .contentType(MediaType.APPLICATION_JSON)
                    .body(payload)
                    .retrieve()
                    .body(JsonNode.class);
            return extractAnswer(response);
        } catch (RestClientResponseException exception) {
            if (exception.getStatusCode().value() == 429) {
                throw new AiServiceException(HttpStatus.SERVICE_UNAVAILABLE, "AI_RATE_LIMITED",
                        "AI 服务当前请求过多，请稍后重试");
            }
            throw new AiServiceException(HttpStatus.BAD_GATEWAY, "AI_PROVIDER_ERROR",
                    "AI 服务暂时无法完成请求");
        } catch (ResourceAccessException exception) {
            throw new AiServiceException(HttpStatus.GATEWAY_TIMEOUT, "AI_TIMEOUT",
                    "AI 服务响应超时，请稍后重试");
        } catch (RestClientException exception) {
            throw new AiServiceException(HttpStatus.BAD_GATEWAY, "AI_PROVIDER_ERROR",
                    "AI 服务暂时无法完成请求");
        }
    }

    private String extractAnswer(JsonNode response) {
        if (response == null) {
            throw new AiServiceException(HttpStatus.BAD_GATEWAY, "AI_EMPTY_RESPONSE", "AI 服务返回了空响应");
        }
        JsonNode choices = response.get("choices");
        if (choices == null || !choices.isArray() || choices.size() == 0) {
            throw new AiServiceException(HttpStatus.BAD_GATEWAY, "AI_INVALID_RESPONSE", "AI 服务返回格式无法识别");
        }
        JsonNode choice = choices.get(0);
        String answer = choice.path("message").path("content").asText("").trim();
        if (answer.isBlank()) {
            answer = choice.path("text").asText("").trim();
        }
        if (answer.isBlank()) {
            throw new AiServiceException(HttpStatus.BAD_GATEWAY, "AI_EMPTY_RESPONSE", "AI 服务没有返回有效回答");
        }
        return answer;
    }

    private RestClient createClient() {
        SimpleClientHttpRequestFactory requestFactory = new SimpleClientHttpRequestFactory();
        int timeoutMillis = Math.max(1_000, Math.min(120_000, aiProperties.getTimeoutSeconds() * 1_000));
        requestFactory.setConnectTimeout(timeoutMillis);
        requestFactory.setReadTimeout(timeoutMillis);
        return RestClient.builder()
                .baseUrl(aiProperties.getBaseUrl().trim())
                .requestFactory(requestFactory)
                .build();
    }
}
