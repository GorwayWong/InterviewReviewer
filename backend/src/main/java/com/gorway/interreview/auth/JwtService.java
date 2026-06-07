package com.gorway.interreview.auth;

import com.gorway.interreview.config.AppProperties;
import io.jsonwebtoken.Claims;
import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.security.Keys;
import java.nio.charset.StandardCharsets;
import java.security.Key;
import java.time.Instant;
import java.util.Date;
import java.util.UUID;
import org.springframework.stereotype.Service;

@Service
public class JwtService {

    private final AppProperties appProperties;
    private final Key signingKey;

    public JwtService(AppProperties appProperties) {
        this.appProperties = appProperties;
        String secret = appProperties.getJwt().getSecret();
        if (secret.getBytes(StandardCharsets.UTF_8).length < 32) {
            secret = (secret + "00000000000000000000000000000000").substring(0, 32);
        }
        this.signingKey = Keys.hmacShaKeyFor(secret.getBytes(StandardCharsets.UTF_8));
    }

    public IssuedAccessToken issue(AppUser user) {
        Instant now = Instant.now();
        Instant expiresAt = now.plus(appProperties.getJwt().getAccessTtl());
        String jti = UUID.randomUUID().toString();
        String token = Jwts.builder()
            .issuer(appProperties.getJwt().getIssuer())
            .subject(user.getId().toString())
            .id(jti)
            .claim("email", user.getEmail())
            .issuedAt(Date.from(now))
            .expiration(Date.from(expiresAt))
            .signWith(signingKey)
            .compact();
        return new IssuedAccessToken(token, jti, expiresAt, appProperties.getJwt().getAccessTtl().toSeconds());
    }

    public Claims parse(String token) {
        return Jwts.parser()
            .verifyWith((javax.crypto.SecretKey) signingKey)
            .requireIssuer(appProperties.getJwt().getIssuer())
            .build()
            .parseSignedClaims(token)
            .getPayload();
    }

    public record IssuedAccessToken(String token, String jti, Instant expiresAt, long expiresIn) {
    }
}
