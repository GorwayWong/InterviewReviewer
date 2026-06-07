import { createRouter, createWebHistory } from 'vue-router'

import { installRouterGuards } from './guards'
import { routes } from './routes'

const router = createRouter({
  history: createWebHistory(),
  routes,
  scrollBehavior: () => ({ top: 0 }),
})

installRouterGuards(router)

export default router
