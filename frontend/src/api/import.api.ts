import { http } from './http'
import type { UUID } from '@/types/api'
import type {
  ImportJobResponse,
  ImportResponse,
  ImportTextRequest,
  SourceDocumentResponse,
} from '@/types/import'

export function importText(payload: ImportTextRequest) {
  return http.post<ImportResponse, ImportResponse>('/documents/imports/text', payload)
}

export function getImportJob(jobId: UUID) {
  return http.get<ImportJobResponse, ImportJobResponse>(`/import-jobs/${jobId}`)
}

export function getLatestImportJob() {
  return http.get<ImportJobResponse | null, ImportJobResponse | null>('/import-jobs/latest')
}

export function listDocuments() {
  return http.get<SourceDocumentResponse[], SourceDocumentResponse[]>('/documents')
}

export function deleteDocument(documentId: UUID) {
  return http.delete<void, void>(`/documents/${documentId}`)
}
