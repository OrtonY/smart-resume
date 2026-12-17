import { Button, Empty, Input, Select, Space, Tag, Typography } from 'antd'
import { useMemo, useState } from 'react'
import { useTranslation } from 'react-i18next'
import { searchKnowledgeBases } from '../api/knowledgeApi'
import { KNOWLEDGE_SEARCH_SNIPPET_LENGTH, KNOWLEDGE_SEARCH_TOP_K } from '../constants'
import type { KnowledgeBase, KnowledgeSearchHit } from '../types'
import { formatHitLocation, isKnowledgeSearchable } from '../utils'

const { Text } = Typography

export function KnowledgeSearchPanel({ bases, loading = false }: { bases: KnowledgeBase[]; loading?: boolean }) {
  const { t } = useTranslation('knowledge')
  const searchable = useMemo(() => bases.filter(isKnowledgeSearchable), [bases])
  const searchableIds = useMemo(() => searchable.map((base) => base.id), [searchable])
  const [selectedIds, setSelectedIds] = useState<string[] | null>(null)
  const [query, setQuery] = useState('')
  const [searching, setSearching] = useState(false)
  const [searched, setSearched] = useState(false)
  const [hits, setHits] = useState<KnowledgeSearchHit[]>([])
  const [expandedKeys, setExpandedKeys] = useState<Record<string, boolean>>({})
  const [errorMessage, setErrorMessage] = useState<string | null>(null)

  const effectiveSelectedIds = useMemo(() => {
    if (selectedIds === null) {
      return searchableIds
    }
    return selectedIds.filter((id) => searchableIds.includes(id))
  }, [searchableIds, selectedIds])

  async function handleSearch() {
    const trimmed = query.trim()
    if (effectiveSelectedIds.length === 0) {
      setErrorMessage(t('search.kbRequired'))
      return
    }
    if (!trimmed) {
      setErrorMessage(t('search.queryRequired'))
      return
    }
    setErrorMessage(null)
    setSearching(true)
    try {
      const response = await searchKnowledgeBases({
        knowledgeBaseIds: effectiveSelectedIds,
        query: trimmed,
        topK: KNOWLEDGE_SEARCH_TOP_K,
      })
      setHits(response.hits ?? [])
      setSearched(true)
      setExpandedKeys({})
    } catch (error) {
      setErrorMessage(error instanceof Error ? error.message : t('search.failed'))
    } finally {
      setSearching(false)
    }
  }

  return (
    <div className="knowledge-search">
      <Text type="secondary" className="knowledge-search__desc">{t('search.description')}</Text>

      {searchable.length === 0 ? (
        <Text type="secondary">{loading ? t('common:actions.loading') : t('search.empty')}</Text>
      ) : (
        <>
          <div className="knowledge-search__controls">
            <Select
              mode="multiple"
              allowClear
              maxTagCount="responsive"
              value={effectiveSelectedIds}
              onChange={(value: string[]) => {
                setSelectedIds(value)
                setErrorMessage(null)
              }}
              options={searchable.map((base) => ({ value: base.id, label: base.name }))}
              placeholder={t('search.kbPlaceholder')}
              aria-label={t('search.kbLabel')}
            />
            <Input.Search
              allowClear
              value={query}
              onChange={(event) => {
                setQuery(event.target.value)
                setErrorMessage(null)
              }}
              onSearch={() => void handleSearch()}
              placeholder={t('search.queryPlaceholder')}
              enterButton={t('search.submit')}
              loading={searching}
              aria-label={t('search.queryPlaceholder')}
            />
          </div>

          {errorMessage ? (
            <Text type="danger" className="knowledge-search__error" role="alert">{errorMessage}</Text>
          ) : null}

          {searched ? (
            <div className="knowledge-search__results">
              <Text strong>{t('search.resultsTitle', { count: hits.length })}</Text>
              {hits.length === 0 ? (
                <Empty image={Empty.PRESENTED_IMAGE_SIMPLE} description={t('search.noResults')} />
              ) : (
                <ul className="knowledge-search-results">
                  {hits.map((hit, index) => {
                    const hitKey = `${hit.kbId}-${hit.path ?? ''}-${hit.title}-${index}`
                    const location = formatHitLocation(hit)
                    const expanded = Boolean(expandedKeys[hitKey])
                    const clipped = hit.content.length > KNOWLEDGE_SEARCH_SNIPPET_LENGTH
                    const content = expanded || !clipped
                      ? hit.content
                      : `${hit.content.slice(0, KNOWLEDGE_SEARCH_SNIPPET_LENGTH)}...`
                    const score = typeof hit.score === 'number' ? hit.score.toFixed(3) : '-'
                    return (
                      <li className="knowledge-search-hit" key={hitKey}>
                        <div className="knowledge-search-hit__head">
                          <Space size={6} wrap>
                            <Tag color={hit.sourceType === 'CODE' ? 'purple' : 'blue'}>
                              {t(`type.${hit.sourceType}`)}
                            </Tag>
                            <Tag>{hit.kbName}</Tag>
                            <Text strong className="knowledge-search-hit__title">{hit.title}</Text>
                          </Space>
                          <Text type="secondary" className="knowledge-search-hit__score">
                            {t('search.score', { score })}
                          </Text>
                        </div>
                        {location ? (
                          <Text type="secondary" className="knowledge-search-hit__location">{location}</Text>
                        ) : null}
                        <div className="knowledge-search-hit__content">{content}</div>
                        {clipped ? (
                          <Button
                            type="link"
                            size="small"
                            className="knowledge-search-hit__toggle"
                            onClick={() => setExpandedKeys((current) => ({
                              ...current,
                              [hitKey]: !current[hitKey],
                            }))}
                          >
                            {expanded ? t('search.collapseContent') : t('search.expandContent')}
                          </Button>
                        ) : null}
                      </li>
                    )
                  })}
                </ul>
              )}
            </div>
          ) : null}
        </>
      )}
    </div>
  )
}
