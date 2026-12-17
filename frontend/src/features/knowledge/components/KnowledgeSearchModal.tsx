import { useTranslation } from 'react-i18next'
import { ResponsiveModal } from '../../../components/shared/ResponsiveModal'
import { KNOWLEDGE_SEARCH_MODAL_WIDTH } from '../constants'
import type { KnowledgeBase } from '../types'
import { KnowledgeSearchPanel } from './KnowledgeSearchPanel'

interface KnowledgeSearchModalProps {
  open: boolean
  bases: KnowledgeBase[]
  loading?: boolean
  onClose: () => void
}

export function KnowledgeSearchModal({ open, bases, loading = false, onClose }: KnowledgeSearchModalProps) {
  const { t } = useTranslation('knowledge')

  return (
    <ResponsiveModal
      open={open}
      title={t('search.title')}
      onCancel={onClose}
      footer={null}
      width={KNOWLEDGE_SEARCH_MODAL_WIDTH}
      destroyOnHidden
      styles={{
        body: {
          padding: 20,
          display: 'flex',
          flexDirection: 'column',
          minHeight: 0,
          height: 'min(70vh, calc(100dvh - 200px))',
          overflow: 'hidden',
        },
      }}
    >
      <KnowledgeSearchPanel bases={bases} loading={loading} />
    </ResponsiveModal>
  )
}
