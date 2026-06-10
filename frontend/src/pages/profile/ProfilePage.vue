<template>
  <div class="profile-page">
    <h2>个人信息</h2>

    <!-- 用户信息卡片 -->
    <div class="profile-page__section">
      <p class="profile-page__section-title">账号信息</p>
      <div class="glass-panel profile-page__card">
        <div class="profile-page__user-row">
          <div class="profile-page__avatar">
            {{ authStore.user?.nickname?.charAt(0) || '?' }}
          </div>
          <div class="profile-page__user-info">
            <div class="profile-page__user-name">{{ authStore.user?.nickname || '-' }}</div>
            <div class="profile-page__user-email">{{ authStore.user?.email || '-' }}</div>
          </div>
        </div>

        <div class="profile-page__actions">
          <button class="profile-page__action-btn" @click="openNicknameDialog">
            <span class="profile-page__action-icon"><EditIcon /></span>
            <span>修改昵称</span>
          </button>
          <button class="profile-page__action-btn" @click="openPasswordDialog">
            <span class="profile-page__action-icon"><LockIcon /></span>
            <span>修改密码</span>
          </button>
        </div>
      </div>
    </div>

    <!-- 危险操作 -->
    <div class="profile-page__section">
      <p class="profile-page__section-title">账号管理</p>
      <div class="glass-panel profile-page__card">
        <div class="profile-page__danger-zone">
          <el-button type="danger" plain :icon="DeleteIcon" @click="handleDeleteAccount">
            注销账号
          </el-button>
          <p style="margin: 10px 0 0; font-size: 13px; color: var(--text-muted)">
            注销后所有数据将被永久删除，不可恢复。
          </p>
        </div>
      </div>
    </div>

    <!-- 修改昵称弹窗 -->
    <el-dialog v-model="nicknameDialogVisible" title="修改昵称" width="480px">
      <el-form ref="nicknameFormRef" :model="nicknameForm" :rules="nicknameRules" label-position="top">
        <el-form-item label="新昵称" prop="nickname">
          <el-input v-model="nicknameForm.nickname" maxlength="80" show-word-limit />
        </el-form-item>
      </el-form>
      <template #footer>
        <el-button @click="nicknameDialogVisible = false">取消</el-button>
        <el-button
          type="primary"
          :loading="nicknameSubmitting"
          @click="handleSaveNickname"
        >
          保存
        </el-button>
      </template>
    </el-dialog>

    <!-- 修改密码弹窗 -->
    <el-dialog v-model="passwordDialogVisible" title="修改密码" width="480px">
      <el-form ref="passwordFormRef" :model="passwordForm" :rules="passwordRules" label-position="top">
        <el-form-item label="当前密码" prop="oldPassword">
          <el-input v-model="passwordForm.oldPassword" type="password" show-password />
        </el-form-item>
        <el-form-item label="新密码" prop="newPassword">
          <el-input v-model="passwordForm.newPassword" type="password" show-password placeholder="至少 8 位" />
        </el-form-item>
        <el-form-item label="确认新密码" prop="newPasswordConfirm">
          <el-input v-model="passwordForm.newPasswordConfirm" type="password" show-password />
        </el-form-item>
      </el-form>
      <template #footer>
        <el-button @click="passwordDialogVisible = false">取消</el-button>
        <el-button
          type="primary"
          :loading="passwordSubmitting"
          @click="handleSavePassword"
        >
          保存
        </el-button>
      </template>
    </el-dialog>
  </div>
</template>

<script setup lang="ts">
import { reactive, ref } from 'vue'
import { useRouter } from 'vue-router'
import {
  Delete as DeleteIcon,
  Edit as EditIcon,
  Lock as LockIcon,
} from '@element-plus/icons-vue'
import { ElMessage, ElMessageBox, type FormInstance, type FormRules } from 'element-plus'

import { showApiError } from '@/api/http'
import { useAuthStore } from '@/stores/auth.store'

// ── 个人信息页 ──
// 展示当前用户资料（昵称、邮箱），提供三个操作：
// 1. 修改昵称（弹窗）
// 2. 修改密码（弹窗，成功后跳转登录页）
// 3. 注销账号（二次确认 → 删除 → 跳转登录页）

const authStore = useAuthStore()
const router = useRouter()

// ═══════ 修改昵称 ═══════

const nicknameDialogVisible = ref(false)
const nicknameSubmitting = ref(false)               // 昵称保存 loading
const nicknameFormRef = ref<FormInstance>()
const nicknameForm = reactive({ nickname: authStore.user?.nickname || '' })

