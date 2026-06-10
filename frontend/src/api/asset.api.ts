import { http } from './http'
import type { UploadImageResponse } from '@/types/asset'

export function uploadImage(file: File) {
  const form = new FormData()
  form.append('file', file)
  // 不要手动设置 Content-Type，让 axios 自动添加带 boundary 的 multipart/form-data
  return http.post<UploadImageResponse, UploadImageResponse>('/assets/images', form)
}
