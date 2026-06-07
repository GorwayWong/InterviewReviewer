import { defineStore } from 'pinia'

import * as authApi from '@/api/auth.api'
import type { LoginResponse, RegisterRequest, UserDto } from '@/types/auth'

interface AuthState {
  user: UserDto | null
  accessToken: string
  expiresAt: number | null
  refreshing: boolean
}

export const useAuthStore = defineStore('auth', {
  state: (): AuthState => ({
    user: null,
    accessToken: '',
    expiresAt: null,
    refreshing: false,
  }),
  getters: {
    isAuthenticated: (state) => Boolean(state.accessToken && state.user),
    tokenExpiresSoon: (state) => Boolean(state.expiresAt && state.expiresAt - Date.now() < 30_000),
  },
  actions: {
    async login(email: string, password: string) {
      const response = await authApi.login({ email, password })
      this.setSession(response)
      return response
    },
    async register(payload: RegisterRequest) {
      return authApi.register(payload)
    },
    async refresh() {
      if (this.refreshing) return
      this.refreshing = true
      try {
        const response = await authApi.refresh()
        this.setSession(response)
      } finally {
        this.refreshing = false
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
      this.refreshing = false
    },
  },
})
