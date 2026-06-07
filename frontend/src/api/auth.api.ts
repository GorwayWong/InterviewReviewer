import { http } from './http'
import type { LoginRequest, LoginResponse, RegisterRequest, RegisterResponse, UserDto } from '@/types/auth'

export function register(payload: RegisterRequest) {
  return http.post<RegisterResponse, RegisterResponse>('/auth/register', payload)
}

export function login(payload: LoginRequest) {
  return http.post<LoginResponse, LoginResponse>('/auth/login', payload)
}

export function refresh() {
  return http.post<LoginResponse, LoginResponse>('/auth/refresh')
}

export function logout() {
  return http.post<void, void>('/auth/logout')
}

export function me() {
  return http.get<UserDto, UserDto>('/auth/me')
}
