import { clearAccessToken, getAccessToken } from '../../../lib/auth/tokenStorage'
import i18n from '../../../i18n'
import { streamEvents } from '../../../lib/sse/streamEvents'
import type {
  AiChatConversation,
  AiChatCompletionResponse,
  AiChatMessage,
  AiChatEvent,
  AiChatRequest,
  AiBulletRewriteRequest,
  AiBulletRewriteResponse,
  AiCoverLetter,
  AiCoverLetterGenerateRequest,
  AiCoverLetterUpdateRequest,
  AiResumeTranslationRequest,
  AiResumeTranslationResponse,
  AiResumeScoreRequest,
  AiResumeScoreResponse,
  AiConfiguration,
  AiConfigurationRequest,
  EmbeddingConfigurationRequest,
  AiResumeSuggestionStatus,
  ListModelsRequest,
  ListModelsResponse,
  PersistedAiResumeScoreResponse,
  VendorMetadata,
} from '../types'

interface ApiEnvelope<T> {
  success: boolean
  data: T
  message: string
}

const API_BASE_URL = import.meta.env.VITE_API_BASE_URL ?? 'http://localhost:8080'

export async function getAiConfiguration() {
  return requestJson<AiConfiguration>('/api/ai/configuration')
}

export async function saveAiConfiguration(payload: AiConfigurationRequest) {
  return requestJson<AiConfiguration>('/api/ai/configuration', {
    method: 'PUT',
    body: payload,
  })
}

export async function saveEmbeddingConfiguration(payload: EmbeddingConfigurationRequest) {
  return requestJson<AiConfiguration>('/api/ai/configuration/embedding', {
    method: 'PUT',
    body: payload,
  })
}

export async function scoreAiResume(payload: AiResumeScoreRequest) {
  return requestJson<AiResumeScoreResponse>('/api/ai/resume-score', {
    method: 'POST',
    body: payload,
  })
}

export async function rewriteAiResumeBullet(payload: AiBulletRewriteRequest) {
  return requestJson<AiBulletRewriteResponse>('/api/ai/resume-bullet-rewrite', {
    method: 'POST',
    body: payload,
  })
}

export async function translateAiResume(resumeId: string, payload: AiResumeTranslationRequest) {
  return requestJson<AiResumeTranslationResponse>(
    '/api/ai/resumes/' + encodeURIComponent(resumeId) + '/translate',
    {
      method: 'POST',
      body: payload,
    },
  )
}

export async function generateAiCoverLetter(resumeId: string, payload: AiCoverLetterGenerateRequest) {
  return requestJson<AiCoverLetter>(
    '/api/ai/resumes/' + encodeURIComponent(resumeId) + '/cover-letters',
    {
      method: 'POST',
      body: payload,
    },
  )
}

export async function listAiCoverLetters(resumeId: string) {
  return requestJson<AiCoverLetter[]>('/api/ai/resumes/' + encodeURIComponent(resumeId) + '/cover-letters')
}

export async function getAiCoverLetter(resumeId: string, coverLetterId: string) {
  return requestJson<AiCoverLetter>(
    '/api/ai/resumes/' + encodeURIComponent(resumeId)
    + '/cover-letters/' + encodeURIComponent(coverLetterId),
  )
}

export async function updateAiCoverLetter(resumeId: string, coverLetterId: string, payload: AiCoverLetterUpdateRequest) {
  return requestJson<AiCoverLetter>(
    '/api/ai/resumes/' + encodeURIComponent(resumeId)
    + '/cover-letters/' + encodeURIComponent(coverLetterId),
    {
      method: 'PUT',
      body: payload,
    },
  )
}

export async function deleteAiCoverLetter(resumeId: string, coverLetterId: string) {
  return requestJson<void>(
    '/api/ai/resumes/' + encodeURIComponent(resumeId)
    + '/cover-letters/' + encodeURIComponent(coverLetterId),
    { method: 'DELETE' },
  )
}

export async function getPersistedAiResumeScore(resumeId: string) {
  return requestJson<PersistedAiResumeScoreResponse | null>('/api/ai/resumes/' + encodeURIComponent(resumeId) + '/score')
}

export function listAiChatConversations(resumeId: string) {
  return requestJson<AiChatConversation[]>('/api/ai/resumes/' + encodeURIComponent(resumeId) + '/chat/conversations')
}

export function listAiChatMessages(resumeId: string, conversationId: string) {
  return requestJson<AiChatMessage[]>(
    '/api/ai/resumes/' + encodeURIComponent(resumeId)
    + '/chat/conversations/' + encodeURIComponent(conversationId)
    + '/messages',
  )
}

export function deleteAiChatConversation(resumeId: string, conversationId: string) {
  return requestJson<void>(
    '/api/ai/resumes/' + encodeURIComponent(resumeId)
    + '/chat/conversations/' + encodeURIComponent(conversationId),
    { method: 'DELETE' },
  )
}

export function updateAiChatSuggestionStatus(
  resumeId: string,
  conversationId: string,
  suggestionId: string,
  status: AiResumeSuggestionStatus,
) {
  return requestJson<void>(
    '/api/ai/resumes/' + encodeURIComponent(resumeId)
    + '/chat/conversations/' + encodeURIComponent(conversationId)
    + '/suggestions/' + encodeURIComponent(suggestionId),
    {
      method: 'PUT',
      body: { status },
    },
  )
}

export function streamAiChat(payload: AiChatRequest, onEvent: (event: AiChatEvent) => void) {
  return streamEvents<AiChatEvent>('/api/ai/chat/stream', payload, onEvent)
}

export function completeAiChat(payload: AiChatRequest) {
  return requestJson<AiChatCompletionResponse>('/api/ai/chat', {
    method: 'POST',
    body: payload,
  })
}

export async function getAiVendors() {
  return requestJson<VendorMetadata[]>('/api/ai/vendors')
}

export async function listAiModels(payload: ListModelsRequest) {
  return requestJson<ListModelsResponse>('/api/ai/models', {
    method: 'POST',
    body: payload,
  })
}

async function requestJson<T>(path: string, options: Omit<RequestInit, 'body'> & { body?: unknown } = {}) {
  const response = await fetch(`${API_BASE_URL}${path}`, {
    ...options,
    headers: buildHeaders(options.headers),
    body: options.body == null ? undefined : JSON.stringify(options.body),
  })
  const payload = (await response.json()) as ApiEnvelope<T>

  if (!response.ok || !payload.success) {
    if (response.status === 401) {
      clearAccessToken()
    }
    throw new Error(payload.message || 'AI request failed')
  }

  return payload.data
}

function buildHeaders(headers?: HeadersInit) {
  const next = new Headers(headers)
  next.set('Content-Type', 'application/json')
  next.set('Accept-Language', i18n.language)
  const token = getAccessToken()
  if (token) {
    next.set('X-Access-Token', token)
  }
  return next
}
