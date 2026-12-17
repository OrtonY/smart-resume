import { Alert, Empty, Spin, Tag, Typography } from 'antd'
import { useEffect, useRef, useState } from 'react'
import { useTranslation } from 'react-i18next'
import { ResponsiveModal } from '../../../components/shared/ResponsiveModal'
import { getKnowledgeDocumentContent } from '../api/knowledgeApi'
import { KNOWLEDGE_DOCUMENT_PREVIEW_MODAL_WIDTH } from '../constants'
import type { KnowledgeDocument, KnowledgeDocumentContent } from '../types'
import { KNOWLEDGE_DOCUMENT_STATUS_COLORS } from '../utils'

const { Text } = Typography

interface KnowledgeDocumentPreviewModalProps {
  open: boolean
  baseId: string
  document: KnowledgeDocument | null
  onClose: () => void
}

export function KnowledgeDocumentPreviewModal({
  open,
  baseId,
  document,
  onClose,
}: KnowledgeDocumentPreviewModalProps) {
  const { t } = useTranslation('knowledge')
  const [documentState, setDocumentState] = useState<{
    key: string
    content: KnowledgeDocumentContent | null
    error: string | null
  } | null>(null)
  const requestIdRef = useRef(0)
  const resultKey = document ? `${baseId}:${document.id}` : null
  const currentState = documentState && documentState.key === resultKey ? documentState : null
  const content = currentState?.content ?? null
  const error = currentState?.error ?? null
  const loading = Boolean(document) && !currentState
  const shownErrorMessage = content?.errorMessage ?? document?.errorMessage ?? null

  useEffect(() => {
    if (!open || !document) {
      return
    }
    requestIdRef.current += 1
    const requestId = requestIdRef.current
    const key = `${baseId}:${document.id}`
    getKnowledgeDocumentContent(baseId, document.id)
      .then((response) => {
        if (requestIdRef.current === requestId) {
          setDocumentState({ key, content: response, error: null })
        }
      })
      .catch((fetchError) => {
        if (requestIdRef.current === requestId) {
          setDocumentState({
            key,
            content: null,
            error: fetchError instanceof Error ? fetchError.message : t('fileViewer.documentLoadFailed'),
          })
        }
      })
  }, [baseId, document, open, t])

  return (
    <ResponsiveModal
      open={open}
      title={t('fileViewer.previewTitle', { name: document?.filename ?? '' })}
      onCancel={onClose}
      footer={null}
      width={KNOWLEDGE_DOCUMENT_PREVIEW_MODAL_WIDTH}
      destroyOnHidden
      styles={{
        body: {
          padding: 20,
          maxHeight: 'min(72vh, calc(100dvh - 200px))',
          overflowY: 'auto',
        },
      }}
    >
      <div className="knowledge-document-preview">
        {document ? (
          <div className="knowledge-document-preview__head">
            <Text strong className="knowledge-document-preview__filename">{document.filename}</Text>
            <Tag color={KNOWLEDGE_DOCUMENT_STATUS_COLORS[document.status]}>
              {t(`documentStatus.${document.status}`)}
            </Tag>
          </div>
        ) : null}

        {shownErrorMessage ? (
          <Alert type={document?.status === 'FAILED' ? 'error' : 'warning'} showIcon message={shownErrorMessage} />
        ) : null}

        <div className="knowledge-document-preview__body">
          {loading ? (
            <div className="knowledge-file-browser__state">
              <Spin />
              <Text type="secondary">{t('fileViewer.loadingDocument')}</Text>
            </div>
          ) : error ? (
            <Alert type="error" showIcon message={error} />
          ) : content && content.content ? (
            <pre className="knowledge-document-preview__content" aria-label={t('fileViewer.contentLabel')}>
              {content.content}
            </pre>
          ) : (
            <Empty
              image={Empty.PRESENTED_IMAGE_SIMPLE}
              description={t('fileViewer.documentEmpty')}
            />
          )}
        </div>
      </div>
    </ResponsiveModal>
  )
}
