import { ApiError } from '@/types/api'

export function getErrorMessage(error: unknown, fallback = '操作失败') {
  if (error instanceof ApiError) {
    return error.traceId ? `${error.message}（TraceId: ${error.traceId}）` : error.message
  }
  if (error instanceof Error) {
    return error.message
  }
  return fallback
}
