# InterReview 登录鉴权逻辑详解

> 本文档从零开始讲解 InterReview 的登录鉴权体系，包括双令牌设计、JWT、Refresh Token Rotation、Cookie 安全策略、以及前后端的完整交互链路。适合对认证系统不太熟悉的开发者阅读。

---

## 目录

- [1. 先理解问题：为什么需要"登录"](#1-先理解问题为什么需要登录)
- [2. 双令牌体系：Access Token + Refresh Token](#2-双令牌体系access-token--refresh-token)
- [3. Access Token 详解：JWT](#3-access-token-详解jwt)
- [4. Refresh Token 详解：有状态的数据库会话](#4-refresh-token-详解有状态的数据库会话)
- [5. 后端 Auth 模块：14 个类各司其职](#5-后端-auth-模块14-个类各司其职)
- [6. 完整流程走一遍](#6-完整流程走一遍)
  - [6.1 注册](#61-注册)
  - [6.2 登录](#62-登录)
  - [6.3 日常请求：过滤器自动认证](#63-日常请求过滤器自动认证)
  - [6.4 静默刷新：无感续期](#64-静默刷新无感续期)
  - [6.5 退出登录：全面撤销](#65-退出登录全面撤销)
- [7. Refresh Token Rotation 详解](#7-refresh-token-rotation-详解)
- [8. 安全设计要点](#8-安全设计要点)
- [9. 关键代码位置索引](#9-关键代码位置索引)

---

## 1. 先理解问题：为什么需要「登录」

### 1.1 HTTP 是无状态的

HTTP 协议本身**不记得**上一个请求是谁发的。每个请求都是独立的。

```
请求 1: GET /api/practice/session      ← 服务器：这是谁？不知道
请求 2: POST /api/practice/session/items/xxx/review  ← 服务器：这又是谁？还是不知道
```

如果每次请求都让用户输入邮箱+密码，那这个应用根本没法用。所以需要一种机制让服务器「认出」连续请求来自同一个已认证的用户。

### 1.2 两种主流方案

**方案 A：Session（服务端状态）**

服务器在内存里记一个 session，给浏览器一个 sessionId cookie。每次请求浏览器自动带 cookie，服务器查内存找到对应用户。

```
登录 → 服务器 createSession(userId) → 返回 Set-Cookie: sessionId=abc123
请求 → 浏览器自动带 Cookie: sessionId=abc123 → 服务器查内存找到 userId
```

缺点：服务器要维护状态，多台服务器要共享 session。

**方案 B：JWT（客户端状态）**

服务器把用户信息签个名，直接给浏览器。浏览器每次请求带上这个签名数据，服务器验签名就行。

```
登录 → 服务器 签发 JWT（签名：这个人确实是 userId=xxx）→ 返回给前端
请求 → 前端带 Authorization: Bearer <JWT> → 服务器验签名通过
```

缺点：JWT 一旦签发就无法撤销——除非等到它自己过期。

### 1.3 InterReview 的方案：双令牌

取两者之长：

| 令牌 | 类型 | 特点 |
|------|------|------|
| **Access Token** | JWT（方案 B） | 短命 15 分钟，每次请求带，高性能 |
| **Refresh Token** | 数据库记录（方案 A） | 长命 30 天，只用来换 access token，可撤销 |

这就是本章接下来要展开的核心设计。

---

## 2. 双令牌体系：Access Token + Refresh Token

### 2.1 对比表

| | Access Token | Refresh Token |
|---|---|---|
| **格式** | JWT（HMAC-SHA256 签名） | 48 字节随机字符串，Base64 编码 |
| **有效期** | 15 分钟（可配置） | 30 天（可配置） |
| **存放位置** | 前端 Pinia 内存（JS 变量） | 浏览器 HttpOnly Cookie |
| **传输方式** | `Authorization: Bearer <token>` | 浏览器自动携带 Cookie |
| **能否被 JS 读取** | ✅ 能（在内存中） | ❌ 不能（HttpOnly） |
| **能否被撤销** | ✅ 通过 Redis 拒绝列表 | ✅ 通过数据库 revokedAt |
| **泄露后果** | 攻击者 15 分钟内有权限 | 攻击者读不到；即使读到，下次合法用户刷新就失效 |

### 2.2 为什么需要两个？

如果只有一个长命的 JWT（比如 30 天）：

| 场景 | 后果 |
|------|------|
| 用户在网吧登录后离开 | JWT 在内存中，网吧电脑可能被植入恶意脚本读取，攻击者 30 天内都能冒充用户 |
| 用户发现异常想撤销 | JWT 无状态，签发了就无法收回——只能改 JWT 密钥，所有用户全部下线 |

如果只有一个短命的 JWT（比如 15 分钟）：

| 场景 | 后果 |
|------|------|
| 用户正常使用 | 每 15 分钟弹一次登录框，体验极差 |

双令牌解决方式：access token 短命（泄露窗口小），refresh token 长命但只用来换 access token（使用频率低，且 HttpOnly Cookie 无法被 XSS 读取）。

### 2.3 分工

```
每次调业务接口（查题目、提交评分）
  → 带 Access Token → 后端验 JWT 签名（快，不用查数据库）

Access Token 过期了
  → 带 Refresh Token（Cookie）→ 后端查数据库校验 → 换新 Access Token

用户登出
  → Access Token → 加入 Redis 拒绝列表（立即失效）
  → Refresh Token → 标记数据库 revokedAt（立即失效）
```

---

## 3. Access Token 详解：JWT

### 3.1 JWT 是什么

JWT（JSON Web Token）是一个**带签名的 JSON**。长得像这样：

```
eyJhbGciOiJIUzI1NiJ9.eyJzdWIiOiJ1c2VyLTEyMyIsImp0aSI6ImFiY2RlZiIsImlhdCI6MTcwMDAwMDAwMCwiZXhwIjoxNzAwMDAwOTAwfQ.签名部分
```

用 `.` 分隔成三段：

| 段 | 内容 | 说明 |
|----|------|------|
| Header | `{"alg":"HS256","typ":"JWT"}` | 告诉验证方用什么算法验签 |
| Payload | `{"sub":"user-123","jti":"abcdef","iat":1700000000,"exp":1700000900}` | 实际数据，任何人 Base64 解码都能看到 |
| Signature | HMAC-SHA256(Header + "." + Payload, 密钥) | 防篡改：密钥只有服务器知道 |

### 3.2 InterReview 的 JWT 里面有什么

```java
// JwtService.java — issue()
String token = Jwts.builder()
    .issuer("interreview")                         // iss — 谁签发的
    .subject(user.getId().toString())              // sub — 用户 UUID
    .id(UUID.randomUUID().toString())              // jti — 这个 token 的唯一 ID
    .claim("email", user.getEmail())               // 自定义字段 — 用户邮箱
    .issuedAt(Date.from(now))                      // iat — 签发时间
    .expiration(Date.from(expiresAt))              // exp — 过期时间
    .signWith(signingKey)                          // 签名 — HMAC-SHA256
    .compact();
```

解码后的 Payload 大概长这样：

```json
{
  "iss": "interreview",
  "sub": "550e8400-e29b-41d4-a716-446655440000",
  "jti": "a1b2c3d4-e5f6-7890-abcd-ef1234567890",
  "email": "user@example.com",
  "iat": 1700000000,
  "exp": 1700000900
}
```

### 3.3 各字段的用途

| 字段 | 用途 |
|------|------|
| `iss`（issuer） | 防止不同系统签发的 token 混用 |
| `sub`（subject） | 标识「这个 token 属于谁」→ 后端据此做用户数据隔离 |
| `jti`（JWT ID） | **最关键的安全字段**。登出时把这个 jti 放入 Redis 拒绝列表，token 就立即失效，不用等过期 |
| `email` | 非标准字段，前端展示用，后端日志用 |
| `iat`（issued at） | 签发时间 |
| `exp`（expiration） | 过期时间 |

### 3.4 JWT 的签名到底在保护什么

```
如果攻击者篡改 Payload 里的 sub：
  {"sub":"victim-uuid"} → 改成 → {"sub":"attacker-uuid"}

验证时：服务器用密钥重新计算签名，发现和原始签名不一致 → 拒绝

JWT 不能防「读取」——Payload 只是 Base64 编码，任何人都能解码看内容。
JWT 只防「篡改」——没有密钥的攻击者无法生成合法签名。
```

---

## 4. Refresh Token 详解：有状态的数据库会话

### 4.1 为什么不用 JWT 当 refresh token

JWT 是无状态的——签发了就收不回来。如果 JWT 当 refresh token：

```
攻击者偷到 refresh JWT → 无限刷新 access token → 直到 JWT 过期（30 天）
```

有状态的数据库方案：

```
攻击者偷到 refresh token → 下次合法用户刷新 → 旧 session 被标记 revokedAt
→ 攻击者再刷新 → 查数据库 → revokedAt 非空 → 拒绝
```

### 4.2 refresh_token_session 表结构

```sql
refresh_token_session
├── id              — 主键 UUID
├── user_id         — 属于哪个用户
├── family_id       — 属于哪个登录会话
├── token_hash      — refresh token 明文的 SHA-256（不存明文！）
├── expires_at      — 过期时间
├── revoked_at      — null = 仍可用，有值 = 已撤销
├── rotated_from_id — 从哪个旧 session 轮换而来
├── user_agent      — 浏览器标识（审计用）
├── ip              — 登录 IP（审计用）
└── created_at      — 创建时间
```

### 4.3 为什么只存哈希

```
用户登录 → 后端生成 token = "abc123..."
         → 存数据库：token_hash = SHA256("abc123...") = "d4e5f6..."
         → 返回前端：Set-Cookie: refresh_token=abc123...（明文）

数据库泄露 → 攻击者拿到了 "d4e5f6..."
           → SHA-256 不可逆，无法反推 "abc123..."
           → 无法伪造 Cookie 发起刷新请求
```

### 4.4 familyId 是什么

**不是按用户，也不是按浏览器——是按每次「新登录」来区分。**

```java
// login() 中：
createRefreshSession(userId, UUID.randomUUID(), null, ...)
//                           ↑ 新 UUID = 新会话开始

// refresh() 中：
createRefreshSession(userId, oldSession.getFamilyId(), oldSession.getId(), ...)
//                           ↑ 继承同一个 familyId
```

| 场景 | familyId |
|------|----------|
| 用户在 Chrome 登录 | familyId = AAAA |
| 同一用户在 Chrome 连续刷新 5 次 | 5 个 session 都是 familyId = AAAA |
| 用户换 Safari 重新登录 | familyId = BBBB（新会话） |
| 用户清除了浏览器缓存，被迫重新登录 | familyId = CCCC（新会话） |

### 4.5 rotatedFromId 是什么

指向上一个被替换的 session。形成一条可追溯的链：

```
session-1: familyId=AAAA,  revokedAt=null,    rotatedFromId=null
session-2: familyId=AAAA,  revokedAt=null,    rotatedFromId=session-1
session-3: familyId=AAAA,  revokedAt=null,    rotatedFromId=session-2
```

这有什么用？如果有一天发现在短时间内 session-1 和 session-2 **都**被使用了，说明可能有两个人在共享同一个 refresh token——一个可能是攻击者。

---

## 5. 后端 Auth 模块：14 个类各司其职

```
auth/
│
│  ═══ 用户实体 ═══
├── AppUser.java                     — users 表：userId, email, passwordHash, nickname, status(ACTIVE/DISABLED)
├── AppUserRepository.java           — 数据库查询：findByEmailIgnoreCase, existsByEmailIgnoreCase
├── UserStatus.java                  — 枚举：ACTIVE / DISABLED（注销后标记为 DISABLED）
│
│  ═══ HTTP 层 ═══
├── AuthController.java              — 接收请求、IP 限流、构造 Cookie、调用 Service
├── AuthService.java                 — 所有业务逻辑（login, register, refresh, logout, sendCode, updatePassword, deleteAccount）
├── AuthDtos.java                    — 请求/响应 DTO（LoginRequest, RegisterRequest, UserDto 等）
│
│  ═══ Access Token 体系 ═══
├── JwtService.java                  — 签发 JWT (issue)、验证并解析 JWT (parse)
├── JwtAuthenticationFilter.java     — Spring Security 过滤器：每个请求拦截 Bearer token → 建立 SecurityContext
├── AuthPrincipal.java               — SecurityContext 中的用户身份 record(userId, email)
├── SecurityUtils.java               — 工具类：currentUserId() 从 SecurityContext 拿当前用户
│
│  ═══ Refresh Token 体系 ═══
├── RefreshTokenSession.java         — refresh_token_session 表实体
├── RefreshTokenSessionRepository.java — 查询：按 hash 找有效 session；批量撤销
├── RefreshTokenCookieResolver.java  — 从 HttpOnly Cookie 取 refresh token 明文
│
│  ═══ 辅助组件 ═══
├── TokenDenylistService.java        — Redis 拒绝列表（登出后 jti 立即失效）
├── EmailVerificationCodeSender.java — SMTP 邮件发送
├── Hashing.java                     — SHA-256 工具类
└── package-info.java
```

### 各类之间的调用关系

```
浏览器请求
  │
  ├── 注册/登录/刷新/登出 → AuthController → AuthService
  │                              │               ├── AppUserRepository (查用户)
  │                              │               ├── JwtService (签发/解析 JWT)
  │                              │               ├── RefreshTokenSessionRepository (查 refresh session)
  │                              │               ├── TokenDenylistService (拒绝列表)
  │                              │               ├── EmailVerificationCodeSender (发邮件)
  │                              │               └── Hashing (SHA-256)
  │                              │
  │                              └── 构造 Set-Cookie 响应头
  │
  └── 日常业务请求 → JwtAuthenticationFilter → JwtService.parse()
                       │                         └── 验签名 + issuer
                       ├── TokenDenylistService.isDenied(jti)  → 查 Redis
                       ├── AppUserRepository.findById(userId)   → 验状态 ACTIVE
                       └── SecurityContextHolder(AuthPrincipal)
                              │
                              └── Controller 通过 SecurityUtils.currentUserId() 拿当前用户
```

---

## 6. 完整流程走一遍

### 6.1 注册

```
┌─ 前端 ───────────────────────────────┐  ┌─ 后端 ──────────────────────────────────────┐
│                                       │  │                                               │
│ ① 输入邮箱 → 点「发送验证码」            │  │                                               │
│                                       │  │                                               │
│ ② 弹出图形验证码对话框                    │  │  GET /auth/captcha                           │
│   输入 4 位数字                         │  │  → 生成 CaptchaService.CaptchaBundle          │
│                                       │  │     (token + base64 图片)                     │
│                                       │  │                                               │
│ ③ 确认图形验证码                        │  │  POST /auth/send-code                        │
│                                       │  │  → 校验图形验证码                               │
│                                       │  │  → 检查邮箱未注册                               │
│                                       │  │  → 检查 60s 冷却                               │
│                                       │  │  → 生成 6 位数字 → Redis code:register:<email> │
│                                       │  │  → SMTP 发邮件                                 │
│                                       │  │  → 设置冷却 cooldown:send-code:<email>         │
│                                       │  │                                               │
│ ④ 收到邮件，输入验证码 + 昵称 + 密码       │  │                                               │
│                                       │  │                                               │
│ ⑤ 点「注册」                            │  │  POST /auth/register                         │
│                                       │  │  → 校验邮箱验证码（Redis 比对）→ 通过即删除       │
│                                       │  │  → email 小写归一化                            │
│                                       │  │  → password 用 BCrypt 哈希                    │
│                                       │  │  → 存入 app_user 表                           │
│                                       │  │                                               │
│ ⑥ 收到「注册成功」→ 跳转 /login          │  │                                               │
└───────────────────────────────────────┘  └───────────────────────────────────────────────┘
```

### 6.2 登录

这是最关键的一步——同时签发 access token 和 refresh token。

```
┌─ 前端 ───────────────────────────────────────┐  ┌─ 后端 ───────────────────────────────────────────┐
│                                               │  │                                                  │
│ ① POST /api/auth/login                        │  │                                                  │
│    { email, password }                         │  │                                                  │
│                                               │  │  AuthController.login()                          │
│                                               │  │    → IP 限流检查 ✅                                │
│                                               │  │    → AuthService.login()                         │
│                                               │  │                                                  │
│                                               │  │    ② 查用户：userRepository.findByEmail(email)      │
│                                               │  │                                                  │
│                                               │  │    ③ 密码校验（时序安全）：                         │
│                                               │  │       用户存在 → BCrypt.matches(密码, 真实hash)     │
│                                               │  │       用户不存在 → BCrypt.matches(密码, dummy哈希) │
│                                               │  │       ↑ 无论用户存不存在，都跑一次 BCrypt（~200ms）  │
│                                               │  │       攻击者无法通过响应快慢判断邮箱是否注册          │
│                                               │  │                                                  │
│                                               │  │    ④ 状态校验：user.status == ACTIVE               │
│                                               │  │                                                  │
│                                               │  │    ⑤ 签发 Access Token                            │
│                                               │  │       JwtService.issue(user)                     │
│                                               │  │       → JWT { sub=userId, jti=随机UUID,           │
│                                               │  │                email=邮箱, exp=now+15min }         │
│                                               │  │       → HMAC-SHA256 签名                          │
│                                               │  │                                                  │
│                                               │  │    ⑥ 创建 Refresh Token Session                   │
│                                               │  │       生成 48 字节随机 token                       │
│                                               │  │       SHA-256(token) → 存入数据库 token_hash       │
│                                               │  │       familyId = 新 UUID                          │
│                                               │  │       rotatedFromId = null                        │
│                                               │  │       userAgent / ip 截断后存入（审计用）            │
│                                               │  │                                                  │
│ ⑦ 收到响应：                                    │  │  返回给 Controller：                              │
│                                               │  │                                                  │
│    Response Body:                             │  │    LoginBundle {                                 │
│    {                                         │  │      response: LoginResponse {                    │
│      "accessToken": "eyJhbGciOi...",         │  │        accessToken: "eyJhbGciOi...",              │
│      "expiresIn": 900,                       │  │        expiresIn: 900,                            │
│      "user": { ... }                         │  │        user: { id, email, nickname }              │
│    }                                         │  │      },                                           │
│                                              │  │      refreshToken: "abc123..."(明文)               │
│    Set-Cookie:                                │  │    }                                              │
│      refresh_token=abc123...;                 │  │                                                  │
│      HttpOnly; Secure; SameSite=Lax;          │  │  AuthController.refreshCookie()                   │
│      Path=/api/auth; Max-Age=2592000          │  │    → 把 refreshToken 明文写入 Set-Cookie 头        │
│                                              │  │      HttpOnly  → JS 不可读                         │
│    ┌──────────────────────┐                  │  │      Secure    → 只通过 HTTPS 传输                   │
│    │ authStore.setSession │                  │  │      SameSite  → 防止 CSRF                         │
│    │ accessToken=内存     │                  │  │      Path      → 只在 /api/auth 路径携带             │
│    │ user=响应体           │                  │  │      Max-Age   → 30 天                             │
│    └──────────────────────┘                  │  │                                                  │
│                                              │  │                                                  │
│ ⑧ router.push(redirect 或 '/')               │  │                                                  │
└───────────────────────────────────────────────┘  └──────────────────────────────────────────────────┘
```

**登录结束时**：

| 位置 | 存了什么 |
|------|----------|
| 前端 Pinia 内存 | `accessToken` = `"eyJhbGciOi..."`, `user` = `{ id, email, nickname }` |
| 浏览器 Cookie | `refresh_token` = `"abc123..."`（HttpOnly，JS 不能读） |
| 数据库 `refresh_token_session` | 新行：`token_hash` = SHA256("abc123..."), `revoked_at` = null, `family_id` = 新 UUID |
| 数据库 `app_user` | passwordHash 已经从 BCrypt 输出中得知该用户存在 |

### 6.3 日常请求：过滤器自动认证

用户登录后每次请求「练习」「导入」「查资料」等业务接口时，不需要再传密码：

```
┌─ 前端 ──────────────────────────────────────┐  ┌─ 后端 ────────────────────────────────────────┐
│                                              │  │                                               │
│ axios 请求拦截器自动加头：                       │  │                                               │
│   Authorization: Bearer eyJhbGciOi...         │  │                                               │
│                                              │  │  JwtAuthenticationFilter.doFilterInternal()   │
│ GET /api/practice/session                    │  │    │                                          │
│                                              │  │    ├─ ① 从请求头取 "Authorization: Bearer xxx"│
│                                              │  │    │                                          │
│                                              │  │    ├─ ② JwtService.parse(token)               │
│                                              │  │    │   验 HMAC-SHA256 签名                     │
│                                              │  │    │   验 issuer == "interreview"              │
│                                              │  │    │   验 exp > now                            │
│                                              │  │    │   → 拿到 sub=userId, jti=xxxx, email=xxx │
│                                              │  │    │                                          │
│                                              │  │    ├─ ③ TokenDenylistService.isDenied(jti)    │
│                                              │  │    │   查 Redis: auth:access:deny:<jti>        │
│                                              │  │    │   → 如果在，说明已登出，token 被撤销         │
│                                              │  │    │                                          │
│                                              │  │    ├─ ④ 查用户状态                             │
│                                              │  │    │   user.status == ACTIVE ?                 │
│                                              │  │    │   → DISABLED 的用户即使 token 有效也拒绝    │
│                                              │  │    │                                          │
│                                              │  │    └─ ⑤ 全部通过                              │
│                                              │  │       SecurityContextHolder.setAuthentication│
│                                              │  │       (AuthPrincipal(userId, email))          │
│                                              │  │                                              │
│ 收到响应                                       │  │  PracticeController.session()                │
│                                              │  │    SecurityUtils.currentUserId()              │
│                                              │  │    → 拿到当前用户 UUID                         │
│                                              │  │    → 按 userId 隔离数据                       │
└──────────────────────────────────────────────┘  └──────────────────────────────────────────────┘
```

### 6.4 静默刷新：无感续期

Access token 只有 15 分钟有效期。过期后用户不需要重新登录——系统自动用 refresh token 换新的 access token。

**触发时机有两个：**

```
时机 1 — 路由守卫（guards.ts）

用户刷新浏览器 → Pinia 内存清空 → 访问 / (练习页, requiresAuth)
  → 路由守卫检查：内存里没有 accessToken
  → 调用 authStore.refresh()
  → POST /api/auth/refresh（浏览器自动带 Cookie）
  → 成功 → setSession(newTokens) → 正常进入页面
  → 失败 → 跳转 /login

时机 2 — axios 响应拦截器（http.ts）

用户正常使用中，access token 刚好过期
  → 请求返回 401
  → axios 拦截器：不是 refresh 接口自己 → 调 authStore.refresh()
  → POST /api/auth/refresh
  → 成功 → setSession(newTokens) → 用新 token 重放原请求
  → 失败 → 清空内存 → 跳转 /login
```

**后端处理（Refresh Token Rotation）：**

```
POST /api/auth/refresh
（浏览器自动带 Cookie: refresh_token=abc123...）

后端 AuthService.refresh()：

①  SHA-256("abc123...") → "d4e5f6..."

②  查数据库：
    SELECT * FROM refresh_token_session
    WHERE token_hash = "d4e5f6"
      AND revoked_at IS NULL        ← 没被撤销
      AND expires_at > now()         ← 还没过期

    → 找到了 → session-1

③  验用户状态：ACTIVE

④  撤销旧的：
    UPDATE refresh_token_session SET revoked_at = now()
    WHERE id = session-1.id
    ← 旧的立即失效！

⑤  创建新的：
    INSERT INTO refresh_token_session (
      user_id, family_id, token_hash, rotated_from_id, ...
    ) VALUES (
      userId,  session-1.familyId（继承！）, SHA256(newToken), session-1.id, ...
    )

⑥  签发新 Access Token（JWT，新的 jti）

⑦  返回：
    Response Body → { accessToken: 新 JWT, expiresIn: 900, user: {...} }
    Set-Cookie   → refresh_token=新Token; HttpOnly; ...（Cookie 也被更新！）
```

```mermaid
sequenceDiagram
    participant B as 浏览器
    participant F as 前端 (Pinia)
    participant N as nginx
    participant A as AuthController
    participant S as AuthService
    participant DB as PostgreSQL
    participant J as JwtService

    Note over B,F: Access Token 过期（或内存清空）

    F->>B: POST /api/auth/refresh<br/>(Cookie: refresh_token=abc123)
    B->>N: POST /api/auth/refresh + Cookie
    N->>A: POST /api/auth/refresh + Cookie

    A->>A: IP 限流检查
    A->>A: CookieResolver.resolve() → "abc123"

    A->>S: refresh("abc123", userAgent, ip)

    S->>S: tokenHash = SHA256("abc123") → "d4e5f6"
    S->>DB: find by tokenHash=d4e5f6, revokedAt=null, expiresAt>now
    DB-->>S: session-1 (familyId=AAAA)

    S->>DB: find user by session-1.userId
    DB-->>S: user (status=ACTIVE ✅)

    S->>DB: UPDATE session-1 SET revoked_at=now
    Note over DB: 旧 token 立即失效

    S->>DB: INSERT new session<br/>familyId=AAAA, rotatedFromId=session-1
    Note over DB: 新 token，同一 family 链

    S->>J: jwtService.issue(user)
    J-->>S: new accessToken (jti=新UUID)

    S-->>A: LoginBundle(new accessToken, new refreshToken)
    A-->>N: Body: { accessToken, user }<br/>Set-Cookie: refresh_token=新Token
    N-->>B: 200 + Set-Cookie
    B-->>F: 200 + Set-Cookie (浏览器自动更新 Cookie)

    F->>F: setSession(newAccessToken, user)
```

### 6.5 退出登录：全面撤销

```
┌─ 前端 ────────────────────────────────────┐  ┌─ 后端 ───────────────────────────────────────────┐
│                                            │  │                                                  │
│ 用户点「退出」                                │  │                                                  │
│ authStore.logout()                         │  │                                                  │
│                                            │  │                                                  │
│ POST /api/auth/logout                      │  │  ① 撤销 Refresh Token                             │
│   + Cookie: refresh_token=xxx              │  │     SHA256(xxx) → 查数据库                          │
│   + Authorization: Bearer eyJ...(access)   │  │     → 设置 revokedAt = now                         │
│                                            │  │     → 之后任何带这个 refresh token 的请求都会 401     │
│                                            │  │                                                  │
│                                            │  │  ② Access Token 加入拒绝列表                        │
│                                            │  │     解析 Bearer token → jti                      │
│                                            │  │     → Redis SET auth:access:deny:<jti> = 1        │
│                                            │  │     → TTL = token 剩余有效时间（最多 15 分钟）       │
│                                            │  │     → 即使 token 还没过期，任何请求都会被拦截         │
│                                            │  │                                                  │
│ 收到响应                                     │  │  ③ 清空 Cookie                                   │
│   Set-Cookie: refresh_token=; Max-Age=0    │  │     Set-Cookie: refresh_token=; Max-Age=0         │
│   ↑ 浏览器收到 Max-Age=0 → 立即删除 Cookie   │  │     ↑ 浏览器收到空值 → 删除该 Cookie               │
│                                            │  │                                                  │
│ authStore.clearSession()                   │  │                                                  │
│   accessToken = ''                         │  │                                                  │
│   user = null                              │  │                                                  │
│                                            │  │                                                  │
│ router.push('/login')                      │  │                                                  │
└────────────────────────────────────────────┘  └──────────────────────────────────────────────────┘
```

**退出后三层保护：**

| 攻击者持有的 | 为什么不能用了 |
|-------------|---------------|
| Access Token | jti 在 Redis 拒绝列表中 → JwtAuthenticationFilter 第③步拦截 |
| Refresh Token | session.revokedAt 不为空 → AuthService.refresh() 第②步拒绝 |
| Cookie（等于 refresh token） | 同上 |

---

## 7. Refresh Token Rotation 详解

### 7.1 什么是 Rotation

每次刷新不只是换 access token，连 refresh token 本身也换一个新的，同时撤销旧的。

```
登录 → session-A (family=AAAA, revokedAt=null)

第 1 次刷新：
  session-A → revokedAt=now（撤销）
  创建 session-B (family=AAAA, rotatedFromId=A, revokedAt=null)

第 2 次刷新：
  session-B → revokedAt=now（撤销）
  创建 session-C (family=AAAA, rotatedFromId=B, revokedAt=null)

第 3 次刷新：
  session-C → revokedAt=now（撤销）
  创建 session-D (family=AAAA, rotatedFromId=C, revokedAt=null)
```

### 7.2 为什么需要 Rotation —— 防重放攻击

假设攻击者通过某种方式获取了 refresh token（极端情况，比如用户用了恶意代理，或者 Cookie 意外泄漏）：

**没有 Rotation：**

```
攻击者拿到 refresh token → 随时可以刷新 → 永久拥有用户权限
用户改密码也挽不回——攻击者的 refresh token 还是有效的
```

**有 Rotation：**

```
攻击者拿到 session-B 的 token
用户正常使用 → 触发刷新 → session-B 被撤销
攻击者再用 session-B → 查数据库 → revokedAt 非空 → 401
攻击者失效 ✅
```

这就是为什么每次刷新都要创建一个新的 refresh token，同时撤销旧的。保证「一方的正常使用会自然导致另一方的 token 失效」。

### 7.3 familyId 的审计用途

```
同一 familyId 下：
  session-A (revokedAt=T1)
  session-B (revokedAt=T2)
  session-C (revokedAt=T3, 当前有效)

如果发现 session-A 和 session-B 的 revokedAt 间隔很短（比如 5 秒），
说明可能有两个人同时在使用——一个合法用户，一个攻击者。
这可以触发告警，告知用户「你的账号可能在别处登录」。
```

---

## 8. 安全设计要点

| 措施 | 实现位置 | 防止什么攻击 |
|------|----------|-------------|
| **Access Token 短有效期（15 分钟）** | `JwtService.issue()` | XSS 窃取 token 后攻击窗口极小 |
| **Refresh Token Rotation** | `AuthService.refresh()` | Refresh token 被重放——每次刷新旧 token 立即失效 |
| **Refresh Token 只存哈希** | `RefreshTokenSession.tokenHash` | 数据库泄露无法反推原始 token |
| **HttpOnly Cookie** | `AuthController.refreshCookie()` | XSS 无法通过 `document.cookie` 读 refresh token |
| **Secure Cookie** | `AuthController.refreshCookie()` | 中间人攻击无法窃听 Cookie |
| **SameSite=Lax Cookie** | `AuthController.refreshCookie()` | CSRF——其他站点发起的请求不带 Cookie |
| **Cookie Path=/api/auth** | `AuthController.refreshCookie()` | Cookie 只在认证接口携带，业务接口不暴露 |
| **Access Token 拒绝列表（Redis）** | `TokenDenylistService` | 登出后 access token 立即失效，不用等自然过期 |
| **BCrypt 慢哈希** | `AuthService.register()` / `updatePassword()` | 暴力破解密码成本极高 |
| **登录时序安全（dummy hash）** | `AuthService.login()` | 攻击者无法通过响应时间差判断邮箱是否已注册 |
| **IP 限流** | `AuthController` + `RedisRateLimitService` | 暴力破解/垃圾注册 |
| **邮箱验证码一次性 + 60s 冷却** | `AuthService.sendCode()` | 防止批量发送垃圾邮件 |
| **图形验证码前置** | `CaptchaService` + `CaptchaDialog.vue` | 防止机器人调 send-code 接口 |
| **JWT 密钥最小长度 32 字节** | `JwtService` 构造器 | 防止弱密钥被暴力破解 HMAC 签名 |
| **注销双确认** | 前端 `ProfilePage.vue` | 防止误操作注销 |

---

## 9. 关键代码位置索引

### 9.1 后端

| 功能 | 文件 | 方法/类 | 行数 |
|------|------|---------|------|
| 登录业务 | `auth/AuthService.java` | `login()` | L94-106 |
| 刷新业务 | `auth/AuthService.java` | `refresh()` | L115-141 |
| 登出业务 | `auth/AuthService.java` | `logout()` | L150-163 |
| 注册业务 | `auth/AuthService.java` | `register()` | L73-85 |
| 发送验证码 | `auth/AuthService.java` | `sendCode()` | L223-256 |
| JWT 签发 | `auth/JwtService.java` | `issue()` | L71-85 |
| JWT 解析 | `auth/JwtService.java` | `parse()` | L87-106 |
| 请求过滤器 | `auth/JwtAuthenticationFilter.java` | `doFilterInternal()` → `authenticate()` | L35-75 |
| 拒绝列表写入 | `auth/TokenDenylistService.java` | `denyAccessToken()` | L26-39 |
| 拒绝列表查询 | `auth/TokenDenylistService.java` | `isDenied()` | L44-53 |
| Cookie 解析 | `auth/RefreshTokenCookieResolver.java` | `resolve()` | L23-34 |
| 取当前用户 | `auth/SecurityUtils.java` | `currentUserId()` | L21-27 |
| Cookie 构造 | `auth/AuthController.java` | `refreshCookie()` | L230-238 |
| 登录接口 | `auth/AuthController.java` | `login()` | L130-138 |
| 刷新接口 | `auth/AuthController.java` | `refresh()` | L146-155 |
| 登出接口 | `auth/AuthController.java` | `logout()` | L161-172 |
| Refresh Session 实体 | `auth/RefreshTokenSession.java` | — | — |
| Refresh Session 仓库 | `auth/RefreshTokenSessionRepository.java` | `findByTokenHashAndRevokedAtIsNullAndExpiresAtAfter()` | L18 |
| 邮件发送 | `auth/EmailVerificationCodeSender.java` | `send()` | L27-48 |
| 哈希工具 | `auth/Hashing.java` | `sha256()` | L18-23 |
| 用户身份 | `auth/AuthPrincipal.java` | record(userId, email) | L10 |
| 安全配置 | `config/SecurityConfig.java` | `securityFilterChain()` | L78-99 |

### 9.2 前端

| 功能 | 文件 | 方法 | 说明 |
|------|------|------|------|
| 登录 API | `api/auth.api.ts` | `login()` | POST /auth/login |
| 注册 API | `api/auth.api.ts` | `register()` | POST /auth/register |
| 刷新 API | `api/auth.api.ts` | `refresh()` | POST /auth/refresh（Cookie 自动携带） |
| 登出 API | `api/auth.api.ts` | `logout()` | POST /auth/logout |
| 发送验证码 | `api/auth.api.ts` | `sendCode()` | POST /auth/send-code |
| 图形验证码 | `api/auth.api.ts` | `getCaptcha()` | GET /auth/captcha |
| 查询冷却 | `api/auth.api.ts` | `getSendCodeCooldown()` | GET /auth/send-code-cooldown |
| 认证状态 | `stores/auth.store.ts` | `login()`, `refresh()`, `logout()` | Pinia store |
| Token 存储 | `stores/auth.store.ts` | `setSession()`, `clearSession()` | 内存操作 |
| 刷新去重 | `stores/auth.store.ts` | `_refreshPromise` | 防并发刷新 |
| 请求拦截 | `api/http.ts` | axios request interceptor | 自动加 Bearer |
| 响应拦截 | `api/http.ts` | axios response interceptor | 401 → refresh → retry |
| 路由守卫 | `router/guards.ts` | `beforeEach` | 受保护页面静默恢复 |
| 登录页 | `pages/auth/LoginPage.vue` | `handleLogin()` | 表单 + redirect 跳转 |
| 注册页 | `pages/auth/RegisterPage.vue` | `handleRegister()`, `handleSendCode()` | 完整注册流程 |
| 图形验证码组件 | `components/auth/CaptchaDialog.vue` | `loadCaptcha()`, `handleConfirm()` | 4 位数字 + 刷新 |
| 个人信息页 | `pages/profile/ProfilePage.vue` | `handleSavePassword()`, `handleDeleteAccount()` | 修改密码/注销 |
| 退出按钮 | `layouts/AppLayout.vue` | `handleLogout()` | 顶部退出 |

---

## 附录 A：关键概念速查

| 术语 | 一句话解释 |
|------|-----------|
| **JWT** | 带签名的 JSON，用于 access token。三步：签发→前端带→后端验签。 |
| **jti** | JWT ID，每个 token 的唯一标识。登出时放入 Redis 拒绝列表，即使 token 未过期也立即失效。 |
| **Refresh Token** | 长期凭证，存在数据库中（tokenHash），通过 HttpOnly Cookie 传输。只用来换 access token。 |
| **Refresh Token Rotation** | 每次刷新时同时创建新 refresh token 并撤销旧的。防止泄露的 token 被持续使用。 |
| **familyId** | 标识一次登录会话。同一会话所有 refresh token 共享同一 familyId。用于审计异常轮换。 |
| **rotatedFromId** | 指向被替换的旧 session，形成 token 链。 |
| **BCrypt** | 慢哈希算法，暴力破解密码成本极高。每次密码比对耗时 ~200ms。 |
| **Dummy Hash** | 登录时用户不存在的场合，用固定 BCrypt 哈希「假装」比对，消除时序差异。 |
| **HttpOnly Cookie** | 浏览器 Cookie 的一个属性：设置后 JS 无法通过 `document.cookie` 读取。 |
| **SameSite Cookie** | 控制跨站请求是否携带 Cookie。Lax = 同站导航时携带，跨站 POST 不携带。 |
| **Redis 拒绝列表** | 存储被撤销的 access token jti。过滤器每次请求都会查此列表。 |
| **SecurityContext** | Spring Security 的「当前用户」容器。JwtAuthenticationFilter 解析 token 后把 AuthPrincipal 放进去。 |
| **IP 限流** | 防止攻击者高频调用接口。按 `auth:register:<ip>` 等 Redis key 计数。 |
