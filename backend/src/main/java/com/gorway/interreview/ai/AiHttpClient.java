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

/**
 * AI 供应商 HTTP 调用封装。
 *
 * <p>它集中处理 baseUrl 级别的 RestClient 缓存、超时、Bearer 鉴权和可重试错误。
 * 上层抽题/Embedding 服务只关心 JSON 请求和响应。</p>
 */
@Component
public class AiHttpClient {

    private final AppProperties appProperties;
    private final Map<String, RestClient> clients = new ConcurrentHashMap<>();

    public AiHttpClient(AppProperties appProperties) {
        this.appProperties = appProperties;
    }

    /**
     * 发送 JSON POST 请求并返回 JSON 节点。
     */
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

    /**
     * 对网络错误、429 和 5xx 做有限重试。
     *
     * <p>业务错误和解析错误不会在这里吞掉，而是交给上层决定是否降级。</p>
     */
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
