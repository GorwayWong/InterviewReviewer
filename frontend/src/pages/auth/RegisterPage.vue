<template>
  <!--
    注册表单，流程：
    1. 输入邮箱 → 点击「发送验证码」→ 弹出图形验证码对话框
    2. 输入图形验证码 → 后端发邮件（6 位数字到邮箱）
    3. 输入邮件中的验证码 + 昵称 + 密码 + 确认密码
    4. 点击「注册」→ authStore.register() → 成功跳转 /login
  -->
  <el-form
    ref="formRef"
    :model="form"
    :rules="rules"
    label-position="top"
    class="auth-form"
    @submit.prevent="handleRegister"
  >
    <h2>注册</h2>

    <el-alert v-if="error" :title="error" type="error" show-icon :closable="false" style="margin-bottom: 16px" />

    <el-form-item label="邮箱" prop="email">
      <el-input v-model="form.email" type="email" placeholder="请输入邮箱" />
    </el-form-item>

    <!-- 邮箱验证码 -->
    <el-form-item label="邮箱验证码" prop="code">
      <div style="display: flex; gap: 10px">
        <el-input v-model="form.code" placeholder="6 位验证码" maxlength="6" style="flex: 1" />
        <el-button
          :type="countdown > 0 ? 'default' : 'primary'"
          :disabled="countdown > 0 || !isEmailValid"
          @click="handleSendCode"
        >
          {{ countdown > 0 ? `${countdown}s 后重发` : '发送验证码' }}
        </el-button>
      </div>
    </el-form-item>

    <el-form-item label="昵称" prop="nickname">
      <el-input v-model="form.nickname" placeholder="请输入昵称" maxlength="80" />
    </el-form-item>

    <el-form-item label="密码" prop="password">
      <el-input v-model="form.password" type="password" placeholder="至少 8 位" show-password />
    </el-form-item>

    <el-form-item label="确认密码" prop="passwordConfirm">
      <el-input v-model="form.passwordConfirm" type="password" placeholder="再次输入密码" show-password />
    </el-form-item>

    <el-form-item>
      <el-button type="primary" native-type="submit" :loading="loading" style="width: 100%">
        注册
      </el-button>
    </el-form-item>

    <p class="auth-form__footer">
      已有账号？
      <router-link to="/login">登录</router-link>
    </p>
  </el-form>

  <!-- 图形验证码对话框 -->
  <CaptchaDialog
    v-model="showCaptcha"
    :email="form.email"
    @sent="onCaptchaSent($event)"
    @cancel="onCaptchaCancel"
  />
</template>

<script setup lang="ts">
import { computed, onMounted, onUnmounted, reactive, ref, watch } from 'vue'
import { useRouter } from 'vue-router'
import { ElMessage, type FormInstance, type FormRules } from 'element-plus'

import { showApiError } from '@/api/http'
import * as authApi from '@/api/auth.api'
import { useAuthStore } from '@/stores/auth.store'
import CaptchaDialog from '@/components/auth/CaptchaDialog.vue'

// ── 注册页 ──
// 完整流程：填邮箱 → 图形验证码 → 邮箱验证码 → 填昵称/密码 → 注册。
// 邮箱验证码有 60 秒冷却，冷却倒计时在页面刷新后也会恢复（通过 getSendCodeCooldown）。

const router = useRouter()
const authStore = useAuthStore()
const formRef = ref<FormInstance>()  // 注册表单引用
const loading = ref(false)            // 注册按钮 loading
const error = ref('')                 // 表单级错误提示
const countdown = ref(0)             // 发送验证码冷却倒计时秒数
let countdownTimer: ReturnType<typeof setInterval> | null = null
let restoreCooldownTimer: ReturnType<typeof setTimeout> | null = null  // 邮箱变更后的防抖定时器

// ── 图形验证码 ──
const showCaptcha = ref(false)  // 控制 CaptchaDialog 可见性

const form = reactive({
  email: '',
  code: '',              // 邮箱验证码（6 位数字）
  nickname: '',
  password: '',
  passwordConfirm: '',
})

/** 邮箱格式是否有效，用于控制「发送验证码」按钮的 disabled 状态 */
const isEmailValid = computed(() => {
  const email = form.email.trim()
  return email.length > 0 && /^[^\s@]+@[^\s@]+\.[^\s@]+$/.test(email)
})

/** 自定义密码确认校验器：必须与密码字段一致 */
const validatePasswordConfirm = (_rule: unknown, value: string, callback: (err?: Error) => void) => {
  if (value !== form.password) {
    callback(new Error('两次输入的密码不一致'))
  } else {
    callback()
  }
}

