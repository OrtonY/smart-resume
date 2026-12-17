import { request } from '../../../lib/http/apiClient'
import type {
  KnowledgeBase,
  KnowledgeBaseCreateRequest,
  KnowledgeDocumentContent,
  KnowledgeFileContent,
  KnowledgeJob,
  KnowledgeSearchRequest,
  KnowledgeSearchResponse,
  KnowledgeUploadResponse,
} from '../types'

export function listKnowledgeBases() {
  return request<KnowledgeBase[]>('/api/knowledge-bases')
}

export function getKnowledgeBase(id: string) {
  return request<KnowledgeBase>(`/api/knowledge-bases/${encodeURIComponent(id)}`)
}

export function createKnowledgeBase(payload: KnowledgeBaseCreateRequest) {
  return request<KnowledgeBase>('/api/knowledge-bases', {
    method: 'POST',
    body: payload,
  })
}

export function deleteKnowledgeBase(id: string) {
  return request<null>(`/api/knowledge-bases/${encodeURIComponent(id)}`, {
    method: 'DELETE',
  })
}

export function uploadKnowledgeDocuments(id: string, files: File[]) {
  const formData = new FormData()
  files.forEach((file) => {
    formData.append('files', file)
  })
  return request<KnowledgeUploadResponse>(
    `/api/knowledge-bases/${encodeURIComponent(id)}/documents`,
    {
      method: 'POST',
      body: formData,
      formData: true,
    },
  )
}

export function uploadKnowledgeRepository(id: string, file: File) {
  const formData = new FormData()
  formData.append('file', file)
  return request<KnowledgeUploadResponse>(
    `/api/knowledge-bases/${encodeURIComponent(id)}/repository`,
    {
      method: 'POST',
      body: formData,
      formData: true,
    },
  )
}

export function reindexKnowledgeBase(id: string) {
  return request<KnowledgeUploadResponse>(
    `/api/knowledge-bases/${encodeURIComponent(id)}/reindex`,
    { method: 'POST' },
  )
}

export function getKnowledgeJob(id: string, jobId: string) {
  return request<KnowledgeJob>(
    `/api/knowledge-bases/${encodeURIComponent(id)}/jobs/${encodeURIComponent(jobId)}`,
  )
}

export function searchKnowledgeBases(payload: KnowledgeSearchRequest) {
  return request<KnowledgeSearchResponse>('/api/knowledge-bases/search', {
    method: 'POST',
    body: payload,
  })
}

export function getKnowledgeFileContent(id: string, path: string) {
  return request<KnowledgeFileContent>(
    `/api/knowledge-bases/${encodeURIComponent(id)}/files/content?path=${encodeURIComponent(path)}`,
  )
}

export function getKnowledgeDocumentContent(id: string, documentId: string) {
  return request<KnowledgeDocumentContent>(
    `/api/knowledge-bases/${encodeURIComponent(id)}/documents/${encodeURIComponent(documentId)}/content`,
  )
}
