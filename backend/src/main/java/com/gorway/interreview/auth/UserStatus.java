package com.gorway.interreview.auth;

/**
 * 用户账号状态。
 */
public enum UserStatus {
    /**
     * 可正常登录和使用业务功能。
     */
    ACTIVE,

    /**
     * 被禁用，登录时会被拒绝。
     */
    DISABLED
}
