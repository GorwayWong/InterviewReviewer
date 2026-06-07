package com.gorway.interreview.auth;

import com.gorway.interreview.auth.AuthDtos.LoginRequest;
import com.gorway.interreview.auth.AuthDtos.LoginResponse;
import com.gorway.interreview.auth.AuthDtos.RegisterRequest;
import com.gorway.interreview.auth.AuthDtos.RegisterResponse;
import com.gorway.interreview.auth.AuthDtos.UserDto;
import com.gorway.interreview.common.RedisRateLimitService;
import com.gorway.interreview.common.Result;
import com.gorway.interreview.config.AppProperties;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import java.time.Duration;
import org.springframework.http.HttpHeaders;
import org.springframework.http.ResponseCookie;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.http.ResponseEntity;

@RestController
@RequestMapping("/api/auth")
public class AuthController {

    private final AuthService authService;
    private final AppProperties appProperties;
    private final RefreshTokenCookieResolver refreshTokenCookieResolver;
    private final RedisRateLimitService rateLimitService;

    public AuthController(
        AuthService authService,
        AppProperties appProperties,
        RefreshTokenCookieResolver refreshTokenCookieResolver,
        RedisRateLimitService rateLimitService
    ) {
        this.authService = authService;
        this.appProperties = appProperties;
        this.refreshTokenCookieResolver = refreshTokenCookieResolver;
        this.rateLimitService = rateLimitService;
    }

    @PostMapping("/register")
    public Result<RegisterResponse> register(@Valid @RequestBody RegisterRequest request, HttpServletRequest servletRequest) {
        rateLimitService.requireAllowed(
            "auth:register:" + clientIp(servletRequest),
            appProperties.getRateLimit().getAuthRegister(),
            "Too many registration attempts, please try again later"
        );
        return Result.ok(authService.register(request));
    }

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

    @PostMapping("/refresh")
    public ResponseEntity<Result<LoginResponse>> refresh(HttpServletRequest servletRequest) {
        String refreshToken = refreshTokenCookieResolver.resolve(servletRequest);
        AuthService.LoginBundle bundle = authService.refresh(refreshToken, servletRequest.getHeader("User-Agent"), clientIp(servletRequest));
        return withRefreshCookie(Result.ok(bundle.response()), bundle.refreshToken(), appProperties.getJwt().getRefreshTtl());
    }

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

    @GetMapping("/me")
    public Result<UserDto> me() {
        return Result.ok(authService.me(SecurityUtils.currentUserId()));
    }

    private ResponseEntity<Result<LoginResponse>> withRefreshCookie(Result<LoginResponse> result, String refreshToken, Duration maxAge) {
        return ResponseEntity.ok()
            .header(HttpHeaders.SET_COOKIE, refreshCookie(refreshToken, maxAge).toString())
            .body(result);
    }

    private ResponseCookie refreshCookie(String refreshToken, Duration maxAge) {
        return ResponseCookie.from(appProperties.getJwt().getRefreshCookieName(), refreshToken)
            .httpOnly(true)
            .secure(appProperties.getJwt().isCookieSecure())
            .sameSite(appProperties.getJwt().getCookieSameSite())
            .path("/api/auth")
            .maxAge(maxAge)
            .build();
    }

    private String clientIp(HttpServletRequest request) {
        String forwarded = request.getHeader("X-Forwarded-For");
        if (forwarded != null && !forwarded.isBlank()) {
            return forwarded.split(",")[0].trim();
        }
        return request.getRemoteAddr();
    }
}
