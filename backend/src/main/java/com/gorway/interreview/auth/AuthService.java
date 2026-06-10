package com.gorway.interreview.auth;

import com.gorway.interreview.auth.AuthDtos.LoginRequest;
import com.gorway.interreview.auth.AuthDtos.LoginResponse;
import com.gorway.interreview.auth.AuthDtos.RegisterRequest;
import com.gorway.interreview.auth.AuthDtos.RegisterResponse;
import com.gorway.interreview.auth.AuthDtos.SendCodeResponse;
import com.gorway.interreview.auth.AuthDtos.UserDto;
import com.gorway.interreview.common.ApiException;
import com.gorway.interreview.config.AppProperties;
import io.jsonwebtoken.Claims;
import java.security.SecureRandom;
import java.time.Duration;
import java.time.Instant;
import java.util.Base64;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.security.authentication.BadCredentialsException;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 用户认证与会话业务服务 —— 整个登录体系的业务核心。
 *
 * <h2>三个核心流程</h2>
 * <ol>
 *   <li><b>登录</b>：查用户 → 密码校验（时序安全）→ 状态检查 → 签发 JWT + 创建 refresh session</li>
 *   <li><b>刷新</b>：验 refresh token → 撤销旧 session → 创建新 session（同 familyId）→ 签发新 JWT</li>
 *   <li><b>登出</b>：撤销 refresh session + access token jti 入 Redis 拒绝列表</li>
 * </ol>
 *
 * <h2>事务边界</h2>
 * <p>所有写操作都在 {@code @Transactional} 内完成，保证
 * 「签发 JWT + 创建 refresh session」或「撤销旧 + 创建新」的原子性。</p>
 *
 * @see JwtService  JWT 签发与解析
 * @see RefreshTokenSession  refresh token 落库实体
 */
@Service
public class AuthService {

    private static final Logger log = LoggerFactory.getLogger(AuthService.class);

    // ── 依赖注入 ──────────────────────────────────────────────
    private final AppUserRepository userRepository;           // 用户表查询
    private final RefreshTokenSessionRepository refreshTokenRepository; // refresh token session 表
    private final PasswordEncoder passwordEncoder;           // BCrypt 密码比对
    private final JwtService jwtService;                     // JWT 签发/解析
    private final TokenDenylistService denylistService;      // Redis 拒绝列表
    private final AppProperties appProperties;               // 配置（TTL、Cookie 名等）
    private final StringRedisTemplate redisTemplate;         // Redis 操作（验证码、冷却）
    private final EmailVerificationCodeSender emailVerificationCodeSender; // SMTP 发邮件
    private final SecureRandom secureRandom = new SecureRandom(); // 生成随机 token 和验证码

    // ── Redis key 前缀 ────────────────────────────────────────
    // cooldown:send-code:<email>  — 60s 发送冷却，防止连续点击
    // code:register:<email>       — 邮箱验证码，10 分钟有效，注册时校验
    private static final String COOLDOWN_PREFIX = "cooldown:send-code:";
    private static final String CODE_PREFIX = "code:register:";
    private static final Duration DEFAULT_COOLDOWN_TTL = Duration.ofSeconds(60);
    private static final Duration DEFAULT_CODE_TTL = Duration.ofMinutes(10);

    public AuthService(
        AppUserRepository userRepository,
        RefreshTokenSessionRepository refreshTokenRepository,
        PasswordEncoder passwordEncoder,
        JwtService jwtService,
        TokenDenylistService denylistService,
        AppProperties appProperties,
        StringRedisTemplate redisTemplate,
        EmailVerificationCodeSender emailVerificationCodeSender
    ) {
        this.userRepository = userRepository;
        this.refreshTokenRepository = refreshTokenRepository;
        this.passwordEncoder = passwordEncoder;
        this.jwtService = jwtService;
        this.denylistService = denylistService;
        this.appProperties = appProperties;
        this.redisTemplate = redisTemplate;
        this.emailVerificationCodeSender = emailVerificationCodeSender;
    }

