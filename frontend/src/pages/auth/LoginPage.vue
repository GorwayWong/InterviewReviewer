<template>
  <!--
    登录表单：邮箱 + 密码。
    提交时调 authStore.login() → 后端返回 access token + user，
    refresh token 由后端写入 HttpOnly Cookie。
    登录成功后跳转到 route.query.redirect 或首页 /。
  -->
  <el-form
    ref="formRef"
    :model="form"
    :rules="rules"
    label-position="top"
    class="auth-form"
    @submit.prevent="handleLogin"
  >
    <h2>登录</h2>

    <el-alert v-if="error" :title="error" type="error" show-icon :closable="false" style="margin-bottom: 16px" />

    <el-form-item label="邮箱" prop="email">
      <el-input v-model="form.email" type="email" placeholder="请输入邮箱" />
    </el-form-item>

    <el-form-item label="密码" prop="password">
      <el-input v-model="form.password" type="password" placeholder="请输入密码" show-password />
    </el-form-item>

    <el-form-item>
      <el-button type="primary" native-type="submit" :loading="loading" style="width: 100%">
        登录
      </el-button>
    </el-form-item>

    <p class="auth-form__footer">
      还没有账号？
      <router-link to="/register">注册</router-link>
    </p>
  </el-form>
</template>

<script setup lang="ts">
import { reactive, ref } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import type { FormInstance, FormRules } from 'element-plus'

import { showApiError } from '@/api/http'
import { useAuthStore } from '@/stores/auth.store'

// ── 登录页 ──
// 表单：邮箱 + 密码 → authStore.login() → 成功跳转
// 跳转目标：如果是从受保护页面被踢过来的（路由守卫带了 redirect），
// 登录后回到原页面；否则去练习页 /。

const router = useRouter()
const route = useRoute()
const authStore = useAuthStore()
const formRef = ref<FormInstance>()  // Element Plus 表单引用，用于触发表单校验
const loading = ref(false)            // 登录按钮 loading 状态
const error = ref('')                 // 表单级错误提示（如「密码错误」）

const form = reactive({
  email: '',
  password: '',
})

/** 表单校验规则 */
const rules: FormRules = {
  email: [
    { required: true, message: '请输入邮箱', trigger: 'blur' },
    { type: 'email', message: '请输入有效邮箱', trigger: 'blur' },
  ],
  password: [
    { required: true, message: '请输入密码', trigger: 'blur' },
  ],
}

/**
 * 处理登录表单提交。
 * 1. 先触发表单校验，不通过则中止
 * 2. 调用 authStore.login()，由 store 内部管理 token 和 user 状态
 * 3. 成功后读取 route.query.redirect（路由守卫写入的原目标路径），跳转
 */
async function handleLogin() {
  const valid = await formRef.value?.validate().catch(() => false)
  if (!valid) return

  loading.value = true
  error.value = ''
  try {
    await authStore.login(form.email, form.password)
    // 未登录访问受保护页面时，路由守卫会把原目标放进 redirect；登录成功后回到用户原本想去的页面。
    const redirect = (route.query.redirect as string) || '/'
    await router.push(redirect)
  } catch (err) {
    error.value = err instanceof Error ? err.message : '登录失败'
    showApiError(err, '登录失败')
  } finally {
    loading.value = false
  }
}
</script>
