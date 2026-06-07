import type { UUID } from './api'
import type { MemoryGrade, MemoryState } from './enums'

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
