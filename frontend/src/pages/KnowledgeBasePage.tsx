import { ArrowLeftOutlined, PlusOutlined, ReloadOutlined, SearchOutlined } from '@ant-design/icons'
import { Alert, App, Button, Empty, Spin, Tag, Typography } from 'antd'
import { useCallback, useEffect, useMemo, useRef, useState } from 'react'
import { useTranslation } from 'react-i18next'
import { Link } from 'react-router-dom'
import { KnowledgeBaseCard } from '../features/knowledge/components/KnowledgeBaseCard'
import { KnowledgeBaseDetailModal } from '../features/knowledge/components/KnowledgeBaseDetailModal'
import { KnowledgeCreateModal } from '../features/knowledge/components/KnowledgeCreateModal'
import { KnowledgeSearchModal } from '../features/knowledge/components/KnowledgeSearchModal'
import { KnowledgeUploadModal } from '../features/knowledge/components/KnowledgeUploadModal'
import {
  deleteKnowledgeBase,
  getKnowledgeBase,
  listKnowledgeBases,
  reindexKnowledgeBase,
} from '../features/knowledge/api/knowledgeApi'
import { KNOWLEDGE_POLL_INTERVAL_MS } from '../features/knowledge/constants'
import type { KnowledgeBase } from '../features/knowledge/types'
import { isKnowledgeProcessing } from '../features/knowledge/utils'

const { Text } = Typography

