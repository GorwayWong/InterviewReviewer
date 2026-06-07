import { defineStore } from 'pinia'

import * as practiceApi from '@/api/practice.api'
import { useTopicStore } from './topic.store'
import type { MemoryGrade } from '@/types/enums'
import type { NextCardResponse } from '@/types/practice'

interface PracticeState {
  current: NextCardResponse | null
  currentIndex: number
  answerVisible: boolean
  startedAt: number | null
  loading: boolean
  submitting: boolean
  includeNew: boolean
}

export const usePracticeStore = defineStore('practice', {
  state: (): PracticeState => ({
    current: null,
    currentIndex: 0,
    answerVisible: false,
    startedAt: null,
    loading: false,
    submitting: false,
    includeNew: true,
  }),
  getters: {
    canGoPrevious: (state) => !!state.current && state.currentIndex > 0,
    canGoNext: (state) => !!state.current && state.currentIndex < state.current.total - 1,
  },
  actions: {
    async fetchNext() {
      await this.fetchAt(0)
    },
    async fetchAt(offset: number) {
      const topicStore = useTopicStore()
      this.loading = true
      try {
        this.current = await practiceApi.getNextCard({
          topicIds: topicStore.selectedTopicIds,
          includeNew: this.includeNew,
          offset,
        })
        this.currentIndex = this.current ? this.current.position - 1 : 0
        this.answerVisible = false
        this.startedAt = this.current ? Date.now() : null
      } finally {
        this.loading = false
      }
    },
    async goPrevious() {
      if (!this.canGoPrevious) return
      await this.fetchAt(this.currentIndex - 1)
    },
    async goNext() {
      if (!this.canGoNext) return
      await this.fetchAt(this.currentIndex + 1)
    },
    showAnswer() {
      this.answerVisible = true
    },
    async review(memoryGrade: MemoryGrade) {
      if (!this.current) return null
      const responseMs = this.startedAt ? Date.now() - this.startedAt : undefined
      this.submitting = true
      try {
        const response = await practiceApi.review({
          reviewCardId: this.current.reviewCard.id,
          memoryGrade,
          responseMs,
        })
        await this.fetchNext()
        return response
      } finally {
        this.submitting = false
      }
    },
    async updateCurrentAnswer(answerMd: string) {
      if (!this.current) return null
      this.submitting = true
      try {
        const question = await practiceApi.updateQuestionAnswer(this.current.question.id, { answerMd })
        this.current = {
          ...this.current,
          question,
        }
        return question
      } finally {
        this.submitting = false
      }
    },
    async deleteCurrentQuestion() {
      if (!this.current) return
      const nextOffset = this.currentIndex
      this.submitting = true
      try {
        await practiceApi.deleteQuestion(this.current.question.id)
        await this.fetchAt(nextOffset)
      } finally {
        this.submitting = false
      }
    },
    resetCurrent() {
      this.current = null
      this.currentIndex = 0
      this.answerVisible = false
      this.startedAt = null
    },
    setIncludeNew(value: boolean) {
      this.includeNew = value
    },
  },
})
