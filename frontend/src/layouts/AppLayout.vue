<template>
  <el-container class="app-layout">
    <el-header class="app-header">
      <router-link class="app-brand" to="/">
        <span class="app-brand-mark">IR</span>
        <span>InterReview</span>
      </router-link>
      <el-menu :default-active="activePath" mode="horizontal" router class="app-menu">
        <el-menu-item index="/">练习</el-menu-item>
        <el-menu-item index="/upload">导入</el-menu-item>
        <el-menu-item index="/documents">Markdown 管理</el-menu-item>
        <el-menu-item index="/profile">个人信息</el-menu-item>
      </el-menu>
      <div class="app-user">
        <!-- Theme toggle -->
        <button
          class="theme-toggle"
          :title="isDark() ? '切换亮色模式' : '切换暗色模式'"
          @click="toggleTheme"
        >
          {{ isDark() ? '🌞' : '🌛' }}
        </button>
        <router-link v-if="authStore.user" to="/profile" class="app-user-link">{{ authStore.user.nickname }}</router-link>
        <el-button text @click="handleLogout">退出</el-button>
      </div>
    </el-header>
    <el-main class="app-main">
      <router-view />
    </el-main>
  </el-container>
</template>

<script setup lang="ts">
import { computed } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { ElMessage } from 'element-plus'

import { showApiError } from '@/api/http'
import { useAuthStore } from '@/stores/auth.store'
import { useTheme } from '@/composables/useTheme'

// ── 主布局（登录后所有页面共用）──
// 顶部：品牌 + 导航菜单（练习/导入/Markdown管理/个人信息）+ 主题切换 + 退出按钮
// 主体：<router-view> 渲染当前路由页面

const route = useRoute()
const router = useRouter()
const authStore = useAuthStore()
const { isDark, toggle: toggleTheme } = useTheme()

/** 当前激活的导航菜单项 */
const activePath = computed(() => route.path)

/**
 * 退出登录。
 * authStore.logout() 调后端 /auth/logout 撤销 refresh token，
 * 并在 finally 中清空内存中的 access token 和 user。
 * 成功后跳转到登录页。
 */
async function handleLogout() {
  try {
    await authStore.logout()
    ElMessage.success('已退出登录')
    await router.push('/login')
  } catch (error) {
    showApiError(error, '退出失败')
  }
}
</script>