export function KnowledgeBasePage() {
  const { t } = useTranslation('knowledge')
  const { message } = App.useApp()
  const [bases, setBases] = useState<KnowledgeBase[]>([])
  const [loading, setLoading] = useState(true)
  const [loadError, setLoadError] = useState<string | null>(null)
  const [createOpen, setCreateOpen] = useState(false)
  const [searchOpen, setSearchOpen] = useState(false)
  const [uploadTarget, setUploadTarget] = useState<KnowledgeBase | null>(null)
  const [detail, setDetail] = useState<KnowledgeBase | null>(null)
  const [detailLoading, setDetailLoading] = useState(false)
  const [deletingId, setDeletingId] = useState<string | null>(null)
  const [reindexingId, setReindexingId] = useState<string | null>(null)
  const detailRequestRef = useRef(0)
  const detailIdRef = useRef<string | null>(null)
  const reindexWatchRef = useRef<Map<string, string>>(new Map())

  const notifyReindexCompletion = useCallback((items: KnowledgeBase[]) => {
    const watched = reindexWatchRef.current
    if (watched.size === 0) {
      return
    }
    items.forEach((item) => {
      const jobId = watched.get(item.id)
      if (!jobId) {
        return
      }
      const job = item.latestJob
      if (!job || job.id !== jobId) {
        return
      }
      if (job.status === 'SUCCESS') {
        watched.delete(item.id)
        void message.success(t('card.buildComplete'))
      } else if (job.status === 'FAILED') {
        watched.delete(item.id)
        void message.error(t('card.buildFailed'))
      }
    })
  }, [message, t])

  const loadBases = useCallback(async (silent = false) => {
    if (!silent) {
      setLoading(true)
    }
    try {
      const items = await listKnowledgeBases()
      setBases(items)
      notifyReindexCompletion(items)
      setLoadError(null)
    } catch (error) {
      const errorMessage = error instanceof Error ? error.message : t('page.loadFailed')
      if (silent) {
        console.warn('Failed to refresh knowledge bases', error)
      } else {
        setLoadError(errorMessage)
        void message.error(errorMessage)
      }
    } finally {
      if (!silent) {
        setLoading(false)
      }
    }
  }, [message, notifyReindexCompletion, t])

  useEffect(() => {
    const timer = window.setTimeout(() => {
      void loadBases()
    }, 0)
    return () => window.clearTimeout(timer)
  }, [loadBases])

  useEffect(() => {
    detailIdRef.current = detail?.id ?? null
  }, [detail])

  const processingKey = useMemo(
    () => bases.filter(isKnowledgeProcessing).map((base) => base.id).sort().join(','),
    [bases],
  )

  useEffect(() => {
    if (!processingKey) {
      return
    }
    let cancelled = false

    const poll = async () => {
      try {
        const activeDetailId = detailIdRef.current
        const [items, detailItem] = await Promise.all([
          listKnowledgeBases(),
          activeDetailId
            ? getKnowledgeBase(activeDetailId).catch(() => null)
            : Promise.resolve(null),
        ])
        if (cancelled) {
          return
        }
        setBases(items)
        notifyReindexCompletion(items)
        if (detailItem && detailIdRef.current === detailItem.id) {
          setDetail(detailItem)
        }
      } catch (error) {
        if (!cancelled) {
          console.warn('Knowledge base polling failed', error)
        }
      }
    }

    const timer = window.setInterval(() => {
      void poll()
    }, KNOWLEDGE_POLL_INTERVAL_MS)

    return () => {
      cancelled = true
      window.clearInterval(timer)
    }
  }, [notifyReindexCompletion, processingKey])

  const openDetail = useCallback(async (base: KnowledgeBase) => {
    const requestId = detailRequestRef.current + 1
    detailRequestRef.current = requestId
    setDetail(base)
    setDetailLoading(true)
    try {
      const fresh = await getKnowledgeBase(base.id)
      if (detailRequestRef.current === requestId) {
        setDetail(fresh)
      }
    } catch (error) {
      if (detailRequestRef.current === requestId) {
        void message.error(error instanceof Error ? error.message : t('detail.loadFailed'))
      }
    } finally {
      if (detailRequestRef.current === requestId) {
        setDetailLoading(false)
      }
    }
  }, [message, t])

  const closeDetail = useCallback(() => {
    detailRequestRef.current += 1
    setDetail(null)
    setDetailLoading(false)
  }, [])

  const refreshOpenDetail = useCallback(async (id: string) => {
    const requestId = detailRequestRef.current
    try {
      const fresh = await getKnowledgeBase(id)
      if (detailRequestRef.current === requestId) {
        setDetail(fresh)
      }
    } catch (error) {
      console.warn('Failed to refresh knowledge base detail', error)
    }
  }, [])

  const handleCreated = useCallback((created: KnowledgeBase) => {
    setBases((current) => [created, ...current.filter((item) => item.id !== created.id)])
    void loadBases(true)
  }, [loadBases])

  const handleUploaded = useCallback((base: KnowledgeBase) => {
    setUploadTarget(null)
    void loadBases(true)
    if (detail && detail.id === base.id) {
      void refreshOpenDetail(base.id)
    }
  }, [detail, loadBases, refreshOpenDetail])

  const handleReindex = useCallback(async (base: KnowledgeBase) => {
    setReindexingId(base.id)
    try {
      const result = await reindexKnowledgeBase(base.id)
      reindexWatchRef.current.set(base.id, result.jobId)
      void message.success(t('card.reindexSuccess'))
      await loadBases(true)
      if (detail && detail.id === base.id) {
        void refreshOpenDetail(base.id)
      }
    } catch (error) {
      void message.error(error instanceof Error ? error.message : t('card.reindexFailed'))
    } finally {
      setReindexingId(null)
    }
  }, [detail, loadBases, message, refreshOpenDetail, t])

  const handleDelete = useCallback(async (base: KnowledgeBase) => {
    setDeletingId(base.id)
    try {
      await deleteKnowledgeBase(base.id)
      void message.success(t('card.deleteSuccess'))
      setBases((current) => current.filter((item) => item.id !== base.id))
      setDetail((current) => (current?.id === base.id ? null : current))
      setUploadTarget((current) => (current?.id === base.id ? null : current))
      await loadBases(true)
    } catch (error) {
      void message.error(error instanceof Error ? error.message : t('card.deleteFailed'))
    } finally {
      setDeletingId(null)
    }
  }, [loadBases, message, t])

  return (
    <div className="workspace-layout">
      <div className="interview-center knowledge-page">
        <div className="workspace-hub__hero">
          <div className="workspace-hub__copy">
            <Tag color="blue">{t('page.tag')}</Tag>
            <h1>{t('page.title')}</h1>
            <p>{t('page.description')}</p>
          </div>

          <div className="workspace-hub__actions">
            <Link to="/app">
              <Button icon={<ArrowLeftOutlined />}>{t('page.backToHome')}</Button>
            </Link>
            <Button icon={<SearchOutlined />} onClick={() => setSearchOpen(true)}>
              {t('search.trigger')}
            </Button>
            <Button icon={<ReloadOutlined />} loading={loading} onClick={() => void loadBases()}>
              {t('common:actions.refresh')}
            </Button>
            <Button type="primary" icon={<PlusOutlined />} onClick={() => setCreateOpen(true)}>
              {t('page.create')}
            </Button>
          </div>
        </div>

        <div className="knowledge-page__list-head">
          <Text strong>{t('page.total', { count: bases.length })}</Text>
        </div>

        {loadError ? (
          <Alert
            type="error"
            showIcon
            message={t('page.loadFailed')}
            description={loadError}
            action={(
              <Button size="small" onClick={() => void loadBases()}>
                {t('common:actions.retry')}
              </Button>
            )}
          />
        ) : null}

        {loading && bases.length === 0 ? (
          <div className="workspace-loading-state"><Spin /></div>
        ) : bases.length === 0 ? (
          loadError ? null : (
            <Empty description={t('page.empty')}>
              <Button type="primary" icon={<PlusOutlined />} onClick={() => setCreateOpen(true)}>
                {t('page.create')}
              </Button>
            </Empty>
          )
        ) : (
          <div className="knowledge-card-grid">
            {bases.map((base) => (
              <KnowledgeBaseCard
                key={base.id}
                base={base}
                deleting={deletingId === base.id}
                reindexing={reindexingId === base.id}
                onViewDetail={(item) => void openDetail(item)}
                onUpload={setUploadTarget}
                onReindex={(item) => void handleReindex(item)}
                onDelete={(item) => void handleDelete(item)}
              />
            ))}
          </div>
        )}
      </div>

      <KnowledgeCreateModal
        open={createOpen}
        onClose={() => setCreateOpen(false)}
        onCreated={handleCreated}
      />

      <KnowledgeSearchModal
        open={searchOpen}
        bases={bases}
        loading={loading && bases.length === 0}
        onClose={() => setSearchOpen(false)}
      />

      {uploadTarget ? (
        <KnowledgeUploadModal
          open
          base={uploadTarget}
          onClose={() => setUploadTarget(null)}
          onUploaded={handleUploaded}
        />
      ) : null}

      {detail ? (
        <KnowledgeBaseDetailModal
          open
          detail={detail}
          loading={detailLoading}
          onClose={closeDetail}
        />
      ) : null}
    </div>
  )
}
