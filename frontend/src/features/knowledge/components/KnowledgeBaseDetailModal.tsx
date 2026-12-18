import { EyeOutlined } from '@ant-design/icons'
import { Alert, Button, Descriptions, Progress, Space, Spin, Tag, Typography, type DescriptionsProps } from 'antd'
import { useState } from 'react'
import { useTranslation } from 'react-i18next'
import { ResponsiveModal } from '../../../components/shared/ResponsiveModal'
import { KNOWLEDGE_DETAIL_MODAL_WIDTH } from '../constants'
import type { KnowledgeBase, KnowledgeDocument } from '../types'
import {
  KNOWLEDGE_DOCUMENT_STATUS_COLORS,
  KNOWLEDGE_INDEX_MODE_COLORS,
  KNOWLEDGE_JOB_STATUS_COLORS,
  KNOWLEDGE_STATUS_COLORS,
  formatBytes,
  formatDateTime,
  getIndexModeHintKey,
  getKnowledgeJobDisplayKey,
} from '../utils'
import { KnowledgeDocumentPreviewModal } from './KnowledgeDocumentPreviewModal'
import { KnowledgeFileBrowserModal } from './KnowledgeFileBrowserModal'
import { KnowledgeStatsGrid } from './KnowledgeBaseCard'

const { Text, Title } = Typography

interface KnowledgeBaseDetailModalProps {
  open: boolean
  detail: KnowledgeBase
  loading: boolean
  onClose: () => void
}

