import { request } from '../../../lib/http/apiClient'
import type {
  AccessTokenResponse,
  BootstrapStatus,
  ChangePasswordRequest,
  LoginRequest,
  RegisterRequest,
  RegistrationSettingsResponse,
  SessionResponse,
  UpdateCheckResponse,
  UpdateRequestResponse,
  UpdateStatusResponse,
  UpdateVersionInfo,
} from '../types'

export function getBootstrapStatus() {
  return request<BootstrapStatus>('/api/system/bootstrap', { skipAuth: true })
}

export function login(payload: LoginRequest) {
  return request<AccessTokenResponse>('/api/system/login', {
    method: 'POST',
    body: payload,
    skipAuth: true,
  })
}

export function register(payload: RegisterRequest) {
  return request<AccessTokenResponse>('/api/system/register', {
    method: 'POST',
    body: payload,
    skipAuth: true,
  })
}

export function getSession() {
  return request<SessionResponse>('/api/system/session')
}

export function updateRegistrationSettings(registrationEnabled: boolean) {
  return request<RegistrationSettingsResponse>('/api/system/registration-settings', {
    method: 'PUT',
    body: { registrationEnabled },
  })
}

export function changePassword(payload: ChangePasswordRequest) {
  return request<void>('/api/system/password', {
    method: 'PUT',
    body: payload,
  })
}

export function getUpdateVersion() {
  return request<UpdateVersionInfo>('/api/system/update/version')
}

export function checkForUpdate(force = false) {
  return request<UpdateCheckResponse>(`/api/system/update/check?force=${force ? 'true' : 'false'}`)
}

export function requestUpdate(version: string) {
  return request<UpdateRequestResponse>('/api/system/update/request', {
    method: 'POST',
    body: { version },
  })
}

export function getUpdateStatus() {
  return request<UpdateStatusResponse>('/api/system/update/status')
}
