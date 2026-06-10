package com.gorway.interreview.auth;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.gorway.interreview.config.AppProperties;
import java.time.Duration;
import java.time.Instant;
import org.junit.jupiter.api.Test;

/**
 * JWT access token 签发、解析和密钥强度校验的测试。
 */
class JwtServiceTest {

    /**
     * 构造一个 AppProperties，只设置 JWT 相关字段。
     */
    private static AppProperties appProperties(String secret) {
        AppProperties props = new AppProperties();
        props.getJwt().setIssuer("interreview");
        props.getJwt().setSecret(secret);
        props.getJwt().setAccessTtl(Duration.ofMinutes(15));
        props.getJwt().setRefreshTtl(Duration.ofDays(30));
        return props;
    }

    /**
     * 创建一个测试用户。
     */
    private static AppUser testUser() {
        AppUser user = new AppUser();
        user.setEmail("test@example.com");
        user.setNickname("Tester");
        user.setPasswordHash("hashed");
        // JPA @UuidGenerator 只在持久化时触发，单元测试需手动设置 ID
        java.lang.reflect.Field idField;
        try {
            idField = AppUser.class.getDeclaredField("id");
            idField.setAccessible(true);
            idField.set(user, java.util.UUID.randomUUID());
        } catch (Exception e) {
            throw new RuntimeException(e);
        }
        return user;
    }

    @Test
    void shouldIssueAndParseToken() {
        JwtService jwtService = new JwtService(appProperties("a-strong-secret-with-32-or-more-bytes!!"));
        AppUser user = testUser();

        JwtService.IssuedAccessToken issued = jwtService.issue(user);

        assertThat(issued.token()).isNotBlank();
        assertThat(issued.jti()).isNotBlank();
        assertThat(issued.expiresIn()).isEqualTo(900); // 15 min
        assertThat(issued.expiresAt()).isAfter(Instant.now());

        io.jsonwebtoken.Claims claims = jwtService.parse(issued.token());
        assertThat(claims.getId()).isEqualTo(issued.jti());
        assertThat(claims.getSubject()).isEqualTo(user.getId().toString());
        assertThat(claims.get("email", String.class)).isEqualTo("test@example.com");
        assertThat(claims.getIssuer()).isEqualTo("interreview");
    }

    @Test
    void shouldRejectTokenWithWrongIssuer() {
        AppProperties props = appProperties("a-strong-secret-with-32-or-more-bytes!!");
        JwtService jwtService = new JwtService(props);

        JwtService.IssuedAccessToken issued = jwtService.issue(testUser());

        // 修改 issuer 后重新解析应失败
        AppProperties wrongProps = appProperties("a-strong-secret-with-32-or-more-bytes!!");
        wrongProps.getJwt().setIssuer("wrong-issuer");
        JwtService wrongService = new JwtService(wrongProps);

        assertThatThrownBy(() -> wrongService.parse(issued.token()))
            .isInstanceOf(RuntimeException.class);
    }

    @Test
    void shouldRejectTokenWithDifferentSecret() {
        JwtService jwtService = new JwtService(appProperties("a-strong-secret-with-32-or-more-bytes!!"));
        JwtService.IssuedAccessToken issued = jwtService.issue(testUser());

        JwtService otherService = new JwtService(appProperties("another-strong-secret-with-32-bytes!"));

        assertThatThrownBy(() -> otherService.parse(issued.token()))
            .isInstanceOf(RuntimeException.class);
    }

    @Test
    void shouldRejectShortSecretAtStartup() {
        assertThatThrownBy(() -> new JwtService(appProperties("too-short")))
            .isInstanceOf(IllegalStateException.class)
            .hasMessageContaining("32 bytes");
    }

    @Test
    void shouldAccept32ByteSecret() {
        // 恰好 32 字节（256 bits）应被接受
        JwtService jwtService = new JwtService(appProperties("abcdefghijklmnopqrstuvwxyz123456"));
        JwtService.IssuedAccessToken issued = jwtService.issue(testUser());
        assertThat(issued.token()).isNotBlank();
    }

    @Test
    void shouldIncludeExpirationInToken() throws Exception {
        AppProperties props = appProperties("a-strong-secret-with-32-or-more-bytes!!");
        props.getJwt().setAccessTtl(Duration.ofSeconds(1));
        JwtService jwtService = new JwtService(props);

        JwtService.IssuedAccessToken issued = jwtService.issue(testUser());
        assertThat(issued.token()).isNotBlank();

        // 等待 token 过期
        Thread.sleep(1100);

        assertThatThrownBy(() -> jwtService.parse(issued.token()))
            .isInstanceOf(RuntimeException.class);
    }
}
