package com.gorway.interreview.auth;

import com.gorway.interreview.config.AppProperties;
import io.jsonwebtoken.Claims;
import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.security.Keys;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.Date;
import java.util.UUID;
import javax.crypto.SecretKey;
import org.springframework.stereotype.Service;

/**
 * JWT access token 签发与解析 —— 整个认证体系的核心组件。
 *
 * <h2>Access Token 构成</h2>
 * <p>使用 HMAC-SHA256（HS256）签名的 JWT，payload 包含：</p>
 * <ul>
 *   <li><b>iss</b> — issuer（从 app.jwt.issuer 读取）</li>
 *   <li><b>sub</b> — 用户 UUID</li>
 *   <li><b>jti</b> — JWT ID（唯一标识，用于登出时加入拒绝列表）</li>
 *   <li><b>email</b> — 用户邮箱（自定义 claim，方便日志和展示）</li>
 *   <li><b>iat / exp</b> — 签发时间 / 过期时间</li>
 * </ul>
 *
 * <h2>密钥要求</h2>
 * <p>JWT secret 必须 ≥32 字节（256 bits）。不足时启动即抛异常，拒绝用弱密钥运行。
 * 生产环境必须通过 JWT_SECRET 环境变量注入随机值。</p>
 *
 * <h2>签发后的流程</h2>
 * <ol>
 *   <li>{@link #issue(AppUser)} → 返回 token + jti + 过期信息</li>
 *   <li>前端把 token 存入内存，每次请求通过 Authorization: Bearer 头携带</li>
 *   <li>{@link JwtAuthenticationFilter} 拦截请求 → {@link #parse(String)} 校验签名 + issuer → 提取 claims</li>
 *   <li>登出时 jti 进入 {@link TokenDenylistService}，即使 token 未过期也拒绝</li>
 * </ol>
 *
 * @see JwtAuthenticationFilter 拦截并解析 token
 * @see TokenDenylistService 主动失效已签发的 token
 */
@Service
public class JwtService {

    private final AppProperties appProperties;
    private final SecretKey signingKey;

    public JwtService(AppProperties appProperties) {
        this.appProperties = appProperties;
        String secret = appProperties.getJwt().getSecret();
        if (secret.getBytes(StandardCharsets.UTF_8).length < 32) {
            throw new IllegalStateException(
                "JWT secret must be at least 32 bytes (256 bits) for HMAC-SHA256. "
                + "Set the JWT_SECRET environment variable to a strong random value."
            );
        }
        this.signingKey = Keys.hmacShaKeyFor(secret.getBytes(StandardCharsets.UTF_8));
    }

    /**
     * 为用户签发新的 access token（JWT）。
     *
     * <h2>JWT Payload 包含</h2>
     * <ul>
     *   <li><b>iss</b> — issuer，防止跨系统 token 混用</li>
     *   <li><b>sub</b> — 用户 UUID，后端据此做数据隔离</li>
     *   <li><b>jti</b> — JWT ID（随机 UUID），登出时放入 Redis 拒绝列表</li>
     *   <li><b>email</b> — 自定义 claim，前端展示和日志用</li>
     *   <li><b>iat</b> — 签发时间</li>
     *   <li><b>exp</b> — 过期时间 = now + app.jwt.access-ttl（默认 15 分钟）</li>
     * </ul>
     *
     * @param user 已认证的用户实体
     * @return 签发的 token 完整信息（原始字符串 + jti + 过期信息）
     */
    public IssuedAccessToken issue(AppUser user) {
        Instant now = Instant.now();
        Instant expiresAt = now.plus(appProperties.getJwt().getAccessTtl());

        // jti = 随机 UUID —— 登出时用它作为 Redis 拒绝列表的 key
        // 每个 token 的 jti 都是唯一的，精确撤销「这一个」token
        String jti = UUID.randomUUID().toString();

        // 构建 JWT：Header(HS256) . Payload(sub+jti+email+iat+exp) . Signature(HMAC-SHA256)
        String token = Jwts.builder()
            .issuer(appProperties.getJwt().getIssuer())          // iss
            .subject(user.getId().toString())                     // sub → 用户 UUID
            .id(jti)                                              // jti → token 唯一 ID
            .claim("email", user.getEmail())                      // 自定义 claim
            .issuedAt(Date.from(now))                             // iat
            .expiration(Date.from(expiresAt))                     // exp
            .signWith(signingKey)                                 // HMAC-SHA256 签名
            .compact();                                           // 序列化为 eyJ...字符串

        return new IssuedAccessToken(token, jti, expiresAt, appProperties.getJwt().getAccessTtl().toSeconds());
    }

    /**
     * 校验 JWT 签名和 issuer，解析 payload 为 Claims。
     * <ul>
     *   <li>签名无效 → 抛出异常</li>
     *   <li>issuer 不匹配 → 抛出异常</li>
     *   <li>过期 → 抛出异常</li>
     * </ul>
     * 调用方（{@link JwtAuthenticationFilter}）捕获异常后清空 SecurityContext。
     *
     * @param token 原始 JWT 字符串（不含 Bearer 前缀）
     * @return 解析后的 claims
     */
    public Claims parse(String token) {
        return Jwts.parser()
            .verifyWith(signingKey)
            .requireIssuer(appProperties.getJwt().getIssuer())
            .build()
            .parseSignedClaims(token)
            .getPayload();
    }

    /**
     * 签发的 access token 的完整信息。
     *
     * @param token     原始 JWT 字符串（前端存内存，后续请求带在 Authorization 头）
     * @param jti       JWT ID，登出时放入拒绝列表
     * @param expiresAt 绝对过期时间
     * @param expiresIn 有效期秒数（前端据此判断是否快过期，提前刷新）
     */
    public record IssuedAccessToken(String token, String jti, Instant expiresAt, long expiresIn) {
    }
}
