export interface ApiResult<T> {
  code: number
  message: string
  data: T
  traceId: string
}

export class ApiError extends Error {
  constructor(
    message: string,
    public readonly code?: number,
    public readonly traceId?: string,
    public readonly status?: number,
  ) {
    super(message)
    this.name = 'ApiError'
  }
}

export type UUID = string
