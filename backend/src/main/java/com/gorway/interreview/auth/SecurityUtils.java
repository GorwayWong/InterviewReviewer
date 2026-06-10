package com.gorway.interreview.auth;

import com.gorway.interreview.common.ApiException;
import java.util.UUID;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;

/**
 * 读取当前认证用户的工具类。
 *
 * <p>控制器和服务通过它拿 userId，避免每个业务方法重复处理 SecurityContext。</p>
 */
public final class SecurityUtils {

    private SecurityUtils() {
    }

    /**
     * 返回当前登录用户 id；未登录时抛出统一 401 业务异常。
     */
    public static UUID currentUserId() {
        Authentication authentication = SecurityContextHolder.getContext().getAuthentication();
        if (authentication == null || !(authentication.getPrincipal() instanceof AuthPrincipal principal)) {
            throw ApiException.unauthorized("Authentication required");
        }
        return principal.userId();
    }

    /**
     * 返回当前登录用户完整 principal。
     */
    public static AuthPrincipal currentPrincipal() {
        Authentication authentication = SecurityContextHolder.getContext().getAuthentication();
        if (authentication == null || !(authentication.getPrincipal() instanceof AuthPrincipal principal)) {
            throw ApiException.unauthorized("Authentication required");
        }
        return principal;
    }
}
