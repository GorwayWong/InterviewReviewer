package com.gorway.interreview.auth;

import com.gorway.interreview.auth.AuthDtos.CaptchaResponse;
import com.gorway.interreview.auth.AuthDtos.DeleteAccountResponse;
import com.gorway.interreview.auth.AuthDtos.LoginRequest;
import com.gorway.interreview.auth.AuthDtos.LoginResponse;
import com.gorway.interreview.auth.AuthDtos.RegisterRequest;
import com.gorway.interreview.auth.AuthDtos.RegisterResponse;
import com.gorway.interreview.auth.AuthDtos.SendCodeCooldownResponse;
import com.gorway.interreview.auth.AuthDtos.SendCodeRequest;
import com.gorway.interreview.auth.AuthDtos.SendCodeResponse;
import com.gorway.interreview.auth.AuthDtos.UpdateNicknameRequest;
import com.gorway.interreview.auth.AuthDtos.UpdatePasswordRequest;
import com.gorway.interreview.auth.AuthDtos.UserDto;
import com.gorway.interreview.common.ApiException;
import com.gorway.interreview.common.CaptchaService;
import com.gorway.interreview.common.RedisRateLimitService;
import com.gorway.interreview.common.Result;
import com.gorway.interreview.config.AppProperties;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import java.time.Duration;
import java.time.Instant;
import org.springframework.http.HttpHeaders;
import org.springframework.http.ResponseCookie;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.http.ResponseEntity;

/**
 * 认证 HTTP 接口。
 *
 * <p>控制器负责限流、Cookie 写入和读取客户端信息；账号校验、token 签发和撤销由
 * {@link AuthService} 完成。</p>
 */
@RestController
@RequestMapping("/api/auth")
public class AuthController {

    private final AuthService authService;
    private final AppProperties appProperties;
    private final RefreshTokenCookieResolver refreshTokenCookieResolver;
    private final RedisRateLimitService rateLimitService;
    private final CaptchaService captchaService;

    public AuthController(
        AuthService authService,
        AppProperties appProperties,
        RefreshTokenCookieResolver refreshTokenCookieResolver,
        RedisRateLimitService rateLimitService,
        CaptchaService captchaService
    ) {
        this.authService = authService;
        this.appProperties = appProperties;
        this.refreshTokenCookieResolver = refreshTokenCookieResolver;
        this.rateLimitService = rateLimitService;
        this.captchaService = captchaService;
    }

    /**
     * 注册接口，按客户端 IP 限流。
     */
    @PostMapping("/register")
    public Result<RegisterResponse> register(@Valid @RequestBody RegisterRequest request, HttpServletRequest servletRequest) {
        rateLimitService.requireAllowed(
            "auth:register:" + clientIp(servletRequest),
            appProperties.getRateLimit().getAuthRegister(),
            "Too many registration attempts, please try again later"
        );
        return Result.ok(authService.register(request));
    }

    /**
     * 获取图形验证码（4 位数字图片），返回 base64 图片和 token。
     *
     * <p>发送邮箱验证码前需要先通过图形验证码校验，防止机器批量调用。</p>
     */
    @GetMapping("/captcha")
    public Result<CaptchaResponse> captcha() {
        CaptchaService.CaptchaBundle bundle = captchaService.generate();
        return Result.ok(new CaptchaResponse(bundle.token(), bundle.imageBase64()));
    }

    /**
     * 发送邮箱验证码。
     *
     * <p>校验顺序：图形验证码 → 邮箱冷却 → IP 限流。</p>
     * <p>响应中包含 cooldownSeconds（固定 60），前端据此启动倒计时。</p>
     */
    @PostMapping("/send-code")
    public Result<SendCodeResponse> sendCode(@Valid @RequestBody SendCodeRequest request, HttpServletRequest servletRequest) {
        if (!captchaService.verify(request.captchaToken(), request.captchaAnswer())) {
            throw ApiException.badRequest("Captcha verification failed");
        }
        rateLimitService.requireAllowed(
            "auth:send-code:" + clientIp(servletRequest),
            appProperties.getRateLimit().getAuthSendCode(),
            "Too many code requests, please try again later"
        );
        SendCodeResponse response = authService.sendCode(request.email());
        return Result.ok(response);
    }

    /**
     * 查询邮箱验证码发送冷却剩余秒数。
     *
     * <p>前端在页面挂载时调用此接口恢复倒计时，确保刷新页面后计时不断。
     * cooldownSeconds = 0 表示冷却已结束，可以重新发送。</p>
     */
    @GetMapping("/send-code-cooldown")
    public Result<SendCodeCooldownResponse> sendCodeCooldown(
        @RequestParam @Email @NotBlank String email
    ) {
        int remaining = authService.getCooldownSeconds(email);
        return Result.ok(new SendCodeCooldownResponse(remaining));
    }

