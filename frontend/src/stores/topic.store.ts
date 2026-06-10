import { defineStore } from 'pinia'

import * as topicApi from '@/api/topic.api'
import type { UUID } from '@/types/api'
import type { TopicNode } from '@/types/topic'

interface TopicState {
  tree: TopicNode[]
  selectedTopicId: UUID | null
  loading: boolean
}

export const useTopicStore = defineStore('topic', {
  state: (): TopicState => ({
    tree: [],
    selectedTopicId: null,
    loading: false,
  }),
  actions: {
    async loadTree() {
      this.loading = true
      try {
        this.tree = await topicApi.getTopicTree()
      } finally {
        this.loading = false
      }
    },
    setSelectedTopicId(id: UUID | null) {
      this.selectedTopicId = id
    },
    clearSelected() {
      this.selectedTopicId = null
    },
  },
})
