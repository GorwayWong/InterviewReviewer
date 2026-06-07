package com.gorway.interreview.auth;

import com.gorway.interreview.auth.AuthDtos.LoginRequest;
import com.gorway.interreview.auth.AuthDtos.LoginResponse;
import com.gorway.interreview.auth.AuthDtos.RegisterRequest;
import com.gorway.interreview.auth.AuthDtos.RegisterResponse;
import com.gorway.interreview.auth.AuthDtos.UserDto;
import com.gorway.interreview.common.ApiException;
import com.gorway.interreview.config.AppProperties;
import io.jsonwebtoken.Claims;
import java.security.SecureRandom;
import java.time.Instant;
import java.util.Base64;
import java.util.UUID;
import org.springframework.security.authentication.BadCredentialsException;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class AuthService {

    private final AppUserRepository userRepository;
    private final RefreshTokenSessionRepository refreshTokenRepository;
    private final PasswordEncoder passwordEncoder;
    private final JwtService jwtService;
    private final TokenDenylistService denylistService;
    private final AppProperties appProperties;
    private final SecureRandom secureRandom = new SecureRandom();

    public AuthService(
        AppUserRepository userRepository,
        RefreshTokenSessionRepository refreshTokenRepository,
        PasswordEncoder passwordEncoder,
        JwtService jwtService,
        TokenDenylistService denylistService,
        AppProperties appProperties
    ) {
        this.userRepository = userRepository;
        this.refreshTokenRepository = refreshTokenRepository;
        this.passwordEncoder = passwordEncoder;
        this.jwtService = jwtService;
        this.denylistService = denylistService;
        this.appProperties = appProperties;
    }

    @Transactional
    public RegisterResponse register(RegisterRequest request) {
        if (userRepository.existsByEmailIgnoreCase(request.email())) {
            throw ApiException.badRequest("Email already registered");
        }
        AppUser user = new AppUser();
        user.setEmail(request.email().trim().toLowerCase());
        user.setNickname(request.nickname().trim());
        user.setPasswordHash(passwordEncoder.encode(request.password()));
        userRepository.save(user);
        return new RegisterResponse(user.getId());
    }

    @Transactional
    public LoginBundle login(LoginRequest request, String userAgent, String ip) {
        AppUser user = userRepository.findByEmailIgnoreCase(request.email())
            .orElseThrow(() -> new BadCredentialsException("Invalid credentials"));
        if (user.getStatus() != UserStatus.ACTIVE || !passwordEncoder.matches(request.password(), user.getPasswordHash())) {
            throw new BadCredentialsException("Invalid credentials");
        }
        JwtService.IssuedAccessToken accessToken = jwtService.issue(user);
        RefreshTokenBundle refreshToken = createRefreshSession(user.getId(), UUID.randomUUID(), null, userAgent, ip);
        return new LoginBundle(
            new LoginResponse(accessToken.token(), accessToken.expiresIn(), UserDto.from(user)),
            refreshToken.rawToken()
        );
    }

    @Transactional
    public LoginBundle refresh(String rawRefreshToken, String userAgent, String ip) {
        if (rawRefreshToken == null || rawRefreshToken.isBlank()) {
            throw ApiException.unauthorized("Refresh token missing");
        }
        String tokenHash = Hashing.sha256(rawRefreshToken);
        RefreshTokenSession session = refreshTokenRepository
            .findByTokenHashAndRevokedAtIsNullAndExpiresAtAfter(tokenHash, Instant.now())
            .orElseThrow(() -> ApiException.unauthorized("Refresh token invalid"));
        AppUser user = userRepository.findById(session.getUserId())
            .orElseThrow(() -> ApiException.unauthorized("Refresh token user missing"));
        session.setRevokedAt(Instant.now());
        RefreshTokenBundle newRefreshToken = createRefreshSession(
            user.getId(),
            session.getFamilyId(),
            session.getId(),
            userAgent,
            ip
        );
        JwtService.IssuedAccessToken accessToken = jwtService.issue(user);
        return new LoginBundle(
            new LoginResponse(accessToken.token(), accessToken.expiresIn(), UserDto.from(user)),
            newRefreshToken.rawToken()
        );
    }

    @Transactional
    public void logout(String rawRefreshToken, String bearerToken) {
        if (rawRefreshToken != null && !rawRefreshToken.isBlank()) {
            refreshTokenRepository.findByTokenHashAndRevokedAtIsNullAndExpiresAtAfter(Hashing.sha256(rawRefreshToken), Instant.now())
                .ifPresent(session -> session.setRevokedAt(Instant.now()));
        }
        if (bearerToken != null && bearerToken.startsWith("Bearer ")) {
            try {
                Claims claims = jwtService.parse(bearerToken.substring(7));
                denylistService.denyAccessToken(claims.getId(), claims.getExpiration().toInstant());
            } catch (RuntimeException ignored) {
                // Already invalid tokens need no further work.
            }
        }
    }

    @Transactional(readOnly = true)
    public UserDto me(UUID userId) {
        return userRepository.findById(userId)
            .map(UserDto::from)
            .orElseThrow(() -> ApiException.notFound("User not found"));
    }

    private RefreshTokenBundle createRefreshSession(UUID userId, UUID familyId, UUID rotatedFromId, String userAgent, String ip) {
        String rawToken = randomToken();
        RefreshTokenSession session = new RefreshTokenSession();
        session.setUserId(userId);
        session.setFamilyId(familyId);
        session.setTokenHash(Hashing.sha256(rawToken));
        session.setExpiresAt(Instant.now().plus(appProperties.getJwt().getRefreshTtl()));
        session.setRotatedFromId(rotatedFromId);
        session.setUserAgent(trim(userAgent, 512));
        session.setIp(trim(ip, 128));
        refreshTokenRepository.save(session);
        return new RefreshTokenBundle(rawToken);
    }

    private String randomToken() {
        byte[] bytes = new byte[48];
        secureRandom.nextBytes(bytes);
        return Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
    }

    private String trim(String value, int maxLength) {
        if (value == null) {
            return null;
        }
        return value.length() <= maxLength ? value : value.substring(0, maxLength);
    }

    public record LoginBundle(LoginResponse response, String refreshToken) {
    }

    private record RefreshTokenBundle(String rawToken) {
    }
}
