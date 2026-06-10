package com.gorway.interreview.ai;

import com.fasterxml.jackson.databind.JsonNode;
import com.gorway.interreview.common.RedisRateLimitService;
import com.gorway.interreview.config.AppProperties;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.springframework.stereotype.Component;

/**
 * 外部 Embedding 服务客户端。
 *
 * <p>Embedding 用来把题面转换成向量，供 pgvector 召回相似题。它是导入增强能力，
 * 未配置、限流或空输入时会返回空结果。</p>
 */
@Component
public class HttpEmbeddingClient implements EmbeddingClient {

    private final AppProperties appProperties;
    private final AiHttpClient aiHttpClient;
    private final AiResultCache aiResultCache;
    private final RedisRateLimitService rateLimitService;

    public HttpEmbeddingClient(
        AppProperties appProperties,
        AiHttpClient aiHttpClient,
        AiResultCache aiResultCache,
        RedisRateLimitService rateLimitService
    ) {
        this.appProperties = appProperties;
        this.aiHttpClient = aiHttpClient;
        this.aiResultCache = aiResultCache;
        this.rateLimitService = rateLimitService;
    }

    @Override
    public boolean isConfigured() {
        return appProperties.getAi().getEmbedding().isUsable();
    }

    /**
     * 为输入文本生成向量。
     *
     * <p>返回前会校验向量维度，防止不同模型或配置不一致的数据写入 pgvector 列。</p>
     */
    @Override
    public Optional<EmbeddingResult> embed(String input) {
        if (!isConfigured() || input == null || input.isBlank()) {
            return Optional.empty();
        }
        AppProperties.Embedding embedding = appProperties.getAi().getEmbedding();
        Optional<EmbeddingResult> cached = aiResultCache.getEmbedding(embedding.getModel(), input);
        if (cached.isPresent()) {
            return cached;
        }
        if (!rateLimitService.isAllowed("ai:embedding:" + embedding.getModel(), appProperties.getRateLimit().getAiEmbedding())) {
            return Optional.empty();
        }
        JsonNode response = aiHttpClient.postJson(
            embedding.getBaseUrl(),
            "/embeddings",
            embedding.getApiKey(),
            Map.of("model", embedding.getModel(), "input", input)
        );
        JsonNode vectorNode = response == null ? null : response.path("data").path(0).path("embedding");
        if (vectorNode == null || !vectorNode.isArray()) {
            return Optional.empty();
        }
        List<Double> vector = new ArrayList<>();
        vectorNode.forEach(node -> vector.add(node.asDouble()));
        int dimension = embedding.getDimension();
        if (vector.size() != dimension) {
            throw new IllegalStateException(
                "Embedding dimension mismatch: expected " + dimension + " but got " + vector.size()
            );
        }
        EmbeddingResult result = new EmbeddingResult("external", embedding.getModel(), dimension, vector);
        aiResultCache.putEmbedding(embedding.getModel(), input, result);
        return Optional.of(result);
    }
}
