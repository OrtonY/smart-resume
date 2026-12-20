import { getAccessToken } from '../../../lib/auth/tokenStorage'
import i18n from '../../../i18n'
import { downloadBlob, createExportFilename } from './fileDownload'
import { fetchServerExport } from './serverFileExport'

export async function exportResumeServerPdf(resumeId: string, title: string) {
  downloadBlob(await fetchResumePdf(resumeId), createExportFilename(title, 'pdf'))
}

export async function fetchResumePdf(resumeId: string) {
  const headers: Record<string, string> = {
    'Accept-Language': i18n.language,
    'X-Resume-Language': i18n.language,
  }
  const token = getAccessToken()
  if (token) {
    headers['X-Access-Token'] = token
  }
  return fetchServerExport(`/api/resumes/${resumeId}/exports/pdf`, headers)
}

export async function exportSharePdf(shareCode: string, title: string, shareToken?: string) {
  downloadBlob(await fetchSharePdf(shareCode, shareToken), createExportFilename(title, 'pdf'))
}

export async function fetchSharePdf(shareCode: string, shareToken?: string) {
  const headers: Record<string, string> = {
    'Accept-Language': i18n.language,
    'X-Resume-Language': i18n.language,
  }
  if (shareToken) {
    headers['X-Share-Token'] = shareToken
  }
  return fetchServerExport(`/api/public/shares/${shareCode}/export/pdf`, headers)
}
