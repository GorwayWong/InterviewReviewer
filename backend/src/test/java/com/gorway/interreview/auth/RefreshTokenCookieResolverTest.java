package com.gorway.interreview.auth;

import static org.assertj.core.api.Assertions.assertThat;

import com.gorway.interreview.config.AppProperties;
import jakarta.servlet.http.Cookie;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;

class RefreshTokenCookieResolverTest {

    @Test
    void resolvesConfiguredRefreshCookieName() {
        AppProperties properties = new AppProperties();
        properties.getJwt().setRefreshCookieName("custom_refresh");
        RefreshTokenCookieResolver resolver = new RefreshTokenCookieResolver(properties);
        MockHttpServletRequest request = new MockHttpServletRequest();
        request.setCookies(
            new Cookie("refresh_token", "old-token"),
            new Cookie("custom_refresh", "new-token")
        );

        assertThat(resolver.resolve(request)).isEqualTo("new-token");
    }
}