export function KnowledgeBaseDetailModal({ open, detail, loading, onClose }: KnowledgeBaseDetailModalProps) {
  const { t } = useTranslation('knowledge')
  const [fileBrowserState, setFileBrowserState] = useState<{ path: string | null } | null>(null)
  const [previewDocument, setPreviewDocument] = useState<KnowledgeDocument | null>(null)
  const job = detail.latestJob
  const progress = job ? Math.max(0, Math.min(100, Math.round(job.progress))) : 0
  const showJobFiles = Boolean(job && job.jobType !== 'REINDEX' && job.totalFiles > 0)

  const descriptionItems: DescriptionsProps['items'] = [
    {
      key: 'type',
      label: t('detail.typeLabel'),
      children: t(`type.${detail.type}`),
    },
    {
      key: 'indexMode',
      label: t('detail.indexModeLabel'),
      children: (
        <Space size={6} wrap>
          <Tag color={KNOWLEDGE_INDEX_MODE_COLORS[detail.indexMode]}>
            {t(`indexMode.${detail.indexMode}`)}
          </Tag>
          <Text type="secondary">{t(getIndexModeHintKey(detail.indexMode))}</Text>
        </Space>
      ),
    },
    {
      key: 'embedding',
      label: t('detail.embeddingLabel'),
      children: detail.embeddingModel
        ? (
          <span>
            {detail.embeddingModel}
            {detail.embeddingDim ? ` · ${t('card.embeddingDims', { dimensions: detail.embeddingDim })}` : ''}
          </span>
        )
        : t('detail.embeddingNone'),
    },
    {
      key: 'stats',
      label: t('detail.statsLabel'),
      children: <KnowledgeStatsGrid base={detail} />,
    },
    {
      key: 'createdAt',
      label: t('detail.createdAt'),
      children: formatDateTime(detail.createdAt),
    },
    {
      key: 'updatedAt',
      label: t('detail.updatedAt'),
      children: formatDateTime(detail.updatedAt),
    },
    {
      key: 'latestJob',
      label: t('detail.latestJobLabel'),
      children: job ? (
        <div className="knowledge-detail__job">
          <Tag color={KNOWLEDGE_JOB_STATUS_COLORS[job.status]}>{t(getKnowledgeJobDisplayKey(job.status))}</Tag>
          <Progress
            percent={progress}
            size="small"
            status={job.status === 'FAILED' ? 'exception' : job.status === 'SUCCESS' ? 'success' : 'active'}
          />
          <Text type="secondary">{t('card.jobProgress', { percent: progress })}</Text>
          {showJobFiles && job ? (
            <Text type="secondary">
              {t('card.jobFiles', { processed: job.processedFiles, total: job.totalFiles })}
            </Text>
          ) : null}
          {job.status === 'FAILED' ? (
            <Text className="knowledge-card__message">{t('card.jobFailedHint')}</Text>
          ) : null}
        </div>
      ) : (
        <Text type="secondary">{t('detail.noJob')}</Text>
      ),
    },
  ]

  return (
    <ResponsiveModal
      open={open}
      title={t('detail.title')}
      onCancel={onClose}
      footer={null}
      width={KNOWLEDGE_DETAIL_MODAL_WIDTH}
      destroyOnHidden
      mobileHeight="100dvh"
      styles={{ body: { maxHeight: '72vh', overflowY: 'auto' } }}
    >
      <Spin spinning={loading}>
        <div className="knowledge-detail">
          <div className="knowledge-detail__heading">
            <Title level={4} style={{ margin: 0 }}>{detail.name}</Title>
            <Space size={6} wrap>
              <Tag color={detail.type === 'CODE' ? 'purple' : 'blue'}>{t(`type.${detail.type}`)}</Tag>
              <Tag color={KNOWLEDGE_STATUS_COLORS[detail.status]}>{t(`status.${detail.status}`)}</Tag>
            </Space>
          </div>
          <Text type="secondary">{detail.description || t('detail.noDescription')}</Text>

          {detail.errorMessage ? (
            <Alert type="error" showIcon message={t('detail.errorLabel')} description={detail.errorMessage} />
          ) : null}

          <Descriptions
            bordered
            size="small"
            column={1}
            className="knowledge-detail__descriptions"
            items={descriptionItems}
          />

          {detail.type === 'CODE' ? (
            <>
              <div className="knowledge-detail__section-head">
                <Title level={5} style={{ margin: '4px 0 0' }}>
                  {t('detail.filesTitle', { count: detail.files.length })}
                </Title>
                {detail.files.length > 0 ? (
                  <Button
                    size="small"
                    icon={<EyeOutlined />}
                    onClick={() => setFileBrowserState({ path: detail.files[0].path })}
                  >
                    {t('detail.browseFiles')}
                  </Button>
                ) : null}
              </div>
              {detail.files.length === 0 ? (
                <Text type="secondary">{t('detail.filesEmpty')}</Text>
              ) : (
                <ul className="knowledge-file-list">
                  {detail.files.map((file) => (
                    <li className="knowledge-file-item" key={file.path}>
                      <div className="knowledge-file-item__head">
                        <span className="knowledge-file-item__path">{file.path}</span>
                        <Button
                          type="link"
                          size="small"
                          icon={<EyeOutlined />}
                          className="knowledge-file-item__view"
                          onClick={() => setFileBrowserState({ path: file.path })}
                        >
                          {t('detail.viewFile')}
                        </Button>
                      </div>
                      <div className="knowledge-file-item__meta">
                        <Tag>{file.language || '-'}</Tag>
                        <span>{formatBytes(file.sizeBytes)}</span>
                        <span>{t('detail.fileLinesValue', { count: file.lineCount })}</span>
                        {file.indexed
                          ? <Tag color="success">{t('detail.fileIndexed')}</Tag>
                          : <Tag>{t('detail.fileNotIndexed')}</Tag>}
                      </div>
                    </li>
                  ))}
                </ul>
              )}
            </>
          ) : null}

          {detail.type === 'DOCUMENT' ? (
            <>
              <Title level={5} style={{ margin: '4px 0 0' }}>
                {t('detail.documentsTitle', { count: detail.documents.length })}
              </Title>
              {detail.documents.length === 0 ? (
                <Text type="secondary">{t('detail.documentsEmpty')}</Text>
              ) : (
                <ul className="knowledge-document-list">
                  {detail.documents.map((document) => (
                    <li className="knowledge-document-item" key={document.id}>
                      <div className="knowledge-document-item__head">
                        <span className="knowledge-document-item__name">{document.filename}</span>
                        <Space size={4} wrap>
                          <Tag color={KNOWLEDGE_DOCUMENT_STATUS_COLORS[document.status]}>
                            {t(`documentStatus.${document.status}`)}
                          </Tag>
                          <Button
                            type="link"
                            size="small"
                            icon={<EyeOutlined />}
                            onClick={() => setPreviewDocument(document)}
                          >
                            {t('detail.viewFile')}
                          </Button>
                        </Space>
                      </div>
                      {document.errorMessage ? (
                        <Text type="danger" className="knowledge-document-item__error">{document.errorMessage}</Text>
                      ) : null}
                    </li>
                  ))}
                </ul>
              )}
            </>
          ) : null}
        </div>
      </Spin>

      {fileBrowserState ? (
        <KnowledgeFileBrowserModal
          open
          base={detail}
          initialPath={fileBrowserState.path}
          onClose={() => setFileBrowserState(null)}
        />
      ) : null}

      {previewDocument ? (
        <KnowledgeDocumentPreviewModal
          open
          baseId={detail.id}
          document={previewDocument}
          onClose={() => setPreviewDocument(null)}
        />
      ) : null}
    </ResponsiveModal>
  )
}