    /**
     * 注册新用户 —— 邮箱验证码 → 密码 BCrypt 加密 → 入库。
     *
     * <p>邮箱统一转小写保存，密码只保存 BCrypt 哈希。</p>
     */
    @Transactional
    public RegisterResponse register(RegisterRequest request) {
        // ① 邮箱归一化：去首尾空格 + 转小写，避免 "User@Example.com" 和 "user@example.com" 视为不同
        String normalizedEmail = request.email().trim().toLowerCase();

        // ② 检查邮箱是否已被注册
        if (userRepository.existsByEmailIgnoreCase(normalizedEmail)) {
            throw ApiException.badRequest("Email already registered");
        }

        // ③ 校验邮箱验证码（与 Redis 中比对，通过后立即删除 key → 一次性使用）
        verifyRegistrationCode(normalizedEmail, request.code());

        // ④ 创建用户实体：密码用 BCrypt 慢哈希（防暴力破解），原文不留痕迹
        AppUser user = new AppUser();
        user.setEmail(normalizedEmail);
        user.setNickname(request.nickname().trim());
        user.setPasswordHash(passwordEncoder.encode(request.password()));
        userRepository.save(user);

        return new RegisterResponse(user.getId());
    }

    /**
     * 用户登录 —— 时序安全的密码校验 → 状态检查 → 签发双令牌。
     *
     * <h2>为什么登录要分三步</h2>
     * <ol>
     *   <li><b>密码校验前置</b>：无论用户是否存在都跑一次 BCrypt（~200ms），
     *       消除「查无此人快速返回 vs 密码错误慢速返回」的时序差异。</li>
     *   <li><b>状态检查后置</b>：密码通过后才检查 status==ACTIVE，
     *       防止攻击者通过时序区分「已注册但被禁用」和「未注册」。</li>
     *   <li><b>双令牌签发</b>：access token（JWT，15 分钟，放 response body）
     *       + refresh token（随机串，30 天，通过 Set-Cookie 写浏览器）。</li>
     * </ol>
     *
     * @param userAgent 浏览器 UA，审计用（最多 512 字符）
     * @param ip        客户端 IP，审计用（最多 128 字符）
     * @return 包含 LoginResponse（给 body）和明文 refresh token（给 Cookie 写入）
     */
    @Transactional
    public LoginBundle login(LoginRequest request, String userAgent, String ip) {
        // ── Step 1：查用户（找不到用 null，不抛异常——后面统一处理）──
        AppUser user = userRepository.findByEmailIgnoreCase(request.email()).orElse(null);

        // ── Step 2：密码比对（始终执行！消除时序侧信道）──
        // 用户存在 → 用数据库中真实的 BCrypt 哈希
        // 用户不存在 → 用固定 dummy 哈希（$2a$10$...dummy...），BCrypt 仍会跑满计算，
        //              耗时与真实比对一致，攻击者无法通过响应快慢判断邮箱状态
        boolean passwordMatches = passwordEncoder.matches(request.password(),
            user != null ? user.getPasswordHash()
                : "$2a$10$dummy.dummy.dummy.dummy.dummy.dummy.dummy.dummy.dummy.dummyd");

        // ── Step 3：综合判断（用户存在 + 密码正确）──
        // 用户不存在 → BadCredentialsException（与密码错同一错误消息，进一步模糊信息）
        // 密码错误 → 记录日志（帮助运维排查用户投诉），抛异常
        if (user == null || !passwordMatches) {
            if (user != null) {
                log.warn("Login failed for user {}: wrong password", user.getId());
            }
            throw new BadCredentialsException("Invalid credentials");
        }

        // ── Step 4：状态校验（必须在密码比对之后！）──
        // DISABLED 用户（已注销/被封禁）即使密码正确也不得登录
        if (user.getStatus() != UserStatus.ACTIVE) {
            log.warn("Login rejected for disabled user {}", user.getId());
            throw new BadCredentialsException("Invalid credentials");
        }

        // ── Step 5：签发双令牌 ──

        // 5a. 签发 Access Token（JWT，包含 userId/email/jti，15 分钟后过期）
        JwtService.IssuedAccessToken accessToken = jwtService.issue(user);

        // 5b. 创建 Refresh Token Session（落库 + 返回明文 token）
        //     familyId = 新 UUID → 这是一次全新登录会话
        //     rotatedFromId = null → 没有"上一个"session
        RefreshTokenBundle refreshToken = createRefreshSession(
            user.getId(), UUID.randomUUID(), null, userAgent, ip);

        // LoginBundle.response → 返回给 Controller 写入 Response Body
        // LoginBundle.refreshToken → 返回给 Controller 写入 Set-Cookie 头
        return new LoginBundle(
            new LoginResponse(accessToken.token(), accessToken.expiresIn(), UserDto.from(user)),
            refreshToken.rawToken()
        );
    }

