package com.healthmanager.service;

import com.healthmanager.config.AiProperties;
import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;

import java.io.IOException;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.net.ServerSocket;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.atomic.AtomicReference;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class OpenAiCompatibleClientTest {
    private HttpServer server;
    private AtomicReference<RequestHandler> handler;
    private AiProperties properties;
    private OpenAiCompatibleClient client;

    @BeforeEach
    void setUp() throws IOException {
        handler = new AtomicReference<>((exchange, requestBody) -> respond(exchange, 200,
                "{\"choices\":[{\"message\":{\"content\":\"建议保持中等强度运动。\"}}]}"));
        server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/chat/completions", exchange -> {
            String requestBody = new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8);
            handler.get().handle(exchange, requestBody);
        });
        server.start();

        properties = new AiProperties();
        properties.setBaseUrl("http://127.0.0.1:" + server.getAddress().getPort());
        properties.setChatCompletionsPath("/chat/completions");
        properties.setApiKey("test-key");
        properties.setModel("deepseek-chat");
        properties.setTimeoutSeconds(2);
        properties.setMaxTokens(800);
        properties.setTemperature(0.2);
        client = new OpenAiCompatibleClient(properties);
    }

    @AfterEach
    void tearDown() {
        if (server != null) {
            server.stop(0);
        }
    }

    @Test
    void sendsPromptThroughSpringAiAndExtractsAnswer() {
        AtomicReference<String> requestBody = new AtomicReference<>();
        AtomicReference<String> authorization = new AtomicReference<>();
        handler.set((exchange, body) -> {
            requestBody.set(body);
            authorization.set(exchange.getRequestHeaders().getFirst("Authorization"));
            respond(exchange, 200,
                    "{\"choices\":[{\"message\":{\"content\":\"建议保持中等强度运动。\"}}]}");
        });

        String answer = client.chat("只提供生活方式建议", "我今天适合运动吗？", "{\"steps\":8000}");

        assertThat(answer).isEqualTo("建议保持中等强度运动。");
        assertThat(requestBody).hasValueSatisfying(body -> assertThat(body)
                .contains("deepseek-chat", "只提供生活方式建议", "我今天适合运动吗？", "<health-data>", "8000")
                .doesNotContain("test-key"));
        assertThat(authorization).hasValue("Bearer test-key");
    }

    @Test
    void mapsRateLimitToExistingPublicError() {
        handler.set((exchange, body) -> respond(exchange, 429, "{\"error\":\"rate limited\"}"));

        assertThatThrownBy(() -> client.chat("system", "question", "context"))
                .isInstanceOf(AiServiceException.class)
                .satisfies(exception -> {
                    AiServiceException aiException = (AiServiceException) exception;
                    assertThat(aiException.getStatus()).isEqualTo(HttpStatus.SERVICE_UNAVAILABLE);
                    assertThat(aiException.getCode()).isEqualTo("AI_RATE_LIMITED");
                });
    }

    @Test
    void mapsOtherProviderErrorsToBadGateway() {
        handler.set((exchange, body) -> respond(exchange, 500, "{\"error\":\"provider failed\"}"));

        assertThatThrownBy(() -> client.chat("system", "question", "context"))
                .isInstanceOf(AiServiceException.class)
                .satisfies(exception -> {
                    AiServiceException aiException = (AiServiceException) exception;
                    assertThat(aiException.getStatus()).isEqualTo(HttpStatus.BAD_GATEWAY);
                    assertThat(aiException.getCode()).isEqualTo("AI_PROVIDER_ERROR");
                });
    }

    @Test
    void mapsReadTimeoutToGatewayTimeout() {
        properties.setTimeoutSeconds(1);
        handler.set((exchange, body) -> {
            try {
                Thread.sleep(1_500);
                respond(exchange, 200,
                        "{\"choices\":[{\"message\":{\"content\":\"迟到的回答\"}}]}");
            } catch (InterruptedException exception) {
                Thread.currentThread().interrupt();
            }
        });

        assertThatThrownBy(() -> client.chat("system", "question", "context"))
                .isInstanceOf(AiServiceException.class)
                .satisfies(exception -> {
                    AiServiceException aiException = (AiServiceException) exception;
                    assertThat(aiException.getStatus()).isEqualTo(HttpStatus.GATEWAY_TIMEOUT);
                    assertThat(aiException.getCode()).isEqualTo("AI_TIMEOUT");
                });
    }

    @Test
    void mapsConnectionFailureToProviderErrorInsteadOfTimeout() throws IOException {
        try (ServerSocket socket = new ServerSocket(0)) {
            properties.setBaseUrl("http://127.0.0.1:" + socket.getLocalPort());
        }

        assertThatThrownBy(() -> client.chat("system", "question", "context"))
                .isInstanceOf(AiServiceException.class)
                .satisfies(exception -> {
                    AiServiceException aiException = (AiServiceException) exception;
                    assertThat(aiException.getStatus()).isEqualTo(HttpStatus.BAD_GATEWAY);
                    assertThat(aiException.getCode()).isEqualTo("AI_PROVIDER_ERROR");
                });
    }

    @Test
    void rejectsEmptyChoicesAndBlankAnswer() {
        handler.set((exchange, body) -> respond(exchange, 200, "{\"choices\":[]}"));

        assertThatThrownBy(() -> client.chat("system", "question", "context"))
                .isInstanceOf(AiServiceException.class)
                .satisfies(exception -> assertThat(((AiServiceException) exception).getCode())
                        .isEqualTo("AI_INVALID_RESPONSE"));

        handler.set((exchange, body) -> respond(exchange, 200,
                "{\"choices\":[{\"message\":{\"content\":\" \"}}]}"));

        assertThatThrownBy(() -> client.chat("system", "question", "context"))
                .isInstanceOf(AiServiceException.class)
                .satisfies(exception -> assertThat(((AiServiceException) exception).getCode())
                        .isEqualTo("AI_EMPTY_RESPONSE"));
    }

    private static void respond(HttpExchange exchange, int status, String body) throws IOException {
        byte[] bytes = body.getBytes(StandardCharsets.UTF_8);
        exchange.getResponseHeaders().set("Content-Type", "application/json");
        exchange.sendResponseHeaders(status, bytes.length);
        try (OutputStream output = exchange.getResponseBody()) {
            output.write(bytes);
        }
    }

    @FunctionalInterface
    private interface RequestHandler {
        void handle(HttpExchange exchange, String requestBody) throws IOException;
    }
}
