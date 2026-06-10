import { http } from './http'
import type {
  CaptchaResponse,
  DeleteAccountResponse,
  LoginRequest,
  LoginResponse,
  RegisterRequest,
  RegisterResponse,
  SendCodeCooldownResponse,
  SendCodeRequest,
  SendCodeResponse,
  UpdateNicknameRequest,
  UpdatePasswordRequest,
  UserDto,
} from '@/types/auth'

/**
 * 注册新用户。
 * 请求体：邮箱、密码、昵称、邮箱验证码（6 位数字）。
 * 成功返回 userId，后续跳转登录页。
 */
export function register(payload: RegisterRequest) {
  return http.post<RegisterResponse, RegisterResponse>('/auth/register', payload)
}

/**
 * 用户登录。
 * 请求体：邮箱 + 密码。
 * 成功返回 access token（短期，存内存）和 user 信息；
 * refresh token 由后端通过 HttpOnly Set-Cookie 写入，前端无法读取。
 */
export function login(payload: LoginRequest) {
  return http.post<LoginResponse, LoginResponse>('/auth/login', payload)
}

/**
 * 静默刷新 access token。
 * 浏览器自动携带 Cookie 中的 refresh token → 后端校验 →
 * 返回新的 access token + 轮换新的 refresh token（Cookie 被更新）。
 * 这是「无感保持登录」的唯一入口，路由守卫和 axios 401 拦截器都会调用。
 */
export function refresh() {
  return http.post<LoginResponse, LoginResponse>('/auth/refresh')
}

/**
 * 退出登录。
 * 后端会撤销当前 refresh token session，并把 access token 的 jti 加入 Redis 拒绝列表。
 * 前端收到后在 finally 里清空内存中的 access token 和 user。
 */
export function logout() {
  return http.post<void, void>('/auth/logout')
}

/**
 * 获取当前登录用户信息。
 * 需要 Bearer access token；用于页面刷新后恢复用户资料展示（昵称、邮箱）。
 */
export function me() {
  return http.get<UserDto, UserDto>('/auth/me')
}

/**
 * 修改当前用户昵称。
 * 需要 Bearer access token；请求体只传新昵称。
 */
export function updateNickname(payload: UpdateNicknameRequest) {
  return http.patch<UserDto, UserDto>('/auth/me/nickname', payload)
}

/**
 * 修改当前用户密码。
 * 请求体：旧密码 + 新密码。
 * 成功后后端撤销所有 refresh token session → Cookie 清空 → 前端跳转登录页。
 */
export function updatePassword(payload: UpdatePasswordRequest) {
  return http.post<void, void>('/auth/me/password', payload)
}

/**
 * 注销当前账号（软删除）。
 * 后端设置 user.status = DISABLED，撤销所有 refresh session。
 * 前端收到成功 → 清空内存 → 跳转登录页。
 */
export function deleteAccount() {
  return http.delete<DeleteAccountResponse, DeleteAccountResponse>('/auth/me')
}

/**
 * 获取图形验证码（4 位数字 PNG，base64 编码）。
 * 返回 captchaToken（后端用于校验）+ imageBase64（前端渲染成图片）。
 * 验证码发送前必须通过图形验证码校验，防止机器人批量调用。
 */
export function getCaptcha() {
  return http.get<CaptchaResponse, CaptchaResponse>('/auth/captcha')
}

/**
 * 发送邮箱验证码。
 * 请求体：邮箱 + captchaToken（图形验证码 token）+ captchaAnswer（用户输入的 4 位数字）。
 * 返回 cooldownSeconds 供前端启动 60 秒倒计时。
 * 前置条件：邮箱未注册 + 图形验证码通过 + 不在 60 秒冷却期内。
 */
export function sendCode(payload: SendCodeRequest) {
  return http.post<SendCodeResponse, SendCodeResponse>('/auth/send-code', payload)
}

/**
 * 查询邮箱验证码发送冷却剩余秒数。
 * 用于页面刷新后恢复倒计时，保证刷新页面后计时不中断。
 * cooldownSeconds = 0 表示冷却已结束，可以重新发送。
 */
export function getSendCodeCooldown(email: string) {
  return http.get<SendCodeCooldownResponse, SendCodeCooldownResponse>('/auth/send-code-cooldown', { params: { email } })
}
