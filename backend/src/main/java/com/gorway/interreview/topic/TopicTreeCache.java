package com.gorway.interreview.topic;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.gorway.interreview.config.AppProperties;
import com.gorway.interreview.topic.TopicDtos.TopicNode;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Service;

@Service
public class TopicTreeCache {

    private static final String KEY_PREFIX = "topic-tree:";
    private static final TypeReference<List<TopicNode>> TOPIC_TREE_TYPE = new TypeReference<>() {
    };

    private final StringRedisTemplate redisTemplate;
    private final ObjectMapper objectMapper;
    private final AppProperties appProperties;

    public TopicTreeCache(StringRedisTemplate redisTemplate, ObjectMapper objectMapper, AppProperties appProperties) {
        this.redisTemplate = redisTemplate;
        this.objectMapper = objectMapper;
        this.appProperties = appProperties;
    }

    public Optional<List<TopicNode>> get(UUID userId) {
        if (userId == null) {
            return Optional.empty();
        }
        try {
            String json = redisTemplate.opsForValue().get(key(userId));
            if (json == null || json.isBlank()) {
                return Optional.empty();
            }
            return Optional.of(objectMapper.readValue(json, TOPIC_TREE_TYPE));
        } catch (RuntimeException | JsonProcessingException exception) {
            return Optional.empty();
        }
    }

    public void put(UUID userId, List<TopicNode> tree) {
        if (userId == null || tree == null) {
            return;
        }
        try {
            redisTemplate.opsForValue().set(
                key(userId),
                objectMapper.writeValueAsString(tree),
                appProperties.getCache().getTopicTreeTtl()
            );
        } catch (RuntimeException | JsonProcessingException ignored) {
        }
    }

    public void evict(UUID userId) {
        if (userId == null) {
            return;
        }
        try {
            redisTemplate.delete(key(userId));
        } catch (RuntimeException ignored) {
        }
    }

    private String key(UUID userId) {
        return KEY_PREFIX + userId;
    }
}