const nicknameRules: FormRules = {
  nickname: [
    { required: true, message: '请输入昵称', trigger: 'blur' },
  ],
}

/** 打开修改昵称弹窗并回填当前昵称 */
function openNicknameDialog() {
  nicknameForm.nickname = authStore.user?.nickname || ''
  nicknameDialogVisible.value = true
}

/**
 * 保存昵称。
 * 校验 → authStore.updateNickname() → store 更新 user 对象 → 关闭弹窗。
 * 成功提示后 UI 自动响应（user.nickname 是响应式）。
 */
async function handleSaveNickname() {
  const valid = await nicknameFormRef.value?.validate().catch(() => false)
  if (!valid) return
  nicknameSubmitting.value = true
  try {
    await authStore.updateNickname(nicknameForm.nickname)
    ElMessage.success('昵称已更新')
    nicknameDialogVisible.value = false
  } catch (err) {
    showApiError(err, '修改昵称失败')
  } finally {
    nicknameSubmitting.value = false
  }
}

// ═══════ 修改密码 ═══════

const passwordDialogVisible = ref(false)
const passwordSubmitting = ref(false)               // 密码保存 loading
const passwordFormRef = ref<FormInstance>()
const passwordForm = reactive({
  oldPassword: '',
  newPassword: '',
  newPasswordConfirm: '',
})

/** 自定义密码确认校验器 */
const validateNewPasswordConfirm = (_rule: unknown, value: string, callback: (err?: Error) => void) => {
  if (value !== passwordForm.newPassword) {
    callback(new Error('两次输入的密码不一致'))
  } else {
    callback()
  }
}

const passwordRules: FormRules = {
  oldPassword: [
    { required: true, message: '请输入当前密码', trigger: 'blur' },
  ],
  newPassword: [
    { required: true, message: '请输入新密码', trigger: 'blur' },
    { min: 8, max: 80, message: '密码需要 8-80 个字符', trigger: 'blur' },
  ],
  newPasswordConfirm: [
    { required: true, message: '请确认新密码', trigger: 'blur' },
    { validator: validateNewPasswordConfirm, trigger: 'blur' },
  ],
}

/** 打开修改密码弹窗并清空所有字段 */
function openPasswordDialog() {
  passwordForm.oldPassword = ''
  passwordForm.newPassword = ''
  passwordForm.newPasswordConfirm = ''
  passwordDialogVisible.value = true
}

/**
 * 保存新密码。
 * 校验 → authStore.updatePassword() → 后端撤销所有 refresh session →
 * Cookie 被清空 → 前端跳转登录页（用户必须重新登录）。
 */
async function handleSavePassword() {
  const valid = await passwordFormRef.value?.validate().catch(() => false)
  if (!valid) return
  passwordSubmitting.value = true
  try {
    await authStore.updatePassword(passwordForm.oldPassword, passwordForm.newPassword)
    ElMessage.success('密码已修改，请重新登录')
    passwordDialogVisible.value = false
    await router.push('/login')
  } catch (err) {
    showApiError(err, '修改密码失败')
  } finally {
    passwordSubmitting.value = false
  }
}

// ═══════ 注销账号 ═══════

/**
 * 注销账号（软删除）。
 * 两次确认：
 *   - 第一次：ElMessageBox.confirm（警告文本）
 *   - 第二次：ElMessageBox.prompt（输入 "DELETE" 防止误操作）
 * 通过后调 authStore.deleteAccount() → 后端设 user.status=DISABLED →
 * Cookie 清空 → 跳转登录页。
 */
async function handleDeleteAccount() {
  // 第一次：确认警告
  try {
    await ElMessageBox.confirm(
      '注销后，你的账号及所有数据将被永久删除，不可恢复。确定要注销吗？',
      '注销确认',
      {
        type: 'warning',
        confirmButtonText: '确认注销',
        cancelButtonText: '取消',
        confirmButtonClass: 'el-button--danger',
      },
    )
  } catch {
    return  // 用户点了取消
  }

  // 第二次：输入 DELETE 确认
  try {
    await ElMessageBox.prompt('请输入"DELETE"确认注销', '二次确认', {
      type: 'warning',
      confirmButtonText: '确认注销',
      cancelButtonText: '取消',
      confirmButtonClass: 'el-button--danger',
      inputPattern: /^DELETE$/,
      inputErrorMessage: '请输入 DELETE（大写）',
    })
  } catch {
    return
  }

  try {
    await authStore.deleteAccount()
    ElMessage.success('账号已注销')
    await router.push('/login')
  } catch (err) {
    showApiError(err, '注销账号失败')
  }
}
</script>