    /**
     * Refresh Token Rotation —— 用旧 refresh token 换新 access token。
     *
     * <h2>核心安全机制：Rotation</h2>
     * <p>每次刷新不只是换 access token——连 refresh token 本身也换新的，旧 session 立即撤销。
     * 这保证了刷新操作是「一次性」的：同一个 refresh token 只能用一次。</p>
     *
     * <h2>为什么需要 Rotation</h2>
     * <p>假设攻击者窃取了 refresh token：</p>
     * <ul>
     *   <li>攻击者用它刷新 → 拿到新 access token</li>
     *   <li>合法用户下次刷新 → 旧 session 被撤销（revokedAt=now）</li>
     *   <li>攻击者再用旧 token → 查数据库 → revokedAt 非空 → 401</li>
     * </ul>
     * <p>一方的正常使用会让另一方的 token 失效。</p>
     *
     * @param rawRefreshToken Cookie 中取出的明文 refresh token
     * @param userAgent       用于新 session 审计
     * @param ip              用于新 session 审计
     * @return LoginBundle（新 access token + 新 refresh token）
     */
    @Transactional
    public LoginBundle refresh(String rawRefreshToken, String userAgent, String ip) {
        // ── ① 参数校验 ──
        if (rawRefreshToken == null || rawRefreshToken.isBlank()) {
            throw ApiException.unauthorized("Refresh token missing");
        }

        // ── ② 验 refresh token ──
        // SHA-256(明文) → 查数据库，三个条件必须同时满足：
        //   token_hash 匹配 ∧ revoked_at IS NULL（未被撤销）∧ expires_at > now（未过期）
        // 数据库不存明文，所以即使数据库泄露也无法伪造 token
        String tokenHash = Hashing.sha256(rawRefreshToken);
        RefreshTokenSession session = refreshTokenRepository
            .findByTokenHashAndRevokedAtIsNullAndExpiresAtAfter(tokenHash, Instant.now())
            .orElseThrow(() -> ApiException.unauthorized("Refresh token invalid"));

        // ── ③ 验用户存在且状态正常 ──
        AppUser user = userRepository.findById(session.getUserId())
            .orElseThrow(() -> ApiException.unauthorized("Refresh token user missing"));
        if (user.getStatus() != UserStatus.ACTIVE) {
            throw ApiException.unauthorized("User disabled");
        }

        // ── ④ 撤销旧 session（Rotation 的关键步骤！）──
        // 标记 revokedAt = now → 这个 refresh token 立即失效
        // JPA 脏检查会自动 UPDATE 数据库行
        session.setRevokedAt(Instant.now());

        // ── ⑤ 创建新 refresh session（继承 familyId，同一会话链）──
        // familyId 继承 → 攻击者和用户的 token 同属一个 family
        // rotatedFromId 指向旧 session → 形成「谁取代了谁」的审计链
        RefreshTokenBundle newRefreshToken = createRefreshSession(
            user.getId(),
            session.getFamilyId(),   // ← 继承！不是新的 UUID
            session.getId(),         // ← 指向被替换的旧 session
            userAgent,
            ip
        );

        // ── ⑥ 签发新 Access Token（JWT，新 jti）──
        JwtService.IssuedAccessToken accessToken = jwtService.issue(user);

        return new LoginBundle(
            new LoginResponse(accessToken.token(), accessToken.expiresIn(), UserDto.from(user)),
            newRefreshToken.rawToken()
        );
    }

