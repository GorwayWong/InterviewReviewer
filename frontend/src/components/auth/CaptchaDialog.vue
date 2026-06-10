<template>
  <el-dialog
    v-model="visible"
    title="图形验证码"
    width="360px"
    align-center
    :close-on-click-modal="false"
    :close-on-press-escape="false"
    @open="loadCaptcha"
    @close="handleCancel"
    class="captcha-dialog"
    destroy-on-close
  >
    <div class="captcha-body">
      <p class="captcha-hint">请输入图片中的 4 位数字</p>

      <!-- 验证码图片区域 -->
      <div class="captcha-image-box">
        <img
          v-if="imageBase64"
          :src="'data:image/png;base64,' + imageBase64"
          alt="验证码"
          class="captcha-image"
        />
        <div v-else class="captcha-image captcha-image--loading">
          <span>加载中...</span>
        </div>
        <button class="captcha-refresh-btn" @click="loadCaptcha" :disabled="loadingCaptcha || submitting" title="换一张">
          <svg viewBox="0 0 24 24" width="16" height="16" fill="none" stroke="currentColor" stroke-width="2"
               stroke-linecap="round" stroke-linejoin="round"
               :class="{ 'captcha-refresh-btn--spinning': loadingCaptcha }">
            <polyline points="23 4 23 10 17 10" />
            <polyline points="1 20 1 14 7 14" />
            <path d="M3.51 9a9 9 0 0 1 14.85-3.36L23 10M1 14l4.64 4.36A9 9 0 0 0 20.49 15" />
          </svg>
        </button>
      </div>

      <!-- 输入区域 -->
      <el-input
        ref="inputRef"
        v-model="answer"
        placeholder="请输入 4 位数字"
        maxlength="4"
        class="captcha-input"
        :class="{ 'captcha-input--error': inputError }"
        :disabled="submitting"
        @input="inputError = ''"
        @keyup.enter="handleConfirm"
      >
        <template #prefix>
          <svg viewBox="0 0 24 24" width="18" height="18" fill="none" stroke="currentColor" stroke-width="1.5"
               stroke-linecap="round" stroke-linejoin="round">
            <rect x="3" y="11" width="18" height="11" rx="2" ry="2" />
            <path d="M7 11V7a5 5 0 0 1 10 0v4" />
          </svg>
        </template>
      </el-input>

      <p v-if="inputError" class="captcha-error-text">{{ inputError }}</p>
    </div>

    <template #footer>
      <el-button @click="handleCancel" :disabled="submitting">取消</el-button>
      <el-button type="primary" @click="handleConfirm" :loading="submitting" :disabled="!answer.trim()">
        确认
      </el-button>
    </template>
  </el-dialog>
</template>

<script setup lang="ts">
import { computed, ref, nextTick, type ComponentPublicInstance } from 'vue'
import * as authApi from '@/api/auth.api'
import { showApiError } from '@/api/http'
import type { CaptchaResponse, SendCodeResponse } from '@/types/auth'

// ── 图形验证码对话框 ──
// 这是「发送邮箱验证码」的前置屏障：必须先正确输入 4 位图形验证码，
// 才能调用 sendCode API。防止机器人批量调用发送接口。
//
// 流程：
// 1. 父组件（RegisterPage.vue）点击「发送验证码」→ 打开本对话框
// 2. 对话框 onOpen 自动调用 loadCaptcha() 获取图片
// 3. 用户输入 4 位数字 → 点击确认 → handleConfirm 调 sendCode API
// 4. 成功 → emit('sent', cooldownSeconds) 通知父组件启动倒计时 + 关闭对话框
// 5. 失败 → 显示错误 + 自动刷新验证码

/** 父组件传入的控制属性 */
const props = defineProps<{
  modelValue: boolean  // 对话框是否可见
  email: string        // 注册页输入的邮箱，传给 sendCode
}>()

/** 向父组件发送事件 */
const emit = defineEmits<{
  (e: 'update:modelValue', value: boolean): void
  (e: 'sent', cooldownSeconds: number): void  // 验证码发送成功，带回冷却秒数
  (e: 'cancel'): void                          // 用户取消
}>()

/**
 * v-model 双向绑定：子组件通过 emit('update:modelValue') 修改父组件状态。
 * computed 的 get/set 实现了：props.modelValue → 对话框 visible，关闭时回写。
 */
const visible = computed({
  get: () => props.modelValue,
  set: (val) => emit('update:modelValue', val),
})

