//
// ── 练习域的类型定义 ──
//
// 核心概念层级：
//   StudyPlan ──> StudyPlanDay ──> StudyPlanItem ──> ReviewCard ──> Question
//     (计划)        (学习日)         (队列项)         (复习卡)      (题目)
//
// Question：    题目的纯内容（题面和答案），不关心用户的记忆状态
// ReviewCard：  该用户对某道题的记忆状态（stability/difficulty/dueAt）
// StudyPlanItem：计划模式下某天的队列中的一项，指向 ReviewCard
// StudyPlanDay： 计划中的一天，记录当日新题配额
// StudyPlan：    一个刷题计划，绑定主题+天数
//
// StudySessionResponse 是最重要的响应类型：
// 一次 API 调用返回用户当日刷题的完整上下文（计划元数据 + 进度统计 + 当前题目）

import type { UUID } from './api'
import type {
  MemoryGrade,
  MemoryState,
  StudyPlanItemStatus,
  StudyPlanItemType,
  StudyPlanStatus,
} from './enums'

export interface QuestionDto {
  id: UUID
  stemMd: string
  answerMd: string | null
  difficultyLabel: string | null
}

export interface ReviewCardDto {
  id: UUID
  memoryState: MemoryState
  stability: number
  difficulty: number
  dueAt: string
  fsrsState: string | null
  lastRating: string | null
  reviewCount: number
  lapseCount: number
}

export interface NextCardResponse {
  reviewCard: ReviewCardDto
  question: QuestionDto
  position: number
  total: number
}

export interface ReviewRequest {
  reviewCardId: UUID
  memoryGrade: MemoryGrade
  responseMs?: number
}

export interface CreatePlanRequest {
  topicId: UUID
  durationDays: number
}

export interface ReschedulePlanRequest {
  durationDays: number
}

export interface StudyPlanDto {
  id: UUID
  topicId: UUID
  topicName: string
  durationDays: number
  currentDayNumber: number
  currentStudyDate: string | null
  status: StudyPlanStatus
}

export interface StudyPlanItemDto {
  id: UUID
  itemType: StudyPlanItemType
  status: StudyPlanItemStatus
  position: number
  reviewCard: ReviewCardDto
  question: QuestionDto
}

export interface StudySessionResponse {
  plan: StudyPlanDto | null
  dayNumber: number
  studyDate: string | null
  todayNewQuota: number
  todayNewCompleted: number
  todayNewTotal: number
  duePendingCount: number
  dueBacklogCount: number
  completedCount: number
  totalCount: number
  position: number
  completed: boolean
  currentItem: StudyPlanItemDto | null
  topicTotalCards: number
  topicReviewedCards: number
}

export interface ReviewPlanItemRequest {
  memoryGrade: MemoryGrade
  responseMs?: number
}

export interface ReviewResponse {
  nextDueAt: string
  reviewCard: ReviewCardDto
}

export interface UpdateAnswerRequest {
  answerMd: string
}

export interface GetNextCardParams {
  topicIds?: UUID[]
  includeNew?: boolean
  offset?: number
}
