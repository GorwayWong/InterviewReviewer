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
      </el-menu>
      <div class="app-user">
        <span v-if="authStore.user">{{ authStore.user.nickname }}</span>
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

const route = useRoute()
const router = useRouter()
const authStore = useAuthStore()

const activePath = computed(() => route.path)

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