const rules: FormRules = {
  email: [
    { required: true, message: '请输入邮箱', trigger: 'blur' },
    { type: 'email', message: '请输入有效邮箱', trigger: 'blur' },
  ],
  code: [
    { required: true, message: '请输入验证码', trigger: 'blur' },
    { len: 6, message: '验证码为 6 位', trigger: 'blur' },
  ],
  nickname: [
    { required: true, message: '请输入昵称', trigger: 'blur' },
  ],
  password: [
    { required: true, message: '请输入密码', trigger: 'blur' },
    { min: 8, max: 80, message: '密码需要 8-80 个字符', trigger: 'blur' },
  ],
  passwordConfirm: [
    { required: true, message: '请确认密码', trigger: 'blur' },
    { validator: validatePasswordConfirm, trigger: 'blur' },
  ],
}

/**
 * 图形验证码对话框确认后回调。
 * 后端已发送邮件 → 前端启动 60 秒冷却倒计时，期间「发送验证码」按钮不可点击。
 */
function onCaptchaSent(cooldownSeconds: number) {
  ElMessage.success('验证码已发送，请查收邮箱')
  startCountdown(cooldownSeconds)
}

/** 用户取消图形验证码对话框 */
function onCaptchaCancel() {
  showCaptcha.value = false
}

/**
 * 点击「发送验证码」按钮。
 * 先检查邮箱格式 → 弹出 CaptchaDialog → 后续流程由对话框内部处理。
 */
function handleSendCode() {
  if (!isEmailValid.value) {
    ElMessage.warning('请先输入有效的邮箱地址')
    return
  }
  showCaptcha.value = true
}

/**
 * 启动冷却倒计时。
 * 每秒 decrement 直到 0，倒计时期间发送按钮 disabled。
 */
function startCountdown(seconds: number) {
  if (seconds <= 0) return
  stopCountdown()
  countdown.value = seconds
  countdownTimer = setInterval(() => {
    countdown.value--
    if (countdown.value <= 0) {
      stopCountdown()
    }
  }, 1000)
}

/** 清除倒计时定时器 + 归零 */
function stopCountdown() {
  if (countdownTimer !== null) {
    clearInterval(countdownTimer)
    countdownTimer = null
  }
  countdown.value = 0
}

/** 清除防抖定时器 */
function stopRestoreCooldownTimer() {
  if (restoreCooldownTimer !== null) {
    clearTimeout(restoreCooldownTimer)
    restoreCooldownTimer = null
  }
}

/**
 * 页面挂载和邮箱变更时查询后端冷却状态。
 * 这样即使刷新页面，倒计时也会从正确的剩余秒数继续。
 */
async function restoreCooldown() {
  if (!isEmailValid.value) return
  try {
    const data = await authApi.getSendCodeCooldown(form.email.trim())
    if (data.cooldownSeconds > 0) {
      startCountdown(data.cooldownSeconds)
    }
  } catch {
    // 冷却查询失败不阻塞页面，用户仍然可以手动点发送
  }
}

/** 页面挂载时查询当前邮箱的冷却状态 */
onMounted(() => {
  restoreCooldown()
})

/**
 * 监听邮箱输入变化。
 * 邮箱变更时重置倒计时，并在用户停止输入 400ms 后查询新邮箱的冷却状态。
 * 不立即查询是为了避免每次按键都发 HTTP 请求。
 */
watch(() => form.email, () => {
  stopCountdown()
  stopRestoreCooldownTimer()
  restoreCooldownTimer = setTimeout(() => {
    restoreCooldown()
  }, 400)
})

/** 组件卸载时清理所有定时器 */
onUnmounted(() => {
  stopCountdown()
  stopRestoreCooldownTimer()
})

/**
 * 处理注册表单提交。
 * 校验 → authStore.register() → 成功提示 → 跳转登录页。
 * register 只调 API 不自动登录——用户必须手动登录。
 */
async function handleRegister() {
  const valid = await formRef.value?.validate().catch(() => false)
  if (!valid) return

  loading.value = true
  error.value = ''
  try {
    await authStore.register({
      email: form.email,
      password: form.password,
      nickname: form.nickname,
      code: form.code,
    })
    ElMessage.success('注册成功，请登录')
    await router.push('/login')
  } catch (err) {
    error.value = err instanceof Error ? err.message : '注册失败'
    showApiError(err, '注册失败')
  } finally {
    loading.value = false
  }
}
</script>