const inputRef = ref<ComponentPublicInstance<{ focus: () => void }>>()
const imageBase64 = ref('')        // 验证码图片 base64 数据
const answer = ref('')             // 用户输入的 4 位数字
const inputError = ref('')         // 输入错误提示文本
const loadingCaptcha = ref(false)  // 正在加载验证码图片
const submitting = ref(false)      // 正在向 /auth/send-code 提交
let currentToken = ''               // 当前图形验证码的 token，提交时回传给后端

/**
 * 从后端获取新图形验证码。
 * 对话框打开时自动调用；用户点击刷新按钮手动调用；验证失败后自动调用。
 * 加载完成后自动聚焦输入框。
 */
async function loadCaptcha() {
  loadingCaptcha.value = true
  imageBase64.value = ''
  inputError.value = ''
  try {
    const data: CaptchaResponse = await authApi.getCaptcha()
    imageBase64.value = data.imageBase64
    currentToken = data.captchaToken
    answer.value = ''
    await nextTick()
    inputRef.value?.focus()
  } catch (err) {
    showApiError(err, '获取验证码失败')
  } finally {
    loadingCaptcha.value = false
  }
}

/**
 * 用户点击「确认」按钮或按 Enter。
 * 先校验格式（必须是 4 位数字），再调 sendCode API。
 * 成功 → 关闭对话框，通知父组件启动倒计时。
 * 失败 → 在对话框内显示错误 + 自动刷新验证码。
 */
async function handleConfirm() {
  const trimmed = answer.value.trim()
  if (trimmed.length !== 4 || !/^\d{4}$/.test(trimmed)) {
    inputError.value = '请输入 4 位数字'
    return
  }

  submitting.value = true
  inputError.value = ''
  try {
    const response: SendCodeResponse = await authApi.sendCode({
      email: props.email,
      captchaToken: currentToken,
      captchaAnswer: trimmed,
    })
    // 成功：关闭对话框，通知父组件启动倒计时
    visible.value = false
    emit('sent', response.cooldownSeconds)
  } catch (err) {
    // 失败：在对话框内显示错误，刷新验证码，让用户重试
    showApiError(err, '验证失败')
    inputError.value = '验证码错误，请重新输入'
    await loadCaptcha()
  } finally {
    submitting.value = false
  }
}

/**
 * 用户点击「取消」按钮或按 ESC。
 * 如果正在提交中（submitting）则忽略点击，防止竞态。
 */
function handleCancel() {
  if (submitting.value) return
  emit('cancel')
}
</script>

<style scoped>
.captcha-body {
  display: flex;
  flex-direction: column;
  align-items: center;
  gap: 16px;
}

.captcha-hint {
  margin: 0;
  font-size: 14px;
  color: var(--text-secondary);
}

.captcha-image-box {
  position: relative;
  display: inline-block;
  border: 1px solid var(--glass-border);
  border-radius: var(--radius-sm);
  overflow: hidden;
  background: #fff;
}

.captcha-image {
  display: block;
  width: 130px;
  height: 50px;
}

.captcha-image--loading {
  display: flex;
  align-items: center;
  justify-content: center;
  background: var(--glass-bg-input);
  color: var(--text-muted);
  font-size: 13px;
}

.captcha-refresh-btn {
  position: absolute;
  top: 0;
  right: 0;
  width: 28px;
  height: 28px;
  display: flex;
  align-items: center;
  justify-content: center;
  border: none;
  border-left: 1px solid var(--glass-border);
  border-bottom: 1px solid var(--glass-border);
  border-radius: 0 0 0 var(--radius-sm);
  background: var(--glass-bg);
  color: var(--text-secondary);
  cursor: pointer;
  transition: all var(--duration-fast) var(--ease-out-expo);
}

.captcha-refresh-btn:hover {
  background: var(--glass-bg-hover);
  color: var(--accent-primary);
}

.captcha-refresh-btn:disabled {
  cursor: not-allowed;
  opacity: 0.5;
}

.captcha-refresh-btn--spinning {
  animation: spin 0.8s linear infinite;
}

@keyframes spin {
  from { transform: rotate(0deg); }
  to   { transform: rotate(360deg); }
}

.captcha-input {
  width: 100%;
}

.captcha-input--error :deep(.el-input__wrapper) {
  border-color: var(--accent-danger) !important;
  box-shadow: 0 0 0 3px var(--accent-danger-soft) !important;
}

.captcha-error-text {
  margin: -8px 0 0;
  font-size: 12px;
  color: var(--accent-danger);
}
</style>
