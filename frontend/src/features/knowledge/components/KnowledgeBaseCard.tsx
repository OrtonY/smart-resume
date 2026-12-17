import { DeleteOutlined, EyeOutlined, ReloadOutlined, UploadOutlined } from '@ant-design/icons'
import { Alert, Button, Card, Popconfirm, Progress, Space, Tag, Tooltip, Typography } from 'antd'
import { useTranslation } from 'react-i18next'
import type { KnowledgeBase } from '../types'
import {
  KNOWLEDGE_INDEX_MODE_COLORS,
  KNOWLEDGE_JOB_STATUS_COLORS,
  KNOWLEDGE_STATUS_COLORS,
  formatDateTime,
  getIndexModeHintKey,
  isKnowledgeProcessing,
} from '../utils'

const { Text } = Typography

interface KnowledgeBaseCardProps {
  base: KnowledgeBase
  deleting: boolean
  reindexing: boolean
  onViewDetail: (base: KnowledgeBase) => void
  onUpload: (base: KnowledgeBase) => void
  onReindex: (base: KnowledgeBase) => void
  onDelete: (base: KnowledgeBase) => void
}

export function KnowledgeStatsGrid({ base }: { base: KnowledgeBase }) {
  const { t } = useTranslation('knowledge')
  const items = [
    { key: 'documents', label: t('card.statsDocuments'), value: base.stats.documentCount },
    { key: 'files', label: t('card.statsFiles'), value: base.stats.fileCount },
    { key: 'chunks', label: t('card.statsChunks'), value: base.stats.chunkCount },
    { key: 'embedded', label: t('card.statsEmbedded'), value: base.stats.embeddedChunkCount },
  ]

  return (
    <div className="knowledge-card__stats">
      {items.map((item) => (
        <div className="knowledge-stat" key={item.key}>
          <span className="knowledge-stat__value">{item.value}</span>
          <span className="knowledge-stat__label">{item.label}</span>
        </div>
      ))}
    </div>
  )
}

export function KnowledgeBaseCard({
  base,
  deleting,
  reindexing,
  onViewDetail,
  onUpload,
  onReindex,
  onDelete,
}: KnowledgeBaseCardProps) {
  const { t } = useTranslation('knowledge')
  const processing = isKnowledgeProcessing(base)
  const job = base.latestJob
  const progress = job ? Math.max(0, Math.min(100, Math.round(job.progress))) : 0
  const processingHint = processing ? t('card.processingDisabled') : undefined

  return (
    <Card className="glass-card knowledge-card" bordered={false}>
      <div className="knowledge-card__heading">
        <strong className="knowledge-card__name">{base.name}</strong>
        <Space size={6} wrap>
          <Tag color={base.type === 'CODE' ? 'purple' : 'blue'}>{t(`type.${base.type}`)}</Tag>
          <Tag color={KNOWLEDGE_STATUS_COLORS[base.status]}>{t(`status.${base.status}`)}</Tag>
        </Space>
      </div>

      {base.description ? (
        <Text type="secondary" className="knowledge-card__description">{base.description}</Text>
      ) : null}

      <div className="knowledge-card__meta">
        <div className="knowledge-card__meta-item">
          <Text type="secondary">{t('card.indexModeLabel')}</Text>
          <Tooltip title={t(getIndexModeHintKey(base.indexMode))}>
            <Tag color={KNOWLEDGE_INDEX_MODE_COLORS[base.indexMode]}>{t(`indexMode.${base.indexMode}`)}</Tag>
          </Tooltip>
        </div>
        <div className="knowledge-card__meta-item">
          <Text type="secondary">{t('card.embeddingModel')}</Text>
          <Text className="knowledge-card__embedding" ellipsis={{ tooltip: base.embeddingModel ?? undefined }}>
            {base.embeddingModel || t('card.embeddingModelNone')}
            {base.embeddingModel && base.embeddingDim
              ? ` · ${t('card.embeddingDims', { dimensions: base.embeddingDim })}`
              : ''}
          </Text>
        </div>
      </div>

      <KnowledgeStatsGrid base={base} />

      <div className="knowledge-card__job">
        {job ? (
          <>
            <div className="knowledge-card__job-head">
              <Text strong>{t('card.job')}</Text>
              <Space size={6} wrap>
                <Tag>{t(`jobType.${job.jobType}`)}</Tag>
                <Tag color={KNOWLEDGE_JOB_STATUS_COLORS[job.status]}>{t(`jobStatus.${job.status}`)}</Tag>
              </Space>
            </div>
            <Progress
              percent={progress}
              size="small"
              status={job.status === 'FAILED' ? 'exception' : job.status === 'SUCCESS' ? 'success' : 'active'}
            />
            <div className="knowledge-card__job-meta">
              <Text type="secondary">{t('card.jobProgress', { percent: progress })}</Text>
              <Text type="secondary">
                {t('card.jobFiles', { processed: job.processedFiles, total: job.totalFiles })}
              </Text>
            </div>
            {job.message ? (
              <Text type="secondary" className="knowledge-card__message">{job.message}</Text>
            ) : null}
          </>
        ) : (
          <Text type="secondary" className="knowledge-card__message">{t('card.noJob')}</Text>
        )}
      </div>

      {base.errorMessage ? (
        <Alert
          type="error"
          showIcon
          message={t('card.error')}
          description={<span className="knowledge-card__message">{base.errorMessage}</span>}
        />
      ) : null}

      <div className="knowledge-card__footer">
        <Text type="secondary" className="knowledge-card__updated">
          {t('card.updatedAt', { time: formatDateTime(base.updatedAt) })}
        </Text>
        <Space size={4} wrap className="knowledge-card__actions">
          <Button size="small" icon={<EyeOutlined />} onClick={() => onViewDetail(base)}>
            {t('card.viewDetail')}
          </Button>
          <Tooltip title={processingHint}>
            <span>
              <Button size="small" icon={<UploadOutlined />} disabled={processing} onClick={() => onUpload(base)}>
                {t('common:actions.upload')}
              </Button>
            </span>
          </Tooltip>
          <Popconfirm
            title={t('card.reindexConfirmTitle')}
            description={t('card.reindexConfirmDescription')}
            okText={t('card.reindexConfirmOk')}
            cancelText={t('common:actions.cancel')}
            onConfirm={() => onReindex(base)}
            disabled={processing || base.status === 'EMPTY'}
          >
            <Button
              size="small"
              icon={<ReloadOutlined />}
              loading={reindexing}
              disabled={processing || base.status === 'EMPTY'}
            >
              {t('card.reindex')}
            </Button>
          </Popconfirm>
          <Popconfirm
            title={t('card.deleteConfirmTitle', { name: base.name })}
            description={t('card.deleteConfirmDescription')}
            okText={t('card.deleteConfirmOk')}
            cancelText={t('common:actions.cancel')}
            okButtonProps={{ danger: true }}
            onConfirm={() => onDelete(base)}
          >
            <Button size="small" danger icon={<DeleteOutlined />} loading={deleting}>
              {t('card.delete')}
            </Button>
          </Popconfirm>
        </Space>
      </div>
    </Card>
  )
}
