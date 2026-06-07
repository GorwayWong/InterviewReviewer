import axios, { AxiosError, type AxiosRequestConfig } from 'axios'
import { ElMessage } from 'element-plus'

import router from '@/router'
import { useAuthStore } from '@/stores/auth.store'
import { ApiError, type ApiResult } from '@/types/api'

interface RetriableAxiosRequestConfig extends AxiosRequestConfig {
  _retry?: boolean
}

let refreshPromise: Promise<void> | null = null

export const http = axios.create({
  baseURL: import.meta.env.VITE_API_BASE || '/api',
  withCredentials: true,
  timeout: 60_000,
})

http.interceptors.request.use((config) => {
  const authStore = useAuthStore()
  if (authStore.accessToken) {
    config.headers = config.headers ?? {}
    config.headers.Authorization = `Bearer ${authStore.accessToken}`
  }
  return config
})

http.interceptors.response.use(
  (response) => unwrapResult(response.data, response.status),
  async (error: AxiosError<ApiResult<unknown>>) => {
    const originalRequest = error.config as RetriableAxiosRequestConfig | undefined
    const status = error.response?.status
    const isRefreshRequest = originalRequest?.url?.includes('/auth/refresh')

    if (status === 401 && originalRequest && !originalRequest._retry && !isRefreshRequest) {
      originalRequest._retry = true
      try {
        if (!refreshPromise) {
          const authStore = useAuthStore()
          refreshPromise = authStore.refresh().finally(() => {
            refreshPromise = null
          })
        }
        await refreshPromise
        return http(originalRequest)
      } catch {
        const authStore = useAuthStore()
        authStore.clearSession()
        if (router.currentRoute.value.path !== '/login') {
          await router.push({ path: '/login', query: { redirect: router.currentRoute.value.fullPath } })
        }
      }
    }

    throw normalizeAxiosError(error)
  },
)

export function unwrapResult<T>(payload: ApiResult<T>, status?: number): T {
  if (!payload || typeof payload.code !== 'number') {
    throw new ApiError('后端响应格式异常', undefined, undefined, status)
  }
  if (payload.code !== 0) {
    throw new ApiError(payload.message || '请求失败', payload.code, payload.traceId, status)
  }
  return payload.data
}

export function normalizeAxiosError(error: AxiosError<ApiResult<unknown>>): ApiError {
  const status = error.response?.status
  const payload = error.response?.data
  if (payload && typeof payload.code === 'number') {
    return new ApiError(payload.message || '请求失败', payload.code, payload.traceId, status)
  }
  if (error.code === 'ECONNABORTED') {
    return new ApiError('请求超时，请稍后重试', undefined, undefined, status)
  }
  return new ApiError(error.message || '网络请求失败', undefined, undefined, status)
}

export function showApiError(error: unknown, fallback = '操作失败') {
  if (error instanceof ApiError) {
    const suffix = error.traceId ? `（TraceId: ${error.traceId}）` : ''
    ElMessage.error(`${error.message || fallback}${suffix}`)
    return
  }
  ElMessage.error(fallback)
}
