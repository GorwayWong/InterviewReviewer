import type { UUID } from './api'

export interface TopicNode {
  id: UUID
  name: string
  slug: string
  children: TopicNode[]
}