    /**
     * 登出当前会话 —— 两根链条同时撤销。
     *
     * <h2>为什么需要两步撤销</h2>
     * <ul>
     *   <li><b>Refresh Token 撤销</b>（数据库）：标记 revokedAt，防止攻击者继续刷新。</li>
     *   <li><b>Access Token 撤销</b>（Redis 拒绝列表）：JWT 本身无状态，签发了就收不回；
     *       但可以把 jti 放进 Redis 拒绝列表，JwtAuthenticationFilter 每次请求都查。
     *       TTL = token 剩余有效期，过期后 Redis 自动清理。</li>
     * </ul>
     *
     * @param rawRefreshToken Cookie 中的明文 refresh token（可能为 null——Cookie 可能已过期）
     * @param bearerToken     请求头 Authorization: Bearer <token>（可能为 null）
     */
    @Transactional
    public void logout(String rawRefreshToken, String bearerToken) {
        // ── ① 撤销 Refresh Token Session ──
        // SHA-256(明文) → 查数据库 → 找到有效 session → 设置 revokedAt = now
        // 如果找不到（token 已过期/已撤销/不存在），跳过即可
        if (rawRefreshToken != null && !rawRefreshToken.isBlank()) {
            refreshTokenRepository
                .findByTokenHashAndRevokedAtIsNullAndExpiresAtAfter(
                    Hashing.sha256(rawRefreshToken), Instant.now())
                .ifPresent(session -> session.setRevokedAt(Instant.now()));
        }

        // ── ② Access Token 加入 Redis 拒绝列表 ──
        // JWT 无法主动失效（无状态），但可以靠「拒绝列表」做有状态撤销：
        //   - 解析 JWT → 取出 jti（JWT ID）和 exp（过期时间）
        //   - Redis: SET auth:access:deny:<jti> = 1, TTL = exp - now
        //   - JwtAuthenticationFilter 每次请求都会检查此 key
        if (bearerToken != null && bearerToken.startsWith("Bearer ")) {
            try {
                // 去掉 "Bearer " 前缀（7 个字符），得到纯 JWT
                Claims claims = jwtService.parse(bearerToken.substring(7));
                // jti → Redis key，TTL 为 token 剩余有效时间（exp - now）
                // 过期后 Redis 自动删除，不浪费内存
                denylistService.denyAccessToken(claims.getId(), claims.getExpiration().toInstant());
            } catch (RuntimeException ex) {
                // token 已经过期/格式异常 → 无需撤销（已经无效了）
                log.debug("Could not deny access token during logout (already expired or malformed)", ex);
            }
        }
    }

    /**
     * 读取当前登录用户资料。
     */
    @Transactional(readOnly = true)
    public UserDto me(UUID userId) {
        return userRepository.findById(userId)
            .map(UserDto::from)
            .orElseThrow(() -> ApiException.notFound("User not found"));
    }

    /**
     * 修改当前用户昵称。
     */
    @Transactional
    public UserDto updateNickname(UUID userId, String nickname) {
        AppUser user = activeUser(userId);
        user.setNickname(nickname.trim());
        return UserDto.from(user);
    }

    /**
     * 修改密码后撤销全部 refresh session → 强制所有设备重新登录。
     * 用户必须用新密码重新走 login 流程。
     */
    @Transactional
    public void updatePassword(UUID userId, String oldPassword, String newPassword, String bearerToken) {
        AppUser user = activeUser(userId);

        // ① 验证当前密码（防止攻击者在已登录状态下改密码）
        if (!passwordEncoder.matches(oldPassword, user.getPasswordHash())) {
            throw new BadCredentialsException("Invalid credentials");
        }

        // ② 更新密码（BCrypt 加密新密码）
        user.setPasswordHash(passwordEncoder.encode(newPassword));

        // ③ 撤销该用户所有的 refresh token session → 所有设备全部下线
        revokeUserSessions(userId);

        // ④ 把当前请求的 access token 加入拒绝列表
        denyBearerToken(bearerToken);
    }

    /**
     * 注销账号：软删除（status=DISABLED）+ 撤销全部 refresh session。
     * 30 天后由定时任务物理删除。
     */
    @Transactional
    public Instant deleteAccount(UUID userId, String bearerToken) {
        AppUser user = activeUser(userId);

        // ① 软删除：设置 status=DISABLED（不物理删除，保留审计痕迹）
        user.setStatus(UserStatus.DISABLED);
        Instant deletedAt = Instant.now();

        // ② 撤销该用户所有 refresh token session → 所有设备立即下线
        revokeUserSessions(userId);

        // ③ 当前 access token 立即失效
        denyBearerToken(bearerToken);

        return deletedAt;
    }

