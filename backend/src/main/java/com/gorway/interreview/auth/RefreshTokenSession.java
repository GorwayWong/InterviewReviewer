package com.gorway.interreview.auth;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.PrePersist;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.UUID;
import org.hibernate.annotations.UuidGenerator;

/**
 * Refresh token 会话实体 —— 支撑 Refresh Token Rotation 安全模式。
 *
 * <h2>为什么不是直接把 JWT 当 refresh token</h2>
 * <p>Access token 是无状态的（JWT），签发后除非到期或加入拒绝列表，无法主动失效。
 * Refresh token 则用数据库记录实现有状态管理：每次刷新时撤销旧 session、创建新 session，
 * 形成可追踪的 rotation chain。</p>
 *
 * <h2>核心字段</h2>
 * <ul>
 *   <li><b>tokenHash</b>：refresh token 明文的 SHA-256（数据库不存明文，即使数据库泄露也无法伪造）</li>
 *   <li><b>familyId</b>：同一登录会话的所有 refresh session 共享同一个 familyId，
 *       如果检测到同 family 内有多个已撤销的 session，说明可能发生了 token 泄露（攻击者和用户都在用）</li>
 *   <li><b>rotatedFromId</b>：指向上一个被替换的 session，形成轮换链</li>
 *   <li><b>revokedAt</b>：撤销时间。为空 = 仍可用；非空 = 已失效</li>
 *   <li><b>userAgent / ip</b>：审计辅助字段，仅在入库前截断，防止异常长 header 撑爆字段</li>
 * </ul>
 *
 * <h2>Rotation 示例</h2>
 * <pre>
 * 登录 → session-A (family=X, revokedAt=null)
 * 刷新 → session-A revokedAt=now, session-B (family=X, rotatedFromId=A, revokedAt=null)
 * 刷新 → session-B revokedAt=now, session-C (family=X, rotatedFromId=B, revokedAt=null)
 * 登出 → session-C revokedAt=now
 * </pre>
 *
 * @see AuthService#refresh 刷新时轮换
 * @see AuthService#logout 登出时撤销
 */
@Entity
@Table(name = "refresh_token_session")
public class RefreshTokenSession {

    @Id
    @UuidGenerator
    private UUID id;

    @Column(name = "user_id", nullable = false)
    private UUID userId;

    @Column(name = "family_id", nullable = false)
    private UUID familyId;

    /**
     * refresh token 的 SHA-256；数据库不保存明文 token。
     */
    @Column(name = "token_hash", nullable = false, unique = true)
    private String tokenHash;

    @Column(name = "expires_at", nullable = false)
    private Instant expiresAt;

    @Column(name = "revoked_at")
    private Instant revokedAt;

    @Column(name = "rotated_from_id")
    private UUID rotatedFromId;

    @Column(name = "user_agent")
    private String userAgent;

    @Column(name = "ip")
    private String ip;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt;

    @PrePersist
    void prePersist() {
        if (createdAt == null) {
            createdAt = Instant.now();
        }
    }

    public UUID getId() {
        return id;
    }

    public UUID getUserId() {
        return userId;
    }

    public void setUserId(UUID userId) {
        this.userId = userId;
    }

    public UUID getFamilyId() {
        return familyId;
    }

    public void setFamilyId(UUID familyId) {
        this.familyId = familyId;
    }

    public String getTokenHash() {
        return tokenHash;
    }

    public void setTokenHash(String tokenHash) {
        this.tokenHash = tokenHash;
    }

    public Instant getExpiresAt() {
        return expiresAt;
    }

    public void setExpiresAt(Instant expiresAt) {
        this.expiresAt = expiresAt;
    }

    public Instant getRevokedAt() {
        return revokedAt;
    }

    public void setRevokedAt(Instant revokedAt) {
        this.revokedAt = revokedAt;
    }

    public UUID getRotatedFromId() {
        return rotatedFromId;
    }

    public void setRotatedFromId(UUID rotatedFromId) {
        this.rotatedFromId = rotatedFromId;
    }

    public String getUserAgent() {
        return userAgent;
    }

    public void setUserAgent(String userAgent) {
        this.userAgent = userAgent;
    }

    public String getIp() {
        return ip;
    }

    public void setIp(String ip) {
        this.ip = ip;
    }
}
