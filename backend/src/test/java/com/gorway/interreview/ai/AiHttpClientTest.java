package com.gorway.interreview.ai;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.fasterxml.jackson.databind.JsonNode;
import com.gorway.interreview.config.AppProperties;
import com.sun.net.httpserver.HttpServer;
import java.io.IOException;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.Map;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.web.client.RestClientResponseException;

class AiHttpClientTest {

    private HttpServer server;
    private AppProperties appProperties;
    private AiHttpClient client;

    @BeforeEach
    void setUp() throws IOException {
        server = HttpServer.create(new InetSocketAddress(0), 0);
        server.start();
        appProperties = new AppProperties();
        appProperties.getAi().getHttp().setMaxAttempts(2);
        appProperties.getAi().getHttp().setRetryBackoff(Duration.ZERO);
        client = new AiHttpClient(appProperties);
    }

    @AfterEach
    void tearDown() {
        server.stop(0);
    }

    @Test
    void retriesServerErrors() {
        AtomicInteger attempts = new AtomicInteger();
        server.createContext("/retry", exchange -> {
            int attempt = attempts.incrementAndGet();
            byte[] body = (attempt == 1 ? "{\"error\":\"temporary\"}" : "{\"ok\":true}")
                .getBytes(StandardCharsets.UTF_8);
            exchange.getResponseHeaders().add("Content-Type", "application/json");
            exchange.sendResponseHeaders(attempt == 1 ? 500 : 200, body.length);
            exchange.getResponseBody().write(body);
            exchange.close();
        });

        JsonNode response = client.postJson(baseUrl(), "/retry", "token", Map.of("input", "x"));

        assertThat(response.path("ok").asBoolean()).isTrue();
        assertThat(attempts).hasValue(2);
    }

    @Test
    void doesNotRetryBadRequests() {
        AtomicInteger attempts = new AtomicInteger();
        server.createContext("/bad-request", exchange -> {
            attempts.incrementAndGet();
            byte[] body = "{\"error\":\"bad\"}".getBytes(StandardCharsets.UTF_8);
            exchange.getResponseHeaders().add("Content-Type", "application/json");
            exchange.sendResponseHeaders(400, body.length);
            exchange.getResponseBody().write(body);
            exchange.close();
        });

        assertThatThrownBy(() -> client.postJson(baseUrl(), "/bad-request", "token", Map.of("input", "x")))
            .isInstanceOf(RestClientResponseException.class);
        assertThat(attempts).hasValue(1);
    }

    private String baseUrl() {
        return "http://localhost:" + server.getAddress().getPort();
    }
}