    /**
     * 发送邮箱验证码。
     *
     * <p>校验邮箱未被注册后，生成 6 位数字验证码并通过邮件发送。
     * 验证码存入 Redis，TTL 由配置决定，注册时校验。</p>
     *
     * <p>每次成功发送后设置 60s 冷却（Redis key），冷却期内同邮箱不可再次请求。
     * 冷却在页面刷新后仍然有效，前端通过 {@link #getCooldownSeconds(String)} 恢复倒计时。</p>
     *
     * @return 成功发送时附带 cooldownSeconds（固定 60），供前端启动倒计时
     */
    public SendCodeResponse sendCode(String email) {
        String normalizedEmail = email.trim().toLowerCase();

        // 1. 邮箱冷却检查（先于 IP 限流，避免消耗限流配额）
        Duration cooldownTtl = getCooldownTtl();
        int remaining = cooldownSeconds(normalizedEmail);
        if (remaining > 0) {
            throw ApiException.tooManyRequests("请在 " + remaining + " 秒后重试");
        }

        // 2. 检查邮箱是否已注册
        if (userRepository.existsByEmailIgnoreCase(normalizedEmail)) {
            throw ApiException.badRequest("Email already registered");
        }

        // 3. 生成 6 位验证码，存入 Redis
        String code = String.format("%06d", secureRandom.nextInt(1_000_000));
        Duration codeTtl = getCodeTtl();
        redisTemplate.opsForValue().set(CODE_PREFIX + normalizedEmail, code, codeTtl);

        // 4. 设置冷却
        redisTemplate.opsForValue().set(COOLDOWN_PREFIX + normalizedEmail, "1", cooldownTtl);

        // 5. 发送邮件；失败时清理验证码和冷却，避免用户被一封没发出的邮件卡住。
        try {
            emailVerificationCodeSender.send(normalizedEmail, code, Math.max(1L, codeTtl.toMinutes()));
        } catch (RuntimeException exception) {
            redisTemplate.delete(CODE_PREFIX + normalizedEmail);
            redisTemplate.delete(COOLDOWN_PREFIX + normalizedEmail);
            log.error("Failed to send verification email to {}", normalizedEmail, exception);
            throw exception;
        }

        return new SendCodeResponse((int) cooldownTtl.toSeconds());
    }

    /**
     * 校验邮箱验证码 —— 从 Redis 取预期值比对，通过后立即删除（一次性使用）。
     */
    private void verifyRegistrationCode(String normalizedEmail, String code) {
        String key = CODE_PREFIX + normalizedEmail; // Redis key: code:register:<email>
        String expected = redisTemplate.opsForValue().get(key);
        // 不存在 → 验证码已过期或已被使用
        // 不匹配 → 用户输错了
        if (expected == null || !expected.equals(code.trim())) {
            throw ApiException.badRequest("Invalid verification code");
        }
        // 通过 → 立即删除 Redis key，保证验证码只能使用一次
        redisTemplate.delete(key);
    }

    /**
     * 查询当前邮箱的发送冷却剩余秒数（前端调用）。
     * 前端在页面加载时用此接口恢复倒计时。
     */
    public int getCooldownSeconds(String email) {
        if (email == null || email.isBlank()) {
            return 0;
        }
        return cooldownSeconds(email.trim().toLowerCase());
    }

    /**
     * 查询 Redis 中冷却 key 的剩余 TTL（秒）。
     * key 不存在或 Redis 不可用 → 返回 0（允许发送）。
     */
    private int cooldownSeconds(String normalizedEmail) {
        try {
            Long ttl = redisTemplate.getExpire(COOLDOWN_PREFIX + normalizedEmail, java.util.concurrent.TimeUnit.SECONDS);
            return ttl != null && ttl > 0 ? ttl.intValue() : 0;
        } catch (RuntimeException e) {
            // Redis 不可用时默认放行（更宽容的策略）
            return 0;
        }
    }

    /** 发送冷却 TTL：优先用配置，否则 60s */
    private Duration getCooldownTtl() {
        Duration configured = appProperties.getAuth().getSendCodeCooldown();
        return configured != null && !configured.isNegative() && !configured.isZero()
            ? configured
            : DEFAULT_COOLDOWN_TTL;
    }

    /** 验证码 TTL：优先用配置，否则 10 分钟 */
    private Duration getCodeTtl() {
        Duration configured = appProperties.getAuth().getVerificationCodeTtl();
        return configured != null && !configured.isNegative() && !configured.isZero()
            ? configured
            : DEFAULT_CODE_TTL;
    }

    /**
     * 查找用户并校验状态为 ACTIVE。
     * 多个业务方法复用的前置检查。
     */
    private AppUser activeUser(UUID userId) {
        AppUser user = userRepository.findById(userId)
            .orElseThrow(() -> ApiException.notFound("User not found"));
        if (user.getStatus() != UserStatus.ACTIVE) {
            throw ApiException.forbidden("User disabled");
        }
        return user;
    }

