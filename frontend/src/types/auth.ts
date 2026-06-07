import type { UUID } from './api'

export interface RegisterRequest {
  email: string
  password: string
  nickname: string
}

export interface LoginRequest {
  email: string
  password: string
}

export interface UserDto {
  id: UUID
  email: string
  nickname: string
}

export interface RegisterResponse {
  userId: UUID
}

export interface LoginResponse {
  accessToken: string
  expiresIn: number
  user: UserDto
}
