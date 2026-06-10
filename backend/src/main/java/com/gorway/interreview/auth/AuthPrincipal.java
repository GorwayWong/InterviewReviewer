package com.gorway.interreview.auth;

import java.util.UUID;

/**
 * 放入 Spring SecurityContext 的当前用户身份。
 *
 * <p>业务代码一般只需要 userId 做数据隔离，email 主要用于日志或展示。</p>
 */
public record AuthPrincipal(UUID userId, String email) {
}