    /**
     * 撤销指定用户所有的 refresh token session。
     * 用于修改密码、注销账号等需要「所有设备强制下线」的场景。
     * SQL: UPDATE refresh_token_session SET revoked_at = now WHERE user_id = ? AND revoked_at IS NULL
     */
    private void revokeUserSessions(UUID userId) {
        refreshTokenRepository.revokeAllByUserId(userId, Instant.now());
    }

    /**
     * 把 Bearer token 的 jti 加入 Redis 拒绝列表。
     * 用于 logout / updatePassword / deleteAccount 后立即让 access token 失效。
     */
    private void denyBearerToken(String bearerToken) {
        if (bearerToken == null || !bearerToken.startsWith("Bearer ")) {
            return;
        }
        try {
            // 去掉 "Bearer " 前缀 → 纯 JWT → parse 提取 jti 和 exp
            Claims claims = jwtService.parse(bearerToken.substring(7));
            // jti 入 Redis，TTL = 剩余有效时间（最多 15 分钟），过期自动清理
            denylistService.denyAccessToken(claims.getId(), claims.getExpiration().toInstant());
        } catch (RuntimeException ex) {
            // token 已过期/格式异常 → 无需撤销
            log.debug("Could not deny bearer token (already expired or malformed)", ex);
        }
    }

    /**
     * 创建 refresh token session —— 生成随机 token → SHA-256 哈希 → 入库。
     *
     * <h2>为什么数据库不存明文 token</h2>
     * <p>即使攻击者拿到了数据库（SQL 注入、备份泄露），也只有 SHA-256 哈希值，
     * 无法反推原始 token 伪造 Cookie。这和存密码只用 BCrypt 同理。</p>
     *
     * <h2>familyId 的两种使用方式</h2>
     * <ul>
     *   <li><b>登录时</b>：familyId = 新 UUID（一次新的登录会话开始）</li>
     *   <li><b>刷新时</b>：familyId = 旧 session.getFamilyId()（继承，同一会话链）</li>
     * </ul>
     *
     * @param userId         用户 UUID
     * @param familyId       登录会话 ID（登录时新 UUID，刷新时继承旧的）
     * @param rotatedFromId  被替换的旧 session ID（登录时为 null）
     * @param userAgent      浏览器 UA，截断到 512 字符后存
     * @param ip             客户端 IP，截断到 128 字符后存
     * @return 明文 refresh token（调用方负责写入 Cookie）
     */
    private RefreshTokenBundle createRefreshSession(
        UUID userId, UUID familyId, UUID rotatedFromId, String userAgent, String ip) {

        // ① 生成 48 字节加密安全的随机数 → Base64 URL-safe 编码
        //    48 字节 = 384 位熵，暴力破解不可行
        String rawToken = randomToken();

        // ② 创建数据库实体
        RefreshTokenSession session = new RefreshTokenSession();
        session.setUserId(userId);
        session.setFamilyId(familyId);
        // ③ SHA-256(明文 token) → 存入 token_hash 列（不存明文！）
        session.setTokenHash(Hashing.sha256(rawToken));
        // ④ 过期时间 = now + 配置的 refresh TTL（默认 30 天）
        session.setExpiresAt(Instant.now().plus(appProperties.getJwt().getRefreshTtl()));
        // ⑤ 审计链：记录被替换的旧 session ID（登录时为 null）
        session.setRotatedFromId(rotatedFromId);
        // ⑥ 审计字段截断后存入（防止超长 User-Agent 撑爆字段）
        session.setUserAgent(trim(userAgent, 512));
        session.setIp(trim(ip, 128));

        refreshTokenRepository.save(session);

        // 明文 token 只在这里返回一次，之后永远不会再出现
        return new RefreshTokenBundle(rawToken);
    }

    /**
     * 生成 48 字节加密安全随机数 → Base64 URL-safe 编码。
     * 48 字节 = 384 位熵，暴力搜索空间 ≈ 2^384。
     */
    private String randomToken() {
        byte[] bytes = new byte[48];
        secureRandom.nextBytes(bytes);  // SecureRandom — JVM 级 CSPRNG，非伪随机
        // Base64 URL-safe 编码：+/ 替换为 -_，无 padding（=）
        return Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
    }

    /**
     * 字符串截断：超长时取前 maxLength 个字符。
     * User-Agent 可能非常长（几百 KB），直接存入会撑爆 VARCHAR 字段。
     */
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
