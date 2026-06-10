import type { RouteRecordRaw } from 'vue-router'

import AppLayout from '@/layouts/AppLayout.vue'
import AuthLayout from '@/layouts/AuthLayout.vue'

export const routes: RouteRecordRaw[] = [
  // guestOnly 页面只给未登录用户访问，已登录用户会被路由守卫送回练习页。
  {
    path: '/login',
    component: AuthLayout,
    meta: { guestOnly: true },
    children: [
      {
        path: '',
        name: 'login',
        component: () => import('@/pages/auth/LoginPage.vue'),
      },
    ],
  },
  {
    path: '/register',
    component: AuthLayout,
    meta: { guestOnly: true },
    children: [
      {
        path: '',
        name: 'register',
        component: () => import('@/pages/auth/RegisterPage.vue'),
      },
    ],
  },
  // AppLayout 下是登录后的主业务区：练习、导入 Markdown、管理导入来源。
  {
    path: '/',
    component: AppLayout,
    meta: { requiresAuth: true },
    children: [
      {
        path: '',
        name: 'practice',
        component: () => import('@/pages/practice/PracticePage.vue'),
      },
      {
        path: 'upload',
        name: 'upload',
        component: () => import('@/pages/upload/UploadPage.vue'),
      },
      {
        path: 'documents',
        name: 'documents',
        component: () => import('@/pages/documents/DocumentsPage.vue'),
      },
      {
        path: 'profile',
        name: 'profile',
        component: () => import('@/pages/profile/ProfilePage.vue'),
      },
    ],
  },
  {
    path: '/:pathMatch(.*)*',
    redirect: '/',
  },
]
