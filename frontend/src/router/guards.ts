import type { Router } from 'vue-router'

import { useAuthStore } from '@/stores/auth.store'

//
// ── 路由守卫：Silent Authentication ──
//
// 受保护页面（meta.requiresAuth）在访问时执行静默认证：
// 1. 检查内存中是否有 access token
// 2. 如果没有 → 调用 authStore.refresh() 尝试用 Cookie 恢复会话
// 3. 恢复成功 → 正常进入页面
// 4. 恢复失败 → 跳转登录页，携带 redirect 参数供登录后跳回
//
// Guest 页面（meta.guestOnly，如登录/注册）：
// 已登录用户访问时直接跳转首页，避免重复登录。
//
// 与 axios 拦截器的协作：
// 如果路由守卫刷新成功但 access token 后续请求仍然 401（token 刚好过期），
// axios 响应拦截器会再次尝试刷新。两者共享 authStore 的 _refreshPromise 去重锁，
// 不会冲突。
export function installRouterGuards(router: Router) {
  router.beforeEach(async (to) => {
    const authStore = useAuthStore()

    // 受保护页面不能只看内存中的登录态：刷新浏览器后 access token 会丢失，
    // 所以先尝试用后端 Cookie 里的 refresh token 静默恢复会话。恢复失败才跳登录页。
    if (to.meta.requiresAuth && !authStore.isAuthenticated) {
      try {
        await authStore.refresh()
      } catch {
        authStore.clearSession()
        return { path: '/login', query: { redirect: to.fullPath } } // redirect=原本想去的页面
      }
    }

    // 已登录用户访问登录/注册页时，直接回到首页，避免重复登录或注册。
    if (to.meta.guestOnly && authStore.isAuthenticated) {
      return { path: '/' }
    }
    // 放行
    return true
  })
}
