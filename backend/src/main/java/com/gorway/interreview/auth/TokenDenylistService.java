package com.gorway.interreview.auth;

import java.time.Duration;
import java.time.Instant;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Service;

/**
 * Access token 拒绝列表 —— 解决 JWT 无状态无法主动失效的问题。
 *
 * <h2>为什么需要这个</h2>
 * <p>JWT 一旦签发，在过期前永远有效。用户登出后，如果 token 被窃取，
 * 攻击者仍可在 token 过期前使用。拒绝列表让「登出」真正生效。</p>
 *
 * <h2>实现原理</h2>
 * <ol>
 *   <li><b>登出时</b>：{@link #denyAccessToken} 把 token 的 jti 写入 Redis，
 *       TTL = token 剩余有效时间（过期后自动清理，不浪费内存）</li>
 *   <li><b>每次请求时</b>：{@link JwtAuthenticationFilter} 调用 {@link #isDenied}，
 *       检查 jti 是否在 Redis 中——在的话直接拒绝</li>
 * </ol>
 *
 * <h2>Redis Key 格式</h2>
 * <p>{@code auth:access:deny:<jti>} — 按 jti 索引，与 JWT 一一对应。</p>
 *
 * <h2>容错</h2>
 * <p>所有 Redis 操作都包裹在 try-catch 中：Redis 不可用时拒绝列表失效，
 * 但不会阻断登录和请求流程（退化到纯 JWT 过期控制）。</p>
 *
 * @see JwtService JWT 签发时生成 jti
 * @see AuthService#logout 登出时调用 denyAccessToken
 */
@Service
public class TokenDenylistService {

    private final StringRedisTemplate redisTemplate;

    public TokenDenylistService(StringRedisTemplate redisTemplate) {
        this.redisTemplate = redisTemplate;
    }

    /**
     * 把 access token 的 jti 加入拒绝列表。
     */
    public void denyAccessToken(String jti, Instant expiresAt) {
        if (jti == null || jti.isBlank() || expiresAt == null) {
            return;
        }
        Duration ttl = Duration.between(Instant.now(), expiresAt);
        if (ttl.isNegative() || ttl.isZero()) {
            return;
        }
        try {
            redisTemplate.opsForValue().set("auth:access:deny:" + jti, "1", ttl);
        } catch (RuntimeException ignored) {
            // Redis is useful but not allowed to make logout break the process.
        }
    }

    /**
     * 检查 jti 是否已被主动撤销。
     */
    public boolean isDenied(String jti) {
        if (jti == null || jti.isBlank()) {
            return false;
        }
        try {
            return Boolean.TRUE.equals(redisTemplate.hasKey("auth:access:deny:" + jti));
        } catch (RuntimeException ignored) {
            return false;
        }
    }
}
