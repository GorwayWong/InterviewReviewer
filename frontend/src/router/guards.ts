import type { Router } from 'vue-router'

import { useAuthStore } from '@/stores/auth.store'

export function installRouterGuards(router: Router) {
  router.beforeEach(async (to) => {
    const authStore = useAuthStore()

    if (to.meta.requiresAuth && !authStore.isAuthenticated) {
      try {
        await authStore.refresh()
      } catch {
        authStore.clearSession()
        return { path: '/login', query: { redirect: to.fullPath } }
      }
    }

    if (to.meta.guestOnly && authStore.isAuthenticated) {
      return { path: '/' }
    }

    return true
  })
}
