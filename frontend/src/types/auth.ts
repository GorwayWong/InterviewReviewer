import type { UUID } from './api'

// ── 认证相关的请求/响应类型 ──
// 登录流程：register → login → 拿到 accessToken+refresh Cookie → 后续请求带 Bearer
// 登录态维护：401 → refresh（用 Cookie）→ 换新 token → 重放请求
// 登出：logout → 后端撤销 token → 前端清空内存

/** POST /auth/register 请求体 */
export interface RegisterRequest {
  email: string
  password: string
  nickname: string
  code: string          // 6 位邮箱验证码
}

/** POST /auth/login 请求体 */
export interface LoginRequest {
  email: string
  password: string
}

/** 当前用户的公开信息（后端返回时不带密码 hash 和 status） */
export interface UserDto {
  id: UUID
  email: string
  nickname: string
}

/** POST /auth/register 成功响应 */
export interface RegisterResponse {
  userId: UUID
}

/**
 * POST /auth/login 和 POST /auth/refresh 的通用响应。
 * accessToken：短期（默认 15 分钟），前端存 Pinia 内存，每次请求带上。
 * expiresIn：剩余有效秒数，用于判断是否快过期。
 * user：当前用户资料。
 * refresh token 不在此响应体中——它在 Set-Cookie 头里（HttpOnly，JS 不可读）。
 */
export interface LoginResponse {
  accessToken: string
  expiresIn: number
  user: UserDto
}

/** PATCH /auth/me/nickname 请求体 */
export interface UpdateNicknameRequest {
  nickname: string
}

/** POST /auth/me/password 请求体 */
export interface UpdatePasswordRequest {
  oldPassword: string
  newPassword: string
}

/** DELETE /auth/me 成功响应 */
export interface DeleteAccountResponse {
  deletedAt: string
}

/** GET /auth/captcha 响应 */
export interface CaptchaResponse {
  captchaToken: string     // 后端生成的验证码 token，sendCode 时需要回传
  imageBase64: string      // 4 位数字的 PNG 图片 base64
}

/** POST /auth/send-code 请求体 */
export interface SendCodeRequest {
  email: string
  captchaToken: string     // 图形验证码 token
  captchaAnswer: string    // 用户输入的图形验证码
}

/** POST /send-code 成功响应 */
export interface SendCodeResponse {
  cooldownSeconds: number  // 固定 60，前端据此启动倒计时
}

/** GET /send-code-cooldown 响应 */
export interface SendCodeCooldownResponse {
  cooldownSeconds: number  // 当前剩余冷却秒数，0 表示可重新发送
}
