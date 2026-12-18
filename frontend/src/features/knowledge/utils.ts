import type {
  KnowledgeBase,
  KnowledgeDocumentStatus,
  KnowledgeIndexMode,
  KnowledgeJobStatus,
  KnowledgeSearchHit,
  KnowledgeStatus,
} from './types'

export const KNOWLEDGE_STATUS_COLORS: Record<KnowledgeStatus, string> = {
  EMPTY: 'default',
  PROCESSING: 'processing',
  READY: 'success',
  PARTIAL: 'warning',
  FAILED: 'error',
}

export const KNOWLEDGE_JOB_STATUS_COLORS: Record<KnowledgeJobStatus, string> = {
  PENDING: 'default',
  RUNNING: 'processing',
  SUCCESS: 'success',
  FAILED: 'error',
}

export const KNOWLEDGE_DOCUMENT_STATUS_COLORS: Record<KnowledgeDocumentStatus, string> = {
  PENDING: 'default',
  READY: 'success',
  PARTIAL: 'warning',
  FAILED: 'error',
}

export const KNOWLEDGE_INDEX_MODE_COLORS: Record<KnowledgeIndexMode, string> = {
  FULL: 'geekblue',
  LITE: 'cyan',
  LEXICAL_ONLY: 'default',
}

export function isKnowledgeProcessing(base: KnowledgeBase) {
  return (
    base.status === 'PROCESSING'
    || base.latestJob?.status === 'PENDING'
    || base.latestJob?.status === 'RUNNING'
  )
}

export function isKnowledgeSearchable(base: KnowledgeBase) {
  return base.status === 'READY' || base.status === 'PARTIAL'
}

export function hasActiveJob(base: KnowledgeBase) {
  return base.latestJob?.status === 'PENDING' || base.latestJob?.status === 'RUNNING'
}

export function formatBytes(bytes: number) {
  if (!Number.isFinite(bytes) || bytes <= 0) {
    return '0 B'
  }
  const units = ['B', 'KB', 'MB', 'GB']
  const exponent = Math.min(Math.floor(Math.log(bytes) / Math.log(1024)), units.length - 1)
  const value = bytes / 1024 ** exponent
  const digits = exponent === 0 || value >= 100 ? 0 : value >= 10 ? 1 : 2
  return `${value.toFixed(digits)} ${units[exponent]}`
}

export function formatDateTime(value?: string | null) {
  if (!value) {
    return '-'
  }
  const date = new Date(value)
  return Number.isNaN(date.getTime()) ? value : date.toLocaleString()
}

export function formatHitLocation(hit: KnowledgeSearchHit) {
  const parts: string[] = []
  if (hit.path) {
    if (typeof hit.startLine === 'number') {
      const end = typeof hit.endLine === 'number' && hit.endLine !== hit.startLine
        ? `-${hit.endLine}`
        : ''
      parts.push(`${hit.path}:${hit.startLine}${end}`)
    } else {
      parts.push(hit.path)
    }
  }
  if (hit.headingPath) {
    parts.push(hit.headingPath)
  }
  return parts.join(' · ')
}

export function getIndexModeHintKey(mode: KnowledgeIndexMode) {
  switch (mode) {
    case 'FULL':
      return 'indexModeHint.FULL'
    case 'LITE':
      return 'indexModeHint.LITE'
    default:
      return 'indexModeHint.LEXICAL_ONLY'
  }
}

export function getKnowledgeJobDisplayKey(status: KnowledgeJobStatus) {
  if (status === 'SUCCESS') {
    return 'jobDisplay.SUCCESS'
  }
  if (status === 'FAILED') {
    return 'jobDisplay.FAILED'
  }
  return 'jobDisplay.IN_PROGRESS'
}