    /**
     * 登录接口，返回 access token，并通过 HttpOnly cookie 设置 refresh token。
     */
    @PostMapping("/login")
    public ResponseEntity<Result<LoginResponse>> login(@Valid @RequestBody LoginRequest request, HttpServletRequest servletRequest) {
        rateLimitService.requireAllowed(
            "auth:login:" + clientIp(servletRequest),
            appProperties.getRateLimit().getAuthLogin(),
            "Too many login attempts, please try again later"
        );
        AuthService.LoginBundle bundle = authService.login(request, servletRequest.getHeader("User-Agent"), clientIp(servletRequest));
        return withRefreshCookie(Result.ok(bundle.response()), bundle.refreshToken(), appProperties.getJwt().getRefreshTtl());
    }

    /**
     * 刷新 access token，同时轮换 refresh token cookie。
     *
     * <p>按客户端 IP 限流，防止持有 cookie 的攻击者高频刷新。</p>
     */
    @PostMapping("/refresh")
    public ResponseEntity<Result<LoginResponse>> refresh(HttpServletRequest servletRequest) {
        rateLimitService.requireAllowed(
            "auth:refresh:" + clientIp(servletRequest),
            appProperties.getRateLimit().getAuthRefresh(),
            "Too many refresh attempts, please try again later"
        );
        String refreshToken = refreshTokenCookieResolver.resolve(servletRequest);
        AuthService.LoginBundle bundle = authService.refresh(refreshToken, servletRequest.getHeader("User-Agent"), clientIp(servletRequest));
        return withRefreshCookie(Result.ok(bundle.response()), bundle.refreshToken(), appProperties.getJwt().getRefreshTtl());
    }

    /**
     * 退出登录，撤销 refresh token 并清空 cookie。
     */
    @PostMapping("/logout")
    public ResponseEntity<Result<Void>> logout(
        HttpServletRequest servletRequest,
        @RequestHeader(name = "Authorization", required = false) String bearerToken
    ) {
        String refreshToken = refreshTokenCookieResolver.resolve(servletRequest);
        authService.logout(refreshToken, bearerToken);
        ResponseCookie expiredCookie = refreshCookie("", Duration.ZERO);
        return ResponseEntity.ok()
            .header(HttpHeaders.SET_COOKIE, expiredCookie.toString())
            .body(Result.ok());
    }

    /**
     * 返回当前登录用户信息。
     */
    @GetMapping("/me")
    public Result<UserDto> me() {
        return Result.ok(authService.me(SecurityUtils.currentUserId()));
    }

    /**
     * 修改当前用户昵称。
     */
    @PatchMapping("/me/nickname")
    public Result<UserDto> updateNickname(@Valid @RequestBody UpdateNicknameRequest request) {
        return Result.ok(authService.updateNickname(SecurityUtils.currentUserId(), request.nickname()));
    }

    /**
     * 修改当前用户密码，成功后撤销会话。
     */
    @PostMapping("/me/password")
    public ResponseEntity<Result<Void>> updatePassword(
        @Valid @RequestBody UpdatePasswordRequest request,
        @RequestHeader(name = "Authorization", required = false) String bearerToken
    ) {
        authService.updatePassword(SecurityUtils.currentUserId(), request.oldPassword(), request.newPassword(), bearerToken);
        ResponseCookie expiredCookie = refreshCookie("", Duration.ZERO);
        return ResponseEntity.ok()
            .header(HttpHeaders.SET_COOKIE, expiredCookie.toString())
            .body(Result.ok());
    }

    /**
     * 注销当前账号，禁用账号并撤销会话。
     */
    @DeleteMapping("/me")
    public ResponseEntity<Result<DeleteAccountResponse>> deleteAccount(
        @RequestHeader(name = "Authorization", required = false) String bearerToken
    ) {
        Instant deletedAt = authService.deleteAccount(SecurityUtils.currentUserId(), bearerToken);
        ResponseCookie expiredCookie = refreshCookie("", Duration.ZERO);
        return ResponseEntity.ok()
            .header(HttpHeaders.SET_COOKIE, expiredCookie.toString())
            .body(Result.ok(new DeleteAccountResponse(deletedAt)));
    }

    private ResponseEntity<Result<LoginResponse>> withRefreshCookie(Result<LoginResponse> result, String refreshToken, Duration maxAge) {
        return ResponseEntity.ok()
            .header(HttpHeaders.SET_COOKIE, refreshCookie(refreshToken, maxAge).toString())
            .body(result);
    }

    /**
     * 构造 refresh token cookie。
     *
     * <p>path 限定在 /api/auth 下，减少 cookie 被无关接口自动携带的范围。</p>
     */
    private ResponseCookie refreshCookie(String refreshToken, Duration maxAge) {
        return ResponseCookie.from(appProperties.getJwt().getRefreshCookieName(), refreshToken)
            .httpOnly(true)
            .secure(appProperties.getJwt().isCookieSecure())
            .sameSite(appProperties.getJwt().getCookieSameSite())
            .path("/api/auth")
            .maxAge(maxAge)
            .build();
    }

    /**
     * 提取客户端 IP，用于认证限流。
     */
    private String clientIp(HttpServletRequest request) {
        String forwarded = request.getHeader("X-Forwarded-For");
        if (forwarded != null && !forwarded.isBlank()) {
            return forwarded.split(",")[0].trim();
        }
        return request.getRemoteAddr();
    }
}
