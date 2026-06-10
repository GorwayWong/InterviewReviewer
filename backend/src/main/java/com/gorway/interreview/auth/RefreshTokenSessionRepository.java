package com.gorway.interreview.auth;

import java.time.Instant;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;

/**
 * Refresh token session 仓库。
 */
public interface RefreshTokenSessionRepository extends JpaRepository<RefreshTokenSession, UUID> {

    /**
     * 查找仍有效、未撤销且未过期的 refresh token session。
     */
    Optional<RefreshTokenSession> findByTokenHashAndRevokedAtIsNullAndExpiresAtAfter(String tokenHash, Instant now);

    /**
     * 撤销某个用户的全部 refresh session，预留给强制下线场景。
     */
    @Modifying
    @Query("update RefreshTokenSession s set s.revokedAt = :now where s.userId = :userId and s.revokedAt is null")
    void revokeAllByUserId(UUID userId, Instant now);
}
