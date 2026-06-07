import type { UUID } from './api'
import type { ImportStatus } from './enums'

export interface ImportTextRequest {
  title: string
  markdown: string
}

export interface ImportResponse {
  jobId: UUID
  documentId: UUID
}

export interface ImportJobResponse {
  jobId: UUID
  documentId: UUID
  status: ImportStatus
  progress: number
  totalSegments: number
  processedSegments: number
  errorMessage: string | null
  warning: string | null
}

export interface SourceDocumentResponse {
  documentId: UUID
  title: string
  sourceType: string
  importStatus: ImportStatus
  createdAt: string
  questionCount: number
  latestJobId: UUID | null
}
