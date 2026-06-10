import axios, { AxiosError, type AxiosRequestConfig } from 'axios'
import { ElMessage } from 'element-plus'

import router from '@/router'
import { useAuthStore } from '@/stores/auth.store'
import { ApiError, type ApiResult } from '@/types/api'

interface RetriableAxiosRequestConfig extends AxiosRequestConfig {
  _retry?: boolean
}

// ── 前端 API 通信层 ──
//
// 架构决策：前端统一通过 /api 前缀访问后端。
// - 开发环境：Vite proxy 将 /api 转发到 localhost:8080
// - Docker/生产环境：nginx 将 /api 反向代理到 backend 容器
//
// ── Token 刷新机制 ──
// 1. 请求拦截器：自动附加 Bearer access token
// 2. 响应拦截器：检测 401 → 调用 authStore.refresh() → 重放原请求
//    - refresh 接口自身失败不重试（避免死循环）
//    - refresh 去重由 authStore 的 _refreshPromise 保证（多个并发 401 只发一次刷新请求）
//    - 刷新失败 → 清空 session → 跳转登录页
// 3. 响应解包：后端统一返回 ApiResult<T>，拦截器自动取 data 字段，code≠0 时抛 ApiError
//
// ── 错误处理 ──
// 所有 API 错误都会被标准化为 ApiError 类型，
// 业务代码通过 showApiError() 展示给用户，traceId 附在错误消息中方便排查。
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

      // access token 过期时，先刷新令牌再重放原请求；刷新接口自身失败不能递归重试。
      // refresh 去重由 authStore.refresh() 内部保证，这里直接调用即可。
      if (status === 401 && originalRequest && !originalRequest._retry && !isRefreshRequest) {
      originalRequest._retry = true
      try {
        await useAuthStore().refresh()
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
    const suffix = error.traceId ? `(TraceId: ${error.traceId})` : ''
    ElMessage.error(`${error.message || fallback}${suffix}`)
    return
  }
  ElMessage.error(fallback)
}
