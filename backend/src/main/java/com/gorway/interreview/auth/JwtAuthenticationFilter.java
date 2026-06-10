package com.gorway.interreview.auth;

import io.jsonwebtoken.Claims;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.util.List;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

/**
 * 从 Authorization Bearer header 解析 JWT，建立 Spring Security 登录态。
 *
 * <h2>过滤器在过滤链中的位置</h2>
 * <p>通过 {@link SecurityConfig} 的 {@code addFilterBefore} 插入到 UsernamePasswordAuthenticationFilter 之前，
 * 确保任何需要认证的端点到达 Controller 时 SecurityContext 已有 {@link AuthPrincipal}。</p>
 *
 * <h2>处理流程</h2>
 * <ol>
 *   <li>从请求头取 {@code Authorization: Bearer <token>}</li>
 *   <li>{@link JwtService#parse} 校验签名、issuer、有效期</li>
 *   <li>{@link TokenDenylistService#isDenied} 检查 jti 是否在拒绝列表中（登出撤销的 token）</li>
 *   <li>查数据库确认用户状态为 ACTIVE（被封禁/已注销的 token 即使签名有效也拒绝）</li>
 *   <li>通过验证 → 构建 {@link AuthPrincipal} → 放入 SecurityContext</li>
 * </ol>
 *
 * <h2>异常处理</h2>
 * <p>任何步骤失败（token 过期、格式错误、jti 被撤销、用户已禁）都只清空 SecurityContext，
 * 不抛异常、不中断过滤链。后续由 Spring Security 的授权规则判断是否放行。</p>
 *
 * <h2>与 Refresh Token 的关系</h2>
 * <p>本过滤器只处理 access token。Refresh token 在 {@link AuthController#refresh} 中
 * 通过 Cookie 读取，不走本过滤器。</p>
 *
 * @see JwtService 签发和解析 token
 * @see TokenDenylistService 撤销后拒绝已签发 token
 */
@Component
public class JwtAuthenticationFilter extends OncePerRequestFilter {

    private static final Logger log = LoggerFactory.getLogger(JwtAuthenticationFilter.class);

    private final JwtService jwtService;
    private final TokenDenylistService denylistService;
    private final AppUserRepository userRepository;

    public JwtAuthenticationFilter(JwtService jwtService, TokenDenylistService denylistService, AppUserRepository userRepository) {
        this.jwtService = jwtService;
        this.denylistService = denylistService;
        this.userRepository = userRepository;
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain filterChain)
        throws ServletException, IOException {
        String header = request.getHeader("Authorization");
        if (header != null && header.startsWith("Bearer ")) {
            authenticate(header.substring(7));
        }
        filterChain.doFilter(request, response);
    }

    /**
     * 解析 JWT → 验签名 → 查拒绝列表 → 验用户状态 → 写入 SecurityContext。
     *
     * <p>四个校验环节按顺序执行，任一失败都静默返回（不抛异常），
     * SecurityContext 保持未认证状态，后续由 Spring Security 授权规则拦截。</p>
     *
     * <p>debug 级别日志记录跳过原因，生产环境不打印敏感 token 内容。</p>
     *
     * @param token 不含 Bearer 前缀的原始 JWT 字符串
     */
    private void authenticate(String token) {
        try {
            // ── ① 解析 JWT（验签名 + issuer + 有效期）──
            // 签名无效 → 抛出异常 → catch 块清空 SecurityContext
            // 过期 → 抛出异常 → catch 块清空 SecurityContext
            // issuer 不匹配 → 抛出异常 → 防止其他系统签发的 token 在本系统被误用
            Claims claims = jwtService.parse(token);

            // ── ② 检查拒绝列表（Redis）──
            // 用户已登出 → jti 在 Redis 中 → 即使 JWT 本身还没过期也拒绝
            // Redis key: auth:access:deny:<jti>
            if (denylistService.isDenied(claims.getId())) {
                return; // 被撤销的 token，不设置认证
            }

            // ── ③ 从 JWT 提取用户 UUID ──
            UUID userId = UUID.fromString(claims.getSubject());

            // ── ④ 验用户状态 ──
            // 查数据库确认 status == ACTIVE
            // 被封禁/已注销的用户即使 token 签名有效也拒绝
            boolean active = userRepository.findById(userId)
                .map(user -> user.getStatus() == UserStatus.ACTIVE)
                .orElse(false);
            if (!active) {
                return; // 用户不可用，不设置认证
            }

            // ── ⑤ 构造认证主体，放入 SecurityContext ──
            // AuthPrincipal = record(userId, email)，业务代码通过 SecurityUtils.currentUserId() 获取
            AuthPrincipal principal = new AuthPrincipal(userId, claims.get("email", String.class));

            // UsernamePasswordAuthenticationToken → Spring Security 标准的认证对象
            // 第三个参数是 authorities（权限列表），目前不使用角色，传空列表
            UsernamePasswordAuthenticationToken authentication =
                new UsernamePasswordAuthenticationToken(principal, null, List.of());

            // 写入当前线程的 SecurityContext —— 后续 Controller 和 Service 都能拿到
            SecurityContextHolder.getContext().setAuthentication(authentication);

        } catch (RuntimeException ex) {
            // 任何步骤失败（token 过期、签名错、用户已注销、Redis 挂了……）
            // 都清空 SecurityContext，不抛异常、不中断过滤链
            // 低级别日志方便运维排查「为什么大量请求认证失败」
            log.debug("JWT authentication skipped: {}", ex.getMessage());
            SecurityContextHolder.clearContext();
        }
    }
}
