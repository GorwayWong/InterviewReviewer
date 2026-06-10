package com.gorway.interreview.auth;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.gorway.interreview.common.ApiException;
import com.gorway.interreview.config.AppProperties;
import com.gorway.interreview.config.BeanConfig;
import java.time.Duration;
import java.time.Instant;
import java.util.UUID;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.autoconfigure.data.redis.RedisAutoConfiguration;
import org.springframework.boot.test.autoconfigure.jdbc.AutoConfigureTestDatabase;
import org.springframework.boot.test.autoconfigure.orm.jpa.DataJpaTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.context.annotation.Primary;
import org.springframework.data.redis.connection.RedisConnectionFactory;
import org.springframework.data.redis.connection.RedisStandaloneConfiguration;
import org.springframework.data.redis.connection.lettuce.LettuceConnectionFactory;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContext;
import org.springframework.security.core.context.SecurityContextHolder;

/**
 * 认证核心流程集成测试：登录、refresh rotation、登出、密码修改、账号注销。
 *
 * <p>使用 H2 内存数据库 + no-op Redis（不实际连接，所有 Redis 操作在 try-catch 中安全失败）。
 * 核心登录/刷新/登出/密码/注销流程均不依赖 Redis 存放数据。</p>
 */
@DataJpaTest(
    properties = {
        "spring.flyway.enabled=false",
        "spring.jpa.hibernate.ddl-auto=create-drop"
    },
    excludeAutoConfiguration = RedisAutoConfiguration.class
)
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.ANY)
@Import({AuthService.class, JwtService.class, TokenDenylistService.class, BeanConfig.class,
         AuthServiceTest.NoRedisConfig.class})
class AuthServiceTest {

    @TestConfiguration
    static class NoRedisConfig {

        /**
         * 构造一个不会主动建立连接的 LettuceConnectionFactory。
         * 所有 Redis 操作都会失败，但 AuthService 和 TokenDenylistService
         * 对 Redis 调用都有 try-catch 保护，核心认证流程不受影响。
         */
        @Bean
        @Primary
        RedisConnectionFactory testRedisConnectionFactory() {
            return new LettuceConnectionFactory(
                new RedisStandaloneConfiguration("localhost", 6379));
        }

        @Bean
        @Primary
        StringRedisTemplate stringRedisTemplate(RedisConnectionFactory factory) {
            StringRedisTemplate tpl = new StringRedisTemplate();
            tpl.setConnectionFactory(factory);
            tpl.afterPropertiesSet();
            return tpl;
        }

        @Bean
        @Primary
        EmailVerificationCodeSender noopEmailSender(AppProperties appProperties) {
            return new EmailVerificationCodeSender(null, appProperties) {
                @Override
                public void send(String email, String code, long ttlMinutes) {
                }
            };
        }
    }

    @Autowired private AuthService authService;
    @Autowired private AppUserRepository userRepository;
    @Autowired private RefreshTokenSessionRepository refreshTokenRepository;
    @Autowired private JwtService jwtService;

    private static final String TEST_EMAIL = "authtest@example.com";
    private static final String TEST_PASSWORD = "StrongP@ssw0rd!";
    private static final String TEST_NICKNAME = "AuthTester";

    @BeforeEach
    void setUp() {
        if (!userRepository.existsByEmailIgnoreCase(TEST_EMAIL)) {
            AppUser user = new AppUser();
            user.setEmail(TEST_EMAIL.toLowerCase());
            user.setNickname(TEST_NICKNAME);
            user.setPasswordHash(
                new org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder().encode(TEST_PASSWORD));
            userRepository.save(user);
        }
    }

    @AfterEach
    void tearDown() {
        SecurityContextHolder.clearContext();
    }

    private UUID getUserId() {
        return userRepository.findByEmailIgnoreCase(TEST_EMAIL).orElseThrow().getId();
    }

    private void setAuthenticatedUser() {
        AppUser user = userRepository.findByEmailIgnoreCase(TEST_EMAIL).orElseThrow();
        AuthPrincipal principal = new AuthPrincipal(user.getId(), user.getEmail());
        SecurityContext context = SecurityContextHolder.createEmptyContext();
        context.setAuthentication(
            new UsernamePasswordAuthenticationToken(principal, null, java.util.List.of()));
        SecurityContextHolder.setContext(context);
    }

    @Test
    void shouldLoginWithCorrectCredentials() {
        var bundle = authService.login(
            new AuthDtos.LoginRequest(TEST_EMAIL, TEST_PASSWORD), "TestAgent/1.0", "127.0.0.1");
        assertThat(bundle.response().accessToken()).isNotBlank();
        assertThat(bundle.response().user().email()).isEqualToIgnoringCase(TEST_EMAIL);
        assertThat(bundle.refreshToken()).isNotBlank();
        String hash = Hashing.sha256(bundle.refreshToken());
        assertThat(refreshTokenRepository
            .findByTokenHashAndRevokedAtIsNullAndExpiresAtAfter(hash, Instant.now())).isPresent();
    }

