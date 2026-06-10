package com.gorway.interreview.common;

import com.gorway.interreview.config.AppProperties;
import java.time.Duration;
import java.util.List;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.script.DefaultRedisScript;
import org.springframework.stereotype.Service;

/**
 * 基于 Redis 的 token bucket 限流服务。
 *
 * <p>认证、导入和 AI 调用都复用这个组件。Redis 异常时选择放行，
 * 因为限流是保护性能力，不应在缓存基础设施故障时阻断核心业务。</p>
 */
@Service
public class RedisRateLimitService {

    private static final String TOKEN_BUCKET_SCRIPT = """
        local tokens_key = KEYS[1]
        local timestamp_key = KEYS[2]
        local capacity = tonumber(ARGV[1])
        local refill_ms = tonumber(ARGV[2])
        local now_ms = tonumber(ARGV[3])
        local requested = tonumber(ARGV[4])
        local ttl_ms = tonumber(ARGV[5])

        local tokens = tonumber(redis.call('get', tokens_key))
        if tokens == nil then
            tokens = capacity
        end

        local last_refill = tonumber(redis.call('get', timestamp_key))
        if last_refill == nil then
            last_refill = now_ms
        end

        local elapsed = math.max(0, now_ms - last_refill)
        local refill = elapsed * capacity / refill_ms
        tokens = math.min(capacity, tokens + refill)

        local allowed = 0
        if tokens >= requested then
            tokens = tokens - requested
            allowed = 1
        end

        redis.call('set', tokens_key, tokens, 'PX', ttl_ms)
        redis.call('set', timestamp_key, now_ms, 'PX', ttl_ms)
        return { allowed, math.floor(tokens) }
        """;

    private static final DefaultRedisScript<List> SCRIPT = new DefaultRedisScript<>(TOKEN_BUCKET_SCRIPT, List.class);

    private final StringRedisTemplate redisTemplate;

    public RedisRateLimitService(StringRedisTemplate redisTemplate) {
        this.redisTemplate = redisTemplate;
    }

    /**
     * 检查并在超过限额时抛出 429 业务异常。
     */
    public void requireAllowed(String key, AppProperties.Bucket bucket, String message) {
        if (!isAllowed(key, bucket)) {
            throw ApiException.tooManyRequests(message);
        }
    }

    /**
     * 消耗一个令牌。
     *
     * <p>Lua 脚本同时更新令牌数和刷新时间戳，保证多实例并发下限流计算是原子的。</p>
     */
    public boolean isAllowed(String key, AppProperties.Bucket bucket) {
        if (key == null || key.isBlank() || bucket == null || !bucket.isEnabled()) {
            return true;
        }
        try {
            Duration refillPeriod = bucket.getRefillPeriod();
            long refillMs = Math.max(1L, refillPeriod.toMillis());
            long ttlMs = Math.max(refillMs * 2, Duration.ofMinutes(1).toMillis());
            List result = redisTemplate.execute(
                SCRIPT,
                List.of("rate:" + key + ":tokens", "rate:" + key + ":ts"),
                String.valueOf(bucket.getCapacity()),
                String.valueOf(refillMs),
                String.valueOf(System.currentTimeMillis()),
                "1",
                String.valueOf(ttlMs)
            );
            Object allowed = result == null || result.isEmpty() ? null : result.get(0);
            return asLong(allowed) == 1L;
        } catch (RuntimeException exception) {
            return true;
        }
    }

    private long asLong(Object value) {
        if (value instanceof Number number) {
            return number.longValue();
        }
        if (value instanceof String text) {
            try {
                return Long.parseLong(text);
            } catch (NumberFormatException ignored) {
                return 0L;
            }
        }
        return 0L;
    }
}
