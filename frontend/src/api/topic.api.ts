import { http } from './http'
import type { TopicNode } from '@/types/topic'

export function getTopicTree() {
  return http.get<TopicNode[], TopicNode[]>('/topics/tree')
}
