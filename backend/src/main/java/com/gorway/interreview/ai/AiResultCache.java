package com.gorway.interreview.ai;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.gorway.interreview.auth.Hashing;
import com.gorway.interreview.config.AppProperties;
import java.util.Optional;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Service;

/**
 * AI 结果缓存。
 *
 * <p>缓存覆盖三类高成本结果：抽题、Embedding、合并裁决。key 中只放模型名和内容 hash，
 * 不暴露原始资料内容。Redis 异常时直接降级为未命中，不影响导入。</p>
 */
@Service
public class AiResultCache {

    private final StringRedisTemplate redisTemplate;
    private final ObjectMapper objectMapper;
    private final AppProperties appProperties;

    public AiResultCache(StringRedisTemplate redisTemplate, ObjectMapper objectMapper, AppProperties appProperties) {
        this.redisTemplate = redisTemplate;
        this.objectMapper = objectMapper;
        this.appProperties = appProperties;
    }

    public Optional<QuestionExtractionResult> getExtraction(String model, String segmentMarkdown) {
        return read(key("extract", model, segmentMarkdown), QuestionExtractionResult.class);
    }

    public void putExtraction(String model, String segmentMarkdown, QuestionExtractionResult result) {
        write(key("extract", model, segmentMarkdown), result);
    }

    public Optional<EmbeddingClient.EmbeddingResult> getEmbedding(String model, String input) {
        return read(key("embedding", model, input), EmbeddingClient.EmbeddingResult.class);
    }

    public void putEmbedding(String model, String input, EmbeddingClient.EmbeddingResult result) {
        write(key("embedding", model, input), result);
    }

    public Optional<QuestionMergeDecision> getMergeDecision(String canonicalKey, String candidateId) {
        return read("ai:merge:" + Hashing.sha256((canonicalKey == null ? "" : canonicalKey) + ":" + candidateId), QuestionMergeDecision.class);
    }

    public void putMergeDecision(String canonicalKey, String candidateId, QuestionMergeDecision decision) {
        write("ai:merge:" + Hashing.sha256((canonicalKey == null ? "" : canonicalKey) + ":" + candidateId), decision);
    }

    private <T> Optional<T> read(String key, Class<T> type) {
        try {
            String json = redisTemplate.opsForValue().get(key);
            if (json == null || json.isBlank()) {
                return Optional.empty();
            }
            return Optional.of(objectMapper.readValue(json, type));
        } catch (RuntimeException | JsonProcessingException exception) {
            return Optional.empty();
        }
    }

    private void write(String key, Object value) {
        if (value == null) {
            return;
        }
        try {
            redisTemplate.opsForValue().set(
                key,
                objectMapper.writeValueAsString(value),
                appProperties.getCache().getAiResultTtl()
            );
        } catch (RuntimeException | JsonProcessingException ignored) {
        }
    }

    private String key(String task, String model, String input) {
        String safeModel = model == null || model.isBlank() ? "default" : model.replaceAll("[^A-Za-z0-9_.-]", "_");
        return "ai:" + task + ":" + safeModel + ":" + Hashing.sha256(input == null ? "" : input);
    }
}
