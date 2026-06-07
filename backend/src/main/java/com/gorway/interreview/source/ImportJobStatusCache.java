package com.gorway.interreview.source;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.gorway.interreview.config.AppProperties;
import com.gorway.interreview.source.ImportDtos.ImportJobResponse;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Service;

@Service
public class ImportJobStatusCache {

    private static final String KEY_PREFIX = "import:job:";

    private final StringRedisTemplate redisTemplate;
    private final ObjectMapper objectMapper;
    private final AppProperties appProperties;

    public ImportJobStatusCache(StringRedisTemplate redisTemplate, ObjectMapper objectMapper, AppProperties appProperties) {
        this.redisTemplate = redisTemplate;
        this.objectMapper = objectMapper;
        this.appProperties = appProperties;
    }

    public Optional<ImportJobResponse> get(UUID jobId, UUID userId) {
        if (jobId == null || userId == null) {
            return Optional.empty();
        }
        try {
            String json = redisTemplate.opsForValue().get(key(jobId));
            if (json == null || json.isBlank()) {
                return Optional.empty();
            }
            CachedImportJob cached = objectMapper.readValue(json, CachedImportJob.class);
            if (!userId.equals(cached.userId())) {
                return Optional.empty();
            }
            return Optional.of(cached.response());
        } catch (RuntimeException | JsonProcessingException exception) {
            return Optional.empty();
        }
    }

    public void put(ImportJob job) {
        if (job == null || job.getId() == null || job.getUserId() == null) {
            return;
        }
        try {
            CachedImportJob cached = new CachedImportJob(job.getUserId(), ImportJobResponse.from(job));
            redisTemplate.opsForValue().set(
                key(job.getId()),
                objectMapper.writeValueAsString(cached),
                appProperties.getCache().getImportJobTtl()
            );
        } catch (RuntimeException | JsonProcessingException ignored) {
        }
    }

    private String key(UUID jobId) {
        return KEY_PREFIX + jobId;
    }

    private record CachedImportJob(UUID userId, ImportJobResponse response) {
    }
}
