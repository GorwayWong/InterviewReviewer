package com.gorway.interreview.auth;

import com.gorway.interreview.config.AppProperties;
import jakarta.servlet.http.Cookie;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.stereotype.Component;

/**
 * 从请求 cookie 中读取 refresh token。
 */
@Component
public class RefreshTokenCookieResolver {

    private final AppProperties appProperties;

    public RefreshTokenCookieResolver(AppProperties appProperties) {
        this.appProperties = appProperties;
    }

    /**
     * 按配置中的 cookie 名查找 refresh token。
     */
    public String resolve(HttpServletRequest request) {
        if (request == null || request.getCookies() == null) {
            return null;
        }
        String cookieName = appProperties.getJwt().getRefreshCookieName();
        for (Cookie cookie : request.getCookies()) {
            if (cookieName.equals(cookie.getName())) {
                return cookie.getValue();
            }
        }
        return null;
    }
}
