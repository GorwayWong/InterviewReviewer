package com.gorway.interreview.ai;

import com.fasterxml.jackson.databind.JsonNode;
import com.gorway.interreview.config.AppProperties;
import java.net.http.HttpClient;
import java.time.Duration;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatusCode;
import org.springframework.http.MediaType;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.client.ResourceAccessException;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientResponseException;

@Component
public class AiHttpClient {

    private final AppProperties appProperties;
    private final Map<String, RestClient> clients = new ConcurrentHashMap<>();

    public AiHttpClient(AppProperties appProperties) {
        this.appProperties = appProperties;
    }

    public JsonNode postJson(String baseUrl, String path, String bearerToken, Object body) {
        return withRetry(() -> client(baseUrl).post()
            .uri(path)
            .header(HttpHeaders.AUTHORIZATION, "Bearer " + bearerToken)
            .contentType(MediaType.APPLICATION_JSON)
            .body(body)
            .retrieve()
            .body(JsonNode.class));
    }

    private RestClient client(String baseUrl) {
        return clients.computeIfAbsent(baseUrl, this::buildClient);
    }

    private RestClient buildClient(String baseUrl) {
        AppProperties.Http http = appProperties.getAi().getHttp();
        HttpClient httpClient = HttpClient.newBuilder()
            .connectTimeout(nonNullDuration(http.getConnectTimeout(), Duration.ofSeconds(5)))
            .build();
        JdkClientHttpRequestFactory requestFactory = new JdkClientHttpRequestFactory(httpClient);
        requestFactory.setReadTimeout(nonNullDuration(http.getReadTimeout(), Duration.ofSeconds(60)));
        return RestClient.builder()
            .baseUrl(baseUrl)
            .requestFactory(requestFactory)
            .build();
    }

    private JsonNode withRetry(Request request) {
        int maxAttempts = appProperties.getAi().getHttp().getMaxAttempts();
        RuntimeException lastException = null;
        for (int attempt = 1; attempt <= maxAttempts; attempt++) {
            try {
                return request.execute();
            } catch (RuntimeException exception) {
                lastException = exception;
                if (attempt >= maxAttempts || !isRetryable(exception)) {
                    throw exception;
                }
                sleepBeforeRetry();
            }
        }
        throw lastException == null ? new IllegalStateException("AI HTTP request failed") : lastException;
    }

    private boolean isRetryable(RuntimeException exception) {
        if (exception instanceof ResourceAccessException) {
            return true;
        }
        if (exception instanceof RestClientResponseException responseException) {
            HttpStatusCode statusCode = responseException.getStatusCode();
            return statusCode.value() == 429 || statusCode.is5xxServerError();
        }
        return false;
    }

    private void sleepBeforeRetry() {
        Duration backoff = nonNullDuration(appProperties.getAi().getHttp().getRetryBackoff(), Duration.ofSeconds(1));
        if (backoff.isZero() || backoff.isNegative()) {
            return;
        }
        try {
            Thread.sleep(backoff.toMillis());
        } catch (InterruptedException exception) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException("AI HTTP retry interrupted", exception);
        }
    }

    private Duration nonNullDuration(Duration value, Duration fallback) {
        return value == null ? fallback : value;
    }

    @FunctionalInterface
    private interface Request {
        JsonNode execute();
    }
}