    @Test
    void shouldRejectLoginWithWrongPassword() {
        assertThatThrownBy(() -> authService.login(
            new AuthDtos.LoginRequest(TEST_EMAIL, "WrongPassword!"), null, null))
            .isInstanceOf(org.springframework.security.authentication.BadCredentialsException.class);
    }

    @Test
    void shouldRejectLoginForNonexistentUser() {
        assertThatThrownBy(() -> authService.login(
            new AuthDtos.LoginRequest("nobody@example.com", TEST_PASSWORD), null, null))
            .isInstanceOf(org.springframework.security.authentication.BadCredentialsException.class);
    }

    @Test
    void shouldRejectLoginForDisabledUser() {
        AppUser u = userRepository.findByEmailIgnoreCase(TEST_EMAIL).orElseThrow();
        u.setStatus(UserStatus.DISABLED);
        userRepository.save(u);
        assertThatThrownBy(() -> authService.login(
            new AuthDtos.LoginRequest(TEST_EMAIL, TEST_PASSWORD), null, null))
            .isInstanceOf(org.springframework.security.authentication.BadCredentialsException.class);
    }

    @Test
    void shouldIssueAndParseToken() {
        setAuthenticatedUser();
        var u = userRepository.findByEmailIgnoreCase(TEST_EMAIL).orElseThrow();
        var claims = jwtService.parse(jwtService.issue(u).token());
        assertThat(claims.getSubject()).isEqualTo(u.getId().toString());
    }

    @Test
    void shouldRotateRefreshTokenOnRefresh() {
        var bundle = authService.login(
            new AuthDtos.LoginRequest(TEST_EMAIL, TEST_PASSWORD), null, null);
        String oldToken = bundle.refreshToken();
        var refreshed = authService.refresh(oldToken, "Agent/2.0", "10.0.0.1");
        assertThat(refreshed.refreshToken()).isNotEqualTo(oldToken);
        String oldHash = Hashing.sha256(oldToken);
        assertThat(refreshTokenRepository
            .findByTokenHashAndRevokedAtIsNullAndExpiresAtAfter(oldHash, Instant.now())).isEmpty();
    }

    @Test
    void shouldRejectAlreadyRevokedRefreshToken() {
        var bundle = authService.login(
            new AuthDtos.LoginRequest(TEST_EMAIL, TEST_PASSWORD), null, null);
        authService.refresh(bundle.refreshToken(), null, null);
        assertThatThrownBy(() -> authService.refresh(bundle.refreshToken(), null, null))
            .isInstanceOf(ApiException.class).hasMessageContaining("invalid");
    }

    @Test
    void shouldRejectEmptyRefreshToken() {
        assertThatThrownBy(() -> authService.refresh("", null, null))
            .isInstanceOf(ApiException.class).hasMessageContaining("missing");
    }

    @Test
    void shouldRevokeSessionOnLogout() {
        var bundle = authService.login(
            new AuthDtos.LoginRequest(TEST_EMAIL, TEST_PASSWORD), null, null);
        String hash = Hashing.sha256(bundle.refreshToken());
        assertThat(refreshTokenRepository
            .findByTokenHashAndRevokedAtIsNullAndExpiresAtAfter(hash, Instant.now())).isPresent();
        authService.logout(bundle.refreshToken(), null);
        assertThat(refreshTokenRepository
            .findByTokenHashAndRevokedAtIsNullAndExpiresAtAfter(hash, Instant.now())).isEmpty();
    }

    @Test
    void shouldReturnUserProfile() {
        setAuthenticatedUser();
        var me = authService.me(getUserId());
        assertThat(me.email()).isEqualToIgnoringCase(TEST_EMAIL);
    }

    @Test
    void shouldUpdateNickname() {
        setAuthenticatedUser();
        assertThat(authService.updateNickname(getUserId(), "NewNick").nickname()).isEqualTo("NewNick");
    }

    @Test
    void shouldUpdatePassword() {
        setAuthenticatedUser();
        authService.updatePassword(getUserId(), TEST_PASSWORD, "NewP@ssw0rd!", null);
        assertThatThrownBy(() -> authService.login(
            new AuthDtos.LoginRequest(TEST_EMAIL, TEST_PASSWORD), null, null))
            .isInstanceOf(org.springframework.security.authentication.BadCredentialsException.class);
        assertThat(authService.login(
            new AuthDtos.LoginRequest(TEST_EMAIL, "NewP@ssw0rd!"), null, null)
            .response().accessToken()).isNotBlank();
    }

    @Test
    void shouldDisableUserOnAccountDeletion() {
        setAuthenticatedUser();
        UUID uid = getUserId();
        assertThat(authService.deleteAccount(uid, null)).isNotNull();
        assertThat(userRepository.findById(uid).orElseThrow().getStatus()).isEqualTo(UserStatus.DISABLED);
    }
}
