import { defineStore } from 'pinia'

import * as practiceApi from '@/api/practice.api'
import type { UUID } from '@/types/api'
import type { MemoryGrade } from '@/types/enums'
import type { QuestionDto, StudySessionResponse } from '@/types/practice'

// ── PracticeState 字段说明 ──
//   session          — 当前 session 快照（plan + dayNumber + items + currentItem + 统计数据）
//   answerVisible    — 是否已显示答案（Space 键或点击切换）
//   startedAt        — 当前题面展示时刻的时间戳（ms），用于计算 responseMs
//   loading          — 是否正在加载 session
//   submitting       — 是否正在提交评分/跳过/创建计划等操作（前端防抖 + 按钮 loading）
//   selectedDuration — 主题选择器中当前选中的天数

interface PracticeState {
  session: StudySessionResponse | null
  answerVisible: boolean
  startedAt: number | null
  loading: boolean
  submitting: boolean
  selectedDuration: number
}

// ── 计划模式练习流（Study Plan Mode）的状态管理 ──
//
// 与自由刷题（next/review API）不同，计划模式一次性获取当日 session，
// session 包含当前题目、队列统计和计划元数据。每次 review/skip 后返回新的 session。
//
// 核心交互流程：
//   loadSession() → 展示当前题目（题面可见，答案隐藏）
//   showAnswer() → answerVisible=true，用户回忆后对比答案
//   reviewCurrent(grade) → 提交评分 → FSRS 调度 → 返回新 session（带下一题）
//   skipCurrent() → 跳过到期旧题 → 返回新 session
//   advanceDay() → 当天全部完成 → 进入下一天
//
// answerVisible 控制「点击显示答案」的交互：卡片展示题面，用户回忆后点「显示答案」
// 再根据记忆程度选择评分按钮。
//
// startedAt 记录用户看到题目题面的时间戳，用于计算 responseMs（反应时间），
// 这个数据传给后端 FSRS 调度器作为辅助参考。
export const usePracticeStore = defineStore('practice', {
  state: (): PracticeState => ({
    session: null,
    answerVisible: false,
    startedAt: null,
    loading: false,
    submitting: false,
    selectedDuration: 10,
  }),
  getters: {
    hasPlan: (state) => !!state.session?.plan,
    currentItem: (state) => state.session?.currentItem ?? null,
    currentQuestion: (state) => state.session?.currentItem?.question ?? null,
    currentReviewCard: (state) => state.session?.currentItem?.reviewCard ?? null,
    isCompleted: (state) => !!state.session?.plan && !!state.session.completed,
    canSkipCurrent: (state) => state.session?.currentItem?.itemType === 'DUE',
  },
  actions: {
    /**
     * 加载当前计划 session。
     * 这是计划模式的入口——调用 /practice/session 获取完整的当日刷题上下文。
     * loading=true 期间 UI 显示骨架屏。
     */
    async loadSession() {
      this.loading = true
      try {
        this.session = await practiceApi.getSession()
        this.resetAnswerState()
      } finally {
        this.loading = false
      }
    },
    /**
     * 创建新刷题计划。
     * 选择 topicId + durationDays → 创建 StudyPlan → 返回首个 session。
     * 如有旧计划 → 后端自动归档。
     */
    async createPlan(topicId: UUID) {
      this.submitting = true
      try {
        this.session = await practiceApi.createPlan({
          topicId,
          durationDays: this.selectedDuration,
        })
        this.resetAnswerState()
      } finally {
        this.submitting = false
      }
    },
    /** 切换 answerVisible 为 true，前端渲染答案区域 */
    showAnswer() {
      this.answerVisible = true
    },
    /**
     * 提交用户记忆评分。
     * 计算 responseMs（从题面展示到评分的时间差）→ 调后端 reviewSessionItem →
     * FSRS 调度返回新 session（currentItem 变成下一题）。
     * submitting 守卫防止键盘快捷键并发提交。
     */
    async reviewCurrent(memoryGrade: MemoryGrade) {
      if (!this.session?.currentItem || this.submitting) return
      const responseMs = this.startedAt ? Date.now() - this.startedAt : undefined
      this.submitting = true
      try {
        this.session = await practiceApi.reviewSessionItem(this.session.currentItem.id, {
          memoryGrade,
          responseMs,
        })
        this.resetAnswerState()
      } finally {
        this.submitting = false
      }
    },
    /**
     * 跳过当前到期旧题（仅 DUE 类型）。
     * NEW 类型不可跳过，必须评分。
     */
    async skipCurrent() {
      if (!this.session?.currentItem || this.session.currentItem.itemType !== 'DUE' || this.submitting) return
      this.submitting = true
      try {
        this.session = await practiceApi.skipSessionItem(this.session.currentItem.id)
        this.resetAnswerState()
      } finally {
        this.submitting = false
      }
    },
    /**
     * 当天所有题完成后进入下一天。
     * 后端推进 currentDayNumber+1，前端拿到新 session（新队列）。
     */
    async advanceDay() {
      if (!this.session?.plan) return
      this.submitting = true
      try {
        this.session = await practiceApi.advancePlanDay(this.session.plan.id)
        this.resetAnswerState()
      } finally {
        this.submitting = false
      }
    },
    /**
     * 调整计划总天数（不重置进度）。
     * 只改变 newQuota 分配比例，已完成的 item 不变。
     */
    async reschedulePlan(durationDays: number) {
      if (!this.session?.plan) return
      this.submitting = true
      try {
        this.session = await practiceApi.reschedulePlan(this.session.plan.id, { durationDays })
        this.selectedDuration = durationDays
        this.resetAnswerState()
      } finally {
        this.submitting = false
      }
    },
    /**
     * 重置计划进度。
     * 所有 reviewCard 回归初始状态（NEW，stability=1，difficulty=5，dueAt=now），
     * 历史 ReviewLog 保留。旧计划归档，创建新计划。
     */
    async resetPlan() {
      if (!this.session?.plan) return
      this.submitting = true
      try {
        this.session = await practiceApi.resetPlan(this.session.plan.id)
        this.resetAnswerState()
      } finally {
        this.submitting = false
      }
    },
    /**
     * 修改当前题目的答案。
     * 调后端 updateQuestionAnswer → 返回更新后的 QuestionDto →
     * replaceCurrentQuestion 替换 session 中的 question 对象。
     */
    async updateCurrentAnswer(answerMd: string) {
      if (!this.session?.currentItem) return null
      this.submitting = true
      try {
        const question = await practiceApi.updateQuestionAnswer(this.session.currentItem.question.id, { answerMd })
        this.replaceCurrentQuestion(question)
        return question
      } finally {
        this.submitting = false
      }
    },
    /** 设置计划选择器天数 */
    setSelectedDuration(value: number) {
      this.selectedDuration = value
    },
    /** 退出计划模式，清空 session */
    resetCurrent() {
      this.session = null
      this.resetAnswerState()
    },
    /**
     * 重置答题 UI 状态：隐藏答案 + 记录新题面展示时间。
     * 每次获取新 session 后调用（加载/评分/跳过/推进后）。
     */
    resetAnswerState() {
      this.answerVisible = false
      this.startedAt = this.session?.currentItem ? Date.now() : null
    },
    /**
     * 无刷新替换当前题目的 question 对象。
     * 用户修改答案后，无需重新请求 session，直接 patch 内存中的 question。
     */
    replaceCurrentQuestion(question: QuestionDto) {
      if (!this.session?.currentItem) return
      this.session = {
        ...this.session,
        currentItem: {
          ...this.session.currentItem,
          question,
        },
      }
    },
  },
})
