# 前端新增页面 — 后端接口需求文档

> 版本: 2026-06-07  
> 状态: 前端已完成，等待后端实现  
> 约定: 所有接口统一使用 `ApiResult<T>` 包裹响应体 (`{ code: 0, message: "ok", data: T, traceId: "uuid" }`)  
> 认证: 除 `/auth/register`、`/auth/login`、`/auth/refresh`、`/auth/send-code` 外，均需 Bearer Token

---

## 1. 邮箱验证码 — `POST /auth/send-code`

注册时需要邮箱验证码。前端已实现倒计时交互（60 秒），预留调用占位。

### Request

```http
POST /api/auth/send-code
Content-Type: application/json

{
  "email": "user@example.com"
}
```

### Response (成功)

```json
{
  "code": 0,
  "message": "ok",
  "data": null,
  "traceId": "..."
}
```

### Response (失败)

```json
{
  "code": 40901,
  "message": "该邮箱已注册",
  "data": null,
  "traceId": "..."
}
```

```json
{
  "code": 42901,
  "message": "发送过于频繁，请 60 秒后再试",
  "data": null,
  "traceId": "..."
}
```

### 实现建议

- 验证码 6 位数字，有效期 10 分钟
- Redis Key: `email_code:{email}`，TTL 600s
- 60 秒内同邮箱不可重复发送
- 注册时校验验证码，通过后删除 Redis Key

---

## 2. 注册接口变更 — `POST /auth/register`

原有注册接口需要增加 `code` 字段。

### Request

```http
POST /api/auth/register
Content-Type: application/json

{
  "email": "user@example.com",
  "password": "p@ssw0rd123",
  "nickname": "张三",
  "code": "123456"          // 新增：邮箱验证码
}
```

### Response (不变)

```json
{
  "code": 0,
  "message": "ok",
  "data": { "userId": "uuid" },
  "traceId": "..."
}
```

### Response (验证码错误)

```json
{
  "code": 40102,
  "message": "验证码错误或已过期",
  "data": null,
  "traceId": "..."
}
```

---

## 3. 修改昵称 — `PATCH /auth/me/nickname`

### Request

```http
PATCH /api/auth/me/nickname
Authorization: Bearer <access_token>
Content-Type: application/json

{
  "nickname": "新昵称"
}
```

### Response

```json
{
  "code": 0,
  "message": "ok",
  "data": {
    "id": "uuid",
    "email": "user@example.com",
    "nickname": "新昵称"
  },
  "traceId": "..."
}
```

### 错误码

| code | message |
|------|---------|
| 40001 | 昵称不符合要求（长度 1-80） |
| 40100 | 未登录 |

---

## 4. 修改密码 — `POST /auth/me/password`

### Request

```http
POST /api/auth/me/password
Authorization: Bearer <access_token>
Content-Type: application/json

{
  "oldPassword": "current_password",
  "newPassword": "new_password_123"
}
```

### Response (成功)

```json
{
  "code": 0,
  "message": "密码已修改，请重新登录",
  "data": null,
  "traceId": "..."
}
```

### 错误码

| code | message |
|------|---------|
| 40101 | 当前密码错误 |
| 40001 | 新密码不符合要求（长度 8-80） |
| 40901 | 新密码与旧密码相同 |

### 实现建议

- 修改成功后，后端应撤销当前用户的 refresh token，强制重新登录
- 前端收到成功后会自动跳转登录页

---

## 5. 注销账号 — `DELETE /auth/me`

### Request

```http
DELETE /api/auth/me
Authorization: Bearer <access_token>
```

### Response

```json
{
  "code": 0,
  "message": "账号已注销",
  "data": {
    "deletedAt": "2026-06-07T12:00:00Z"
  },
  "traceId": "..."
}
```

### 错误码

| code | message |
|------|---------|
| 40100 | 未登录 |
| 40301 | 账号状态异常 |

### 实现建议

- 前端做了二次确认（alert + 输入 DELETE），后端不需要额外确认
- 建议实现为软删除（`user.status = DELETED`），保留 30 天后物理删除
- 关联数据（题目、卡片、导入记录）一并软删除或标记为孤立数据
- 注销后撤销 refresh token

---

## 6. 接口汇总表

| # | Method | Path | 认证 | 新增/修改 | 优先级 |
|---|--------|------|------|-----------|--------|
| 1 | POST | `/api/auth/send-code` | 否 | 新增 | P0（注册前置） |
| 2 | POST | `/api/auth/register` | 否 | 修改（+code） | P0（注册前置） |
| 3 | PATCH | `/api/auth/me/nickname` | 是 | 新增 | P1 |
| 4 | POST | `/api/auth/me/password` | 是 | 新增 | P1 |
| 5 | DELETE | `/api/auth/me` | 是 | 新增 | P2 |

---

## 7. 错误码汇总

| code | 命名建议 | 说明 |
|------|----------|------|
| 0 | SUCCESS | 成功 |
| 40001 | BAD_REQUEST | 请求参数校验失败 |
| 40100 | UNAUTHORIZED | 未登录 |
| 40101 | WRONG_PASSWORD | 当前密码错误 |
| 40102 | INVALID_CODE | 验证码错误或已过期 |
| 40301 | ACCOUNT_ABNORMAL | 账号状态异常（已被注销等） |
| 40901 | CONFLICT | 资源冲突（邮箱已注册、新旧密码相同等） |
| 42901 | RATE_LIMITED | 请求过于频繁 |

---

## 8. 前端调用位置

| 接口 | 调用文件 | 状态 |
|------|----------|------|
| sendCode | `RegisterPage.vue` → `authApi.sendCode()` | 占位（setTimeout mock） |
| register (+code) | `RegisterPage.vue` → `authStore.register()` | code 字段预留，待后端接收 |
| updateNickname | `ProfilePage.vue` → `authApi.updateNickname()` | 占位 |
| updatePassword | `ProfilePage.vue` → `authApi.updatePassword()` | 占位 |
| deleteAccount | `ProfilePage.vue` → `authApi.deleteAccount()` | 占位 |

所有占位函数已在 `api/auth.api.ts` 和 `types/auth.ts` 中定义完毕，后端实现后去掉 `setTimeout` mock 即可。
