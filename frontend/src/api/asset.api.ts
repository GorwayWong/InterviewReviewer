import { http } from './http'
import type { UploadImageResponse } from '@/types/asset'

export function uploadImage(file: File) {
  const form = new FormData()
  form.append('file', file)
  return http.post<UploadImageResponse, UploadImageResponse>('/assets/images', form, {
    headers: {
      'Content-Type': 'multipart/form-data',
    },
  })
}
