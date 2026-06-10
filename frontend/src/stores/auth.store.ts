import { defineStore } from 'pinia'

import * as authApi from '@/api/auth.api'
import type { LoginResponse, RegisterRequest, UserDto } from '@/types/auth'

interface AuthState {
  user: UserDto | null
  accessToken: string
  expiresAt: number | null
}

// 认证状态的业务边界：
// - Access Token：短期凭证（默认 15 分钟），只放在 Pinia 内存中，绝不写入 localStorage
// - Refresh Token：长期凭证（默认 7 天），由后端通过 HttpOnly Secure Cookie 管理，前端无法读取
// 
// 页面刷新后内存清空 → 路由守卫调用 refresh() → 用 Cookie 中的 refresh token 换新的 access token
// 这样即使 XSS 攻击者拿到 access token，也只能在短时间内使用
export const useAuthStore = defineStore('auth', {
  state: (): AuthState => ({
    user: null,
    accessToken: '',
    expiresAt: null,
  }),
  getters: {
    isAuthenticated: (state) => Boolean(state.accessToken && state.user),
    tokenExpiresSoon: (state) => Boolean(state.expiresAt && state.expiresAt - Date.now() < 30_000),
  },
  actions: {
    // 全局只有这一个 refresh 入口：路由守卫、axios 401 拦截器等所有调用方共享同一个 Promise，
    // 避免并发刷新导致 refresh token 轮换冲突。
    _refreshPromise: null as Promise<void> | null,

    async login(email: string, password: string) {
      const response = await authApi.login({ email, password })
      this.setSession(response)
      return response
    },
    async register(payload: RegisterRequest) {
      return authApi.register(payload)
    },
    async updateNickname(nickname: string) {
      const user = await authApi.updateNickname({ nickname })
      this.user = user
      return user
    },
    async updatePassword(oldPassword: string, newPassword: string) {
      await authApi.updatePassword({ oldPassword, newPassword })
      this.clearSession()
    },
    async deleteAccount() {
      const response = await authApi.deleteAccount()
      this.clearSession()
      return response
    },
    async refresh() {
      // 如果已有 refresh 在进行中，返回同一个 Promise 让调用方等待结果。
      // 这样路由守卫和 axios 拦截器同时触发 refresh 时不会各自发起请求。
      if (this._refreshPromise) return this._refreshPromise
      this._refreshPromise = (async () => {
        const response = await authApi.refresh()
        this.setSession(response)
      })()
      try {
        return await this._refreshPromise
      } finally {
        this._refreshPromise = null
      }
    },
    async loadMe() {
      this.user = await authApi.me()
      return this.user
    },
    async logout() {
      try {
        await authApi.logout()
      } finally {
        this.clearSession()
      }
    },
    setSession(response: LoginResponse) {
      this.accessToken = response.accessToken
      this.user = response.user
      this.expiresAt = Date.now() + response.expiresIn * 1000
    },
    clearSession() {
      this.user = null
      this.accessToken = ''
      this.expiresAt = null
      this._refreshPromise = null
    },
  },
})
