import { defineStore } from 'pinia'

import * as topicApi from '@/api/topic.api'
import type { UUID } from '@/types/api'
import type { TopicNode } from '@/types/topic'

interface TopicState {
  tree: TopicNode[]
  selectedTopicIds: UUID[]
  loading: boolean
}

export const useTopicStore = defineStore('topic', {
  state: (): TopicState => ({
    tree: [],
    selectedTopicIds: [],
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
    setSelectedTopicIds(ids: UUID[]) {
      this.selectedTopicIds = ids
    },
    clearSelected() {
      this.selectedTopicIds = []
    },
  },
})
