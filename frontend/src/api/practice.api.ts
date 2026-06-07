import { http } from './http'
import type {
  GetNextCardParams,
  NextCardResponse,
  QuestionDto,
  ReviewRequest,
  ReviewResponse,
  UpdateAnswerRequest,
} from '@/types/practice'
import type { UUID } from '@/types/api'

export function getNextCard(params: GetNextCardParams = {}) {
  return http.get<NextCardResponse | null, NextCardResponse | null>('/practice/next', {
    params,
    paramsSerializer: {
      indexes: null,
    },
  })
}

export function review(payload: ReviewRequest) {
  return http.post<ReviewResponse, ReviewResponse>('/practice/review', payload)
}

export function updateQuestionAnswer(questionId: UUID, payload: UpdateAnswerRequest) {
  return http.patch<QuestionDto, QuestionDto>(`/practice/questions/${questionId}/answer`, payload)
}

export function deleteQuestion(questionId: UUID) {
  return http.delete<void, void>(`/practice/questions/${questionId}`)
}
