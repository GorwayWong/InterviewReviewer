import { http } from './http'
import type {
  GetNextCardParams,
  CreatePlanRequest,
  NextCardResponse,
  QuestionDto,
  ReschedulePlanRequest,
  ReviewPlanItemRequest,
  ReviewRequest,
  ReviewResponse,
  StudySessionResponse,
  UpdateAnswerRequest,
} from '@/types/practice'
import type { UUID } from '@/types/api'

// ── 练习 API 层 ──
// 两种模式：
//   自由刷题：getNextCard → review（逐个取题 → 评分 → 再取下一题）
//   计划模式：createPlan → getSession → reviewSessionItem / skipSessionItem → advanceDay

// ═══════ 自由刷题 ═══════

/**
 * 获取下一张可练习的题卡。
 * @param topicIds  可选，按主题过滤
 * @param includeNew 是否包含未复习过的新题（默认 true）
 * @param offset    偏移量，用于在候选列表中前后切换
 * 返回 null 表示无题可练。
 */
export function getNextCard(params: GetNextCardParams = {}) {
  return http.get<NextCardResponse | null, NextCardResponse | null>('/practice/next', {
    params,
    // topicIds 是数组，后端按重复 query 参数接收：?topicIds=a&topicIds=b，而不是 topicIds[0]=a。
    paramsSerializer: {
      indexes: null,
    },
  })
}

/**
 * 提交一次复习评分（自由刷题模式）。
 * 请求体：reviewCardId + memoryGrade（AGAIN/HARD/GOOD/EASY）+ responseMs（反应时间，可选）
 * 返回：下次到期时间 + 更新后的 ReviewCard 状态。
 */
export function review(payload: ReviewRequest) {
  return http.post<ReviewResponse, ReviewResponse>('/practice/review', payload)
}

// ═══════ 计划模式 ═══════

/**
 * 创建刷题计划。
 * 选择主题 + 天数（5/10/15/20/25/30）→ 后端按天数均分新题 + 创建 StudyPlan。
 * 返回：StudySessionResponse（计划元数据 + 当前题目 + 进度统计）。
 */
export function createPlan(payload: CreatePlanRequest) {
  return http.post<StudySessionResponse, StudySessionResponse>('/practice/plans', payload)
}

/**
 * 获取当前计划模式的 session。
 * 这个接口是整个计划刷题的核心——一次调用拿到：
 *   当前题目（studyPlanItem → reviewCard → question）、
 *   进度统计（done/total/dueBacklog/newCompleted）、
 *   计划元数据（dayNumber/studyDate/remainDays）。
 * 页面每次加载和每次 review/skip 后都返回新 session。
 */
export function getSession() {
  return http.get<StudySessionResponse, StudySessionResponse>('/practice/session')
}

/**
 * 对计划模式队列中的一道题提交评分。
 * 请求体：memoryGrade + responseMs
 * 返回：更新后的 StudySessionResponse（包含下一题）。
 */
export function reviewSessionItem(itemId: UUID, payload: ReviewPlanItemRequest) {
  return http.post<StudySessionResponse, StudySessionResponse>(`/practice/session/items/${itemId}/review`, payload)
}

/**
 * 跳过当前到期复习题（仅 DUE 类型可跳过）。
 * 新题（NEW）不能跳过——必须评分。
 * 返回：更新后的 StudySessionResponse（下一题变成下一道未处理的）。
 */
export function skipSessionItem(itemId: UUID) {
  return http.post<StudySessionResponse, StudySessionResponse>(`/practice/session/items/${itemId}/skip`)
}

/**
 * 当前所有题处理完（或主动）进入下一天。
 * 后端将 currentDayNumber +1，生成新的每日队列。
 * 如果当天还有未完成的题 → 返回错误，拒绝推进。
 */
export function advancePlanDay(planId: UUID) {
  return http.post<StudySessionResponse, StudySessionResponse>(`/practice/plans/${planId}/advance-day`)
}

/**
 * 调整计划的总天数（不重置进度，只改 newQuota 分配）。
 * 请求体只需要 durationDays。
 */
export function reschedulePlan(planId: UUID, payload: ReschedulePlanRequest) {
  return http.patch<StudySessionResponse, StudySessionResponse>(`/practice/plans/${planId}/reschedule`, payload)
}

/**
 * 重置整个计划的复习卡状态。
 * 所有 reviewCard 的 stability/difficulty/dueAt 等字段回归初始值，
 * 旧计划归档 → 建新计划，历史 ReviewLog 保留。
 */
export function resetPlan(planId: UUID) {
  return http.post<StudySessionResponse, StudySessionResponse>(`/practice/plans/${planId}/reset`)
}

// ═══════ 题目编辑 ═══════

/**
 * 手动修改题目答案。
 * 先确认题目属于当前用户（通过 reviewCard），再更新 question.answerMd。
 * 不会覆盖已有答案——只在旧答案为空的条件下才会填充（后端保证）。
 */
export function updateQuestionAnswer(questionId: UUID, payload: UpdateAnswerRequest) {
  return http.patch<QuestionDto, QuestionDto>(`/practice/questions/${questionId}/answer`, payload)
}

/**
 * 从当前用户题库中删除一道题。
 * 后端会级联删除 reviewCard → reviewLog → sourceQuestion → question。
 * 如果题目被其他用户或资料引用 → 只删当前用户的复习卡而不删题目主体。
 */
export function deleteQuestion(questionId: UUID) {
  return http.delete<void, void>(`/practice/questions/${questionId}`)
}
