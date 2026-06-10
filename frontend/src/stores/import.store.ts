import { defineStore } from 'pinia'

import * as importApi from '@/api/import.api'
import { useAuthStore } from '@/stores/auth.store'
import { ApiError } from '@/types/api'
import type { UUID } from '@/types/api'
import type { ImportJobResponse } from '@/types/import'

function userKey(suffix: string): string | null {
  const userId = useAuthStore().user?.id
  if (!userId) return null
  return `interreview:${userId}:${suffix}`
}

interface ImportJobRecord {
  jobId: UUID
  documentId: UUID
  title: string
  status: 'COMPLETED' | 'FAILED'
  errorMessage: string | null
  questionCount: number
}

interface ImportState {
  title: string
  markdown: string
  activeJob: ImportJobResponse | null
  /** 是否在当前页面 session 内刚刚完成（用于显示"导入完成"成功页） */
  justCompleted: boolean
  history: ImportJobRecord[]
  polling: boolean
  submitting: boolean
  pollTimer: number | null
}

//
// ── 业务背景 ──
// Markdown 导入是异步流程：用户提交文本 → 后端立即返回 jobId → 后台分段抽题去重建卡片。
// 前端维护一个 activeJob（进行中）和一份 history（已完成归档）。
//
// ── 页面生命周期 ──
// 1. onMounted: restoreActiveJob() → 检查是否有未完成的 job，恢复轮询
// 2. 用户提交: importText() → 清空表单 → loadJob() → startPolling()
// 3. 轮询中: 每 1.5s 查询 job 状态，展示进度
// 4. 终态: job COMPLETED/FAILED → stopPolling() → archiveCurrent() → 展示结果
// 5. onUnmounted: stopPolling()
//
// ── localStorage 策略 ──
// lastImportJobId 和 history 以 userKey 为前缀存储在 localStorage 中，
// 保证多用户切换时不会看到别人的导入记录。
export const useImportStore = defineStore('import', {
  state: (): ImportState => ({
    title: '',
    markdown: '',
    activeJob: null,
    justCompleted: false,
    history: [],
    polling: false,
    submitting: false,
    pollTimer: null,
  }),
  getters: {
    isFinished: (state) =>
      state.activeJob?.status === 'COMPLETED' || state.activeJob?.status === 'FAILED',
  },
  actions: {
    loadHistory() {
      this.history = readHistory()
    },
    async importText() {
      this.submitting = true
      // 在提交前保存标题，提交完成后 title/markdown 会被清空
      const submittedTitle = this.title || '未命名笔记'
      try {
        const response = await importApi.importText({
          title: this.title,
          markdown: this.markdown,
        })
        this.justCompleted = false

        setLastJobId(response.jobId)
        // loadJob 和 startPolling 必须在清空表单前调用：loadJob 如果失败，
        // 保留表单内容让用户可以重试，而不是丢失已提交的内容。
        await this.loadJob(response.jobId, submittedTitle)
        this.title = ''
        this.markdown = ''
        this.startPolling(response.jobId)
        return response
      } finally {
        this.submitting = false
      }
    },
    async loadJob(jobId: UUID, title?: string) {
      const job = await importApi.getImportJob(jobId)
      this.activeJob = job
      setLastJobId(jobId)

      // job 进入终态 → 归档到 history，标记 justCompleted
      if (job.status === 'COMPLETED' || job.status === 'FAILED') {
        this.archiveCurrent(title)
        this.justCompleted = true
      }
      return job
    },
    archiveCurrent(title?: string) {
      if (!this.activeJob) return
      const job = this.activeJob
      if (job.status !== 'COMPLETED' && job.status !== 'FAILED') return

      // 用 jobId 去重，已有的更新，没有的插入
      const idx = this.history.findIndex((h) => h.jobId === job.jobId)
      // 优先使用传入的 title，其次保留已有记录的标题，最后用默认值
      const resolvedTitle = title || (idx >= 0 ? this.history[idx].title : undefined) || '未命名笔记'
      const record: ImportJobRecord = {
        jobId: job.jobId,
        documentId: job.documentId,
        title: resolvedTitle,
        status: job.status,
        errorMessage: job.errorMessage,
        questionCount: job.processedSegments, // 后端实际处理的分段数
      }
      if (idx >= 0) {
        this.history[idx] = record
      } else {
        this.history.unshift(record)
      }
      persistHistory(this.history)
    },
    async restoreActiveJob() {
      this.justCompleted = false
      this.loadHistory()

      // 如果已经有 activeJob 且未完成 → 恢复轮询
      if (this.activeJob) {
        if (!isFinishedJob(this.activeJob)) {
          this.startPolling(this.activeJob.jobId)
        }
        return this.activeJob
      }

      // 优先恢复 localStorage 记录的最近 jobId
      const jobId = getLastJobId()
      let restoredJob: ImportJobResponse | null = null

      if (jobId) {
        try {
          restoredJob = await importApi.getImportJob(jobId)
        } catch (error) {
          if (isRestoreAuthError(error)) {
            removeLastJobId()
          }
          restoredJob = null
        }
      }

      // 如果本地记录失效，回退到后端最新 job
      if (!restoredJob) {
        try {
          restoredJob = await importApi.getLatestImportJob()
          if (restoredJob) {
            setLastJobId(restoredJob.jobId)
          }
        } catch (error) {
          if (isRestoreAuthError(error)) {
            removeLastJobId()
          }
          restoredJob = null
        }
      }

      if (!restoredJob) {
        this.activeJob = null
        removeLastJobId()
        this.stopPolling()
        return null
      }

      // 关键分支：已完成的 job → 归档，不恢复
      if (isFinishedJob(restoredJob)) {
        // 短暂挂载然后归档（需要 activeJob 先设置才能进 archiveCurrent）
        this.activeJob = restoredJob
        this.archiveCurrent()
        // 已完成不显示在 active 栏，UI 只有历史列表
        this.justCompleted = false
        // 清除 localStorage 记录，下次不再恢复
        removeLastJobId()
        return null
      }

      // PENDING / PROCESSING → 恢复为 activeJob 并开始轮询
      this.activeJob = restoredJob
      this.startPolling(restoredJob.jobId)
      return restoredJob
    },
    startPolling(jobId: UUID) {
      this.stopPolling()
      this.polling = true
      this.pollTimer = window.setInterval(async () => {
        try {
          const job = await importApi.getImportJob(jobId)
          this.activeJob = job
          if (job.status === 'COMPLETED' || job.status === 'FAILED') {
            this.stopPolling()
            this.archiveCurrent()
            this.justCompleted = true
          }
        } catch {
          this.stopPolling()
        }
      }, 1500)
    },
    stopPolling() {
      if (this.pollTimer !== null) {
        window.clearInterval(this.pollTimer)
      }
      this.pollTimer = null
      this.polling = false
    },
    resetDraft() {
      // 如果当前有已完成的 job，归档后清空
      if (this.activeJob && isFinishedJob(this.activeJob)) {
        this.archiveCurrent()
      }
      this.title = ''
      this.markdown = ''
      this.activeJob = null
      this.justCompleted = false
      removeLastJobId()
      this.stopPolling()
    },
    dismissCompleted() {
      // 用户主动关闭"导入完成"提示，job 已经归档到 history 了
      this.justCompleted = false
    },
    clearHistory() {
      this.history = []
      persistHistory([])
    },
  },
})

function isFinishedJob(job: ImportJobResponse) {
  return job.status === 'COMPLETED' || job.status === 'FAILED'
}

function isRestoreAuthError(error: unknown) {
  return error instanceof ApiError
    && (error.status === 401 || error.status === 403 || error.code === 401 || error.code === 403)
}

// ── user-scoped localStorage ──

function getLastJobId(): string | null {
  const key = userKey('last-import-job-id')
  return key ? window.localStorage.getItem(key) : null
}

function setLastJobId(jobId: string) {
  const key = userKey('last-import-job-id')
  if (key) window.localStorage.setItem(key, jobId)
}

function removeLastJobId() {
  const key = userKey('last-import-job-id')
  if (key) window.localStorage.removeItem(key)
}

function readHistory(): ImportJobRecord[] {
  try {
    const key = userKey('import-history')
    if (!key) return []
    const raw = window.localStorage.getItem(key)
    if (!raw) return []
    const parsed = JSON.parse(raw)
    if (Array.isArray(parsed)) return parsed
  } catch {
    // corrupt data
  }
  return []
}

function persistHistory(history: ImportJobRecord[]) {
  const key = userKey('import-history')
  if (key) window.localStorage.setItem(key, JSON.stringify(history))
}
