export interface BootstrapStatus {
  hasUsers: boolean
  registrationEnabled: boolean
}

export interface SessionUser {
  userId: number
  username: string
  admin: boolean
}

export interface AccessTokenResponse {
  accessToken: string
  user: SessionUser
}

export interface SessionResponse {
  user: SessionUser
  registrationEnabled: boolean
}

export interface LoginRequest {
  username: string
  password: string
}

export interface RegisterRequest {
  username: string
  password: string
}

export interface RegistrationSettingsResponse {
  registrationEnabled: boolean
}

export interface ChangePasswordRequest {
  currentPassword: string
  newPassword: string
}

export interface UpdateVersionInfo {
  version: string
  buildTime: string | null
  artifact: string | null
}

export type UpdateMode = 'manual' | 'updater'

export interface UpdateCheckResponse {
  currentVersion: string
  latestVersion: string
  updateAvailable: boolean
  releaseName: string | null
  releaseNotes: string | null
  releaseUrl: string | null
  publishedAt: string | null
  checkedAt: string | null
  cached: boolean
  mode: UpdateMode
}

export interface UpdateRequestResponse {
  mode: UpdateMode
  version: string
  command: string | null
  requestId: string | null
}

export interface UpdateStatusResponse {
  mode: UpdateMode
  pending: boolean
  state: string
  targetVersion: string | null
  previousVersion: string | null
  message: string | null
  startedAt: string | null
  finishedAt: string | null
  requestId: string | null
}
