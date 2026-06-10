package com.gorway.interreview.config;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.gorway.interreview.auth.JwtAuthenticationFilter;
import com.gorway.interreview.common.Result;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.http.HttpStatus;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configurers.AbstractHttpConfigurer;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.authentication.UsernamePasswordAuthenticationFilter;
import org.springframework.web.cors.CorsConfiguration;
import org.springframework.web.cors.CorsConfigurationSource;
import org.springframework.web.cors.UrlBasedCorsConfigurationSource;
import java.util.List;

/**
 * Spring Security 过滤链配置。
 *
 * <h2>认证策略</h2>
 * <p>整个系统采用无状态 JWT 认证：</p>
 * <ul>
 *   <li><b>Access Token</b>：短期（默认 15 分钟），通过 Bearer header 传递，存前端内存</li>
 *   <li><b>Refresh Token</b>：长期（默认 7 天），通过 HttpOnly Secure SameSite Cookie 传递，自动附带</li>
 *   <li><b>Token 刷新</b>：前端检测到 401 后，用 Cookie 中的 refresh token 换取新 access token</li>
 *   <li><b>Token 撤销</b>：登出时 access token 的 jti 加入 Redis 拒绝列表，refresh token session 标记 revoked</li>
 * </ul>
 *
 * <h2>开放端点</h2>
 * <ul>
 *   <li><b>/api/auth/register、login、refresh、send-code</b>：注册登录流</li>
 *   <li><b>/api/auth/captcha、send-code-cooldown</b>：验证码和冷却查询</li>
 *   <li><b>/swagger-ui/**、/v3/api-docs/**</b>：API 文档</li>
 *   <li><b>/actuator/health</b>：健康检查</li>
 *   <li>其余 /api/** 均需认证</li>
 * </ul>
 *
 * <h2>CORS</h2>
 * <p>前端通过 nginx 反向代理访问时一般不触发 CORS，但配置仍然放行以
 * 支持潜在的直接跨域场景。allowedHeaders 显式列出常见请求头，
 * 与 allowCredentials(true) 兼容。</p>
 */
@Configuration
public class SecurityConfig {

    private final AppProperties appProperties;
    private final ObjectMapper objectMapper;

    public SecurityConfig(AppProperties appProperties, ObjectMapper objectMapper) {
        this.appProperties = appProperties;
        this.objectMapper = objectMapper;
    }

    /**
     * CORS 配置源。
     *
     * <p>允许前端跨域访问；开发环境 Vite dev server 通过 proxy 转发时虽然不触发
     * CORS，但生产部署或直接访问后端时浏览器会发送 OPTIONS 预检，必须在此放行。</p>
     */
    @Bean
    CorsConfigurationSource corsConfigurationSource() {
        CorsConfiguration configuration = new CorsConfiguration();
        configuration.setAllowedOriginPatterns(appProperties.getCors().getAllowedOriginPatterns());
        configuration.setAllowedMethods(List.of("GET", "POST", "PUT", "PATCH", "DELETE", "OPTIONS"));
        configuration.setAllowedHeaders(List.of("Authorization", "Content-Type", "X-Requested-With", "X-Trace-Id"));
        configuration.setAllowCredentials(true);
        configuration.setMaxAge(3600L);
        UrlBasedCorsConfigurationSource source = new UrlBasedCorsConfigurationSource();
        source.registerCorsConfiguration("/**", configuration);
        return source;
    }

    @Bean
    SecurityFilterChain securityFilterChain(HttpSecurity http, JwtAuthenticationFilter jwtAuthenticationFilter)
        throws Exception {
        return http
            .cors(cors -> cors.configurationSource(corsConfigurationSource()))
            .csrf(AbstractHttpConfigurer::disable)
            .sessionManagement(session -> session.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
            .exceptionHandling(exception -> exception
                .authenticationEntryPoint((request, response, authException) ->
                    writeError(response, HttpStatus.UNAUTHORIZED, "Authentication required"))
                .accessDeniedHandler((request, response, accessDeniedException) ->
                    writeError(response, HttpStatus.FORBIDDEN, "Access denied")))
            .authorizeHttpRequests(auth -> auth
                .requestMatchers(HttpMethod.OPTIONS, "/**").permitAll()
                .requestMatchers(HttpMethod.POST, "/api/auth/register", "/api/auth/login", "/api/auth/refresh", "/api/auth/send-code").permitAll()
                .requestMatchers(HttpMethod.GET, "/api/auth/captcha", "/api/auth/send-code-cooldown").permitAll()
                .requestMatchers("/swagger-ui.html", "/swagger-ui/**", "/v3/api-docs/**").permitAll()
                .requestMatchers("/actuator/health").permitAll()
                .requestMatchers("/api/**").authenticated()
                .anyRequest().permitAll())
            .addFilterBefore(jwtAuthenticationFilter, UsernamePasswordAuthenticationFilter.class)
            .build();
    }

    private void writeError(HttpServletResponse response, HttpStatus status, String message) throws java.io.IOException {
        response.setStatus(status.value());
        response.setContentType(MediaType.APPLICATION_JSON_VALUE);
        objectMapper.writeValue(response.getWriter(), Result.error(status.value(), message));
    }
}
