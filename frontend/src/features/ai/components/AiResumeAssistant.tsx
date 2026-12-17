import { CloudDownloadOutlined, DeleteOutlined, HistoryOutlined, MessageOutlined, PlusOutlined, QuestionCircleOutlined, RobotOutlined, SettingOutlined } from '@ant-design/icons'
import { App, Button, Card, Collapse, Empty, Form, Input, InputNumber, List, Popconfirm, Popover, Select, Segmented, Space, Spin, Tag, Tooltip, Typography } from 'antd'
import { type UIEvent, useCallback, useEffect, useMemo, useRef, useState } from 'react'
import { useTranslation } from 'react-i18next'
import { ResponsiveModal } from '../../../components/shared/ResponsiveModal'
import {
  completeAiChat,
  deleteAiChatConversation,
  getAiConfiguration,
  getAiVendors,
  listAiChatConversations,
  listAiChatMessages,
  listAiModels,
  saveAiConfiguration,
  saveEmbeddingConfiguration,
  streamAiChat,
  updateAiChatSuggestionStatus,
} from '../api/aiApi'
import { listKnowledgeBases } from '../../knowledge/api/knowledgeApi'
import type { KnowledgeBase } from '../../knowledge/types'
import { MarkdownMessage } from '../../../lib/markdown/MarkdownMessage'
import { MarkdownComposer } from '../../../lib/markdown/MarkdownComposer'
import { useIsMobile } from '../../../lib/hooks/useIsMobile'
import type {
  AiChatConversation,
  AiChatMessage,
  AiChatSource,
  AiChatSourcesPayload,
  AiChatStyle,
  AiConfiguration,
  AiConfigurationRequest,
  AiKnowledgeMode,
  AiResumeSuggestion,
  AiResumeSuggestionStatus,
  AiResumeSuggestionPlan,
  EmbeddingConfigurationRequest,
  VendorMetadata,
} from '../types'
import type { ResumeDetail } from '../../resume/types'

const { Text } = Typography

type SuggestionStatus = AiResumeSuggestionStatus

type AiChatUiMessage = AiChatMessage & { id: string; sources?: AiChatSourcesPayload | null }

type AiConfigTab = 'chat' | 'embedding'

interface EmbeddingFormValues {
  vendor: string
  baseUrl?: string
  apiKey?: string
  modelName?: string
  dimensions?: number | null
}

const SECTION_LABEL_KEYS: Record<string, string> = {
  personalInfo: 'section.personalInfo',
  personalSummary: 'section.personalSummary',
  education: 'section.education',
  workExperience: 'section.workExperience',
  projectExperience: 'section.projectExperience',
  skills: 'section.skills',
  honors: 'section.honors',
  certificates: 'section.certificates',
}

function createClientMessageId() {
  if (typeof globalThis.crypto?.randomUUID === 'function') {
    return globalThis.crypto.randomUUID()
  }
  return `ai-msg-${Date.now()}-${Math.random().toString(36).slice(2, 10)}`
}

function parseSuggestionPlan(raw: string) {
  try {
    const plan = JSON.parse(raw) as AiResumeSuggestionPlan
    return Array.isArray(plan?.suggestions) ? plan.suggestions : []
  } catch (error) {
    console.warn('Failed to parse AI suggestion plan', error)
    return []
  }
}

function parseKnowledgeSources(raw: string): AiChatSourcesPayload | null {
  try {
    const parsed: unknown = JSON.parse(raw)
    if (typeof parsed !== 'object' || parsed === null) {
      return null
    }
    const record = parsed as { used?: unknown; sources?: unknown }
    if (typeof record.used !== 'boolean' || !Array.isArray(record.sources)) {
      return null
    }
    const sources: AiChatSource[] = []
    record.sources.forEach((item, index) => {
      if (typeof item !== 'object' || item === null) {
        return
      }
      const source = item as Partial<Record<keyof AiChatSource, unknown>>
      if (typeof source.title !== 'string') {
        return
      }
      sources.push({
        index: typeof source.index === 'number' ? source.index : index + 1,
        kbId: typeof source.kbId === 'string' ? source.kbId : '',
        kbName: typeof source.kbName === 'string' ? source.kbName : '',
        sourceType: source.sourceType === 'CODE' ? 'CODE' : 'DOCUMENT',
        title: source.title,
        location: typeof source.location === 'string' ? source.location : '',
        content: typeof source.content === 'string' ? source.content : '',
      })
    })
    return { used: record.used, sources }
  } catch (error) {
    console.warn('Failed to parse AI knowledge sources event', error)
    return null
  }
}

function normalizeSuggestionStatus(status?: string): SuggestionStatus {
  if (status === 'applied' || status === 'dismissed') {
    return status
  }
  return 'pending'
}

function buildSuggestionStatusMap(items: AiChatMessage[]) {
  const next: Record<string, SuggestionStatus> = {}
  items.forEach((item) => {
    item.suggestions?.forEach((suggestion) => {
      next[suggestion.id] = normalizeSuggestionStatus(suggestion.status)
    })
  })
  return next
}

function isStreamBootstrapError(error: unknown) {
  if (error instanceof DOMException && error.name === 'AbortError') {
    return false
  }

  const rawMessage = error instanceof Error ? error.message : String(error)
  const message = rawMessage.toLowerCase()
  return (
    message.includes('failed to fetch')
    || message.includes('fetch failed')
    || message.includes('networkerror')
    || message.includes('network request failed')
    || message.includes('load failed')
    || message.includes('stream request failed')
  )
}

function truncate(text: string, max: number) {
  if (!text) {
    return ''
  }
  return text.length > max ? `${text.slice(0, max)}...` : text
}

export function AiConfigurationButton() {
  const { t } = useTranslation('ai')
  const [open, setOpen] = useState(false)

  return (
    <>
      <Button icon={<SettingOutlined />} onClick={() => setOpen(true)}>
        {t('configuration.buttonLabel')}
      </Button>
      <AiConfigurationModal open={open} onClose={() => setOpen(false)} />
    </>
  )
}

interface AiResumeAssistantProps {
  draft: ResumeDetail
  onApplyPatch: (patch: AiResumeSuggestion) => void
}

export function AiResumeAssistant({ draft, onApplyPatch }: AiResumeAssistantProps) {
  const { t } = useTranslation('ai')
  const { message } = App.useApp()
  const isMobile = useIsMobile()
  const [open, setOpen] = useState(false)
  const [input, setInput] = useState('')
  const [conversations, setConversations] = useState<AiChatConversation[]>([])
  const [selectedConversationId, setSelectedConversationId] = useState<string | null>(null)
  const [pendingStyle, setPendingStyle] = useState<AiChatStyle>('NORMAL')
  const [messages, setMessages] = useState<AiChatUiMessage[]>([])
  const [suggestionStatus, setSuggestionStatus] = useState<Record<string, SuggestionStatus>>({})
  const [loadingConversations, setLoadingConversations] = useState(false)
  const [loadingMessages, setLoadingMessages] = useState(false)
  const [deletingConversationId, setDeletingConversationId] = useState<string | null>(null)
  const [streaming, setStreaming] = useState(false)
  const [activeTab, setActiveTab] = useState<'chat' | 'history'>('chat')
  const [knowledgeBases, setKnowledgeBases] = useState<KnowledgeBase[]>([])
  const [loadingKnowledgeBases, setLoadingKnowledgeBases] = useState(false)
  const [knowledgeLoadFailed, setKnowledgeLoadFailed] = useState(false)
  const [knowledgeReloadTick, setKnowledgeReloadTick] = useState(0)
  const [selectedKnowledgeBaseIds, setSelectedKnowledgeBaseIds] = useState<string[]>([])
  const [knowledgeMode, setKnowledgeMode] = useState<AiKnowledgeMode>('AUTO')
  const [position, setPosition] = useState({ x: window.innerWidth - 96, y: window.innerHeight - 112 })
  const dragState = useRef<{ pointerId: number; startX: number; startY: number; originX: number; originY: number } | null>(null)
  const messagesContainerRef = useRef<HTMLDivElement | null>(null)
  const conversationIdRef = useRef<string | null>(null)
  const shouldAutoScrollRef = useRef(true)
  const lastMessageCountRef = useRef(0)
  // After a streaming round completes we call refreshConversations(...), which sets
  // selectedConversationId to the newly-created backend conversation. The history-reload
  // useEffect listens on selectedConversationId and would then overwrite the in-memory
  // assistant message (with its suggestions) with the historical version. Skip that one
  // immediate reload so the optimistic in-memory round stays intact.
  const skipNextHistoryReloadRef = useRef(false)

  function isNearBottom(target: HTMLDivElement) {
    return target.scrollHeight - target.scrollTop - target.clientHeight <= 64
  }

  function scrollMessagesToBottom(behavior: ScrollBehavior = 'auto') {
    const target = messagesContainerRef.current
    if (!target) {
      return
    }
    target.scrollTo({ top: target.scrollHeight, behavior })
  }

  function handleMessagesScroll(event: UIEvent<HTMLDivElement>) {
    shouldAutoScrollRef.current = isNearBottom(event.currentTarget)
  }

  function handleOpen() {
    setSelectedConversationId(null)
    setMessages([])
    setSuggestionStatus({})
    setPendingStyle('NORMAL')
    conversationIdRef.current = null
    setActiveTab('chat')
    shouldAutoScrollRef.current = true
    lastMessageCountRef.current = 0
    setOpen(true)
  }

  useEffect(() => {
    conversationIdRef.current = selectedConversationId
  }, [selectedConversationId])

  useEffect(() => {
    if (!open) {
      return
    }

    let cancelled = false
    Promise.resolve()
      .then(() => {
        if (!cancelled) {
          setLoadingConversations(true)
        }
        return listAiChatConversations(draft.id)
      })
      .then((items) => {
        if (cancelled) {
          return
        }
        setConversations(items)
      })
      .catch((error) => {
        void message.error(error instanceof Error ? error.message : t('assistant.loadConversationsFailed'))
      })
      .finally(() => {
        if (!cancelled) {
          setLoadingConversations(false)
        }
      })

    return () => {
      cancelled = true
    }
  }, [draft.id, message, open, t])

  useEffect(() => {
    if (!open) {
      return
    }

    let cancelled = false
    Promise.resolve()
      .then(() => {
        if (!cancelled) {
          setLoadingKnowledgeBases(true)
        }
        return listKnowledgeBases()
      })
      .then((items) => {
        if (cancelled) {
          return
        }
        const available = items.filter((item) => item.status === 'READY' || item.status === 'PARTIAL')
        setKnowledgeBases(available)
        setKnowledgeLoadFailed(false)
        setSelectedKnowledgeBaseIds((current) => current.filter((id) => available.some((item) => item.id === id)))
      })
      .catch((error) => {
        if (cancelled) {
          return
        }
        console.warn('Failed to load knowledge bases for AI chat', error)
        setKnowledgeBases([])
        setSelectedKnowledgeBaseIds([])
        setKnowledgeLoadFailed(true)
      })
      .finally(() => {
        if (!cancelled) {
          setLoadingKnowledgeBases(false)
        }
      })

    return () => {
      cancelled = true
    }
  }, [knowledgeReloadTick, open])

  useEffect(() => {
    if (!open || !selectedConversationId || streaming) {
      return
    }

    if (skipNextHistoryReloadRef.current) {
      skipNextHistoryReloadRef.current = false
      return
    }

    let cancelled = false
    Promise.resolve()
      .then(() => {
        if (!cancelled) {
          setLoadingMessages(true)
        }
        return listAiChatMessages(draft.id, selectedConversationId)
      })
      .then((history) => {
        if (cancelled) {
          return
        }
        // Historical messages never carry suggestions — cards must not be rebuilt for old messages.
        setMessages(history.map((item, index) => ({
          id: `${selectedConversationId}-${index}-${item.role}`,
          role: item.role,
          content: item.content,
          suggestions: item.suggestions,
        })))
        setSuggestionStatus(buildSuggestionStatusMap(history))
      })
      .catch((error) => {
        void message.error(error instanceof Error ? error.message : t('assistant.loadHistoryFailed'))
      })
      .finally(() => {
        if (!cancelled) {
          setLoadingMessages(false)
        }
      })

    return () => {
      cancelled = true
    }
  }, [draft.id, message, open, selectedConversationId, streaming, t])

  useEffect(() => {
    if (!open || activeTab !== 'chat') {
      return
    }

    const shouldFollow = shouldAutoScrollRef.current
    const hasNewMessage = messages.length > lastMessageCountRef.current
    lastMessageCountRef.current = messages.length

    if (!shouldFollow) {
      return
    }

    const frame = window.requestAnimationFrame(() => {
      scrollMessagesToBottom(hasNewMessage ? 'smooth' : 'auto')
    })

    return () => window.cancelAnimationFrame(frame)
  }, [activeTab, messages, open])

  const persistSuggestionStatuses = useCallback(
    async (updates: Array<{ suggestionId: string; status: SuggestionStatus }>) => {
      const conversationId = conversationIdRef.current ?? selectedConversationId
      if (!conversationId) {
        throw new Error(t('assistant.chatFailed'))
      }
      await Promise.all(updates.map(({ suggestionId, status }) => (
        updateAiChatSuggestionStatus(draft.id, conversationId, suggestionId, status)
      )))
    },
    [draft.id, selectedConversationId, t],
  )

  const handleApplySuggestion = useCallback(
    (suggestion: AiResumeSuggestion) => {
      const status = suggestionStatus[suggestion.id] ?? 'pending'
      if (status !== 'pending') {
        return
      }
      setSuggestionStatus((prev) => ({ ...prev, [suggestion.id]: 'applied' }))
      void persistSuggestionStatuses([{ suggestionId: suggestion.id, status: 'applied' }])
        .then(() => {
          onApplyPatch(suggestion)
        })
        .catch((error) => {
          setSuggestionStatus((prev) => ({ ...prev, [suggestion.id]: status }))
          void message.error(error instanceof Error ? error.message : t('assistant.chatFailed'))
        })
    },
    [message, onApplyPatch, persistSuggestionStatuses, suggestionStatus, t],
  )

  const handleSkipSuggestion = useCallback(
    (suggestion: AiResumeSuggestion) => {
      const status = suggestionStatus[suggestion.id] ?? 'pending'
      if (status !== 'pending') {
        return
      }
      setSuggestionStatus((prev) => ({ ...prev, [suggestion.id]: 'dismissed' }))
      void persistSuggestionStatuses([{ suggestionId: suggestion.id, status: 'dismissed' }])
        .catch((error) => {
          setSuggestionStatus((prev) => ({ ...prev, [suggestion.id]: status }))
          void message.error(error instanceof Error ? error.message : t('assistant.chatFailed'))
        })
    },
    [message, persistSuggestionStatuses, suggestionStatus, t],
  )

  const handleUndoSkipSuggestion = useCallback(
    (suggestion: AiResumeSuggestion) => {
      if (suggestionStatus[suggestion.id] !== 'dismissed') {
        return
      }
      setSuggestionStatus((prev) => ({ ...prev, [suggestion.id]: 'pending' }))
      void persistSuggestionStatuses([{ suggestionId: suggestion.id, status: 'pending' }])
        .catch((error) => {
          setSuggestionStatus((prev) => ({ ...prev, [suggestion.id]: 'dismissed' }))
          void message.error(error instanceof Error ? error.message : t('assistant.chatFailed'))
        })
    },
    [message, persistSuggestionStatuses, suggestionStatus, t],
  )

  const handleApplyAllSuggestions = useCallback(
    (suggestions: AiResumeSuggestion[]) => {
      const pending = suggestions.filter((s) => (suggestionStatus[s.id] ?? 'pending') === 'pending')
      if (pending.length === 0) {
        return
      }
      setSuggestionStatus((prev) => {
        const next = { ...prev }
        pending.forEach((s) => { next[s.id] = 'applied' })
        return next
      })
      void persistSuggestionStatuses(pending.map((suggestion) => ({
        suggestionId: suggestion.id,
        status: 'applied',
      })))
        .then(() => {
          pending.forEach((suggestion) => onApplyPatch(suggestion))
        })
        .catch((error) => {
          setSuggestionStatus((prev) => {
            const next = { ...prev }
            pending.forEach((suggestion) => { next[suggestion.id] = 'pending' })
            return next
          })
          void message.error(error instanceof Error ? error.message : t('assistant.chatFailed'))
        })
    },
    [message, onApplyPatch, persistSuggestionStatuses, suggestionStatus, t],
  )

  const handleSkipAllSuggestions = useCallback(
    (suggestions: AiResumeSuggestion[]) => {
      const pending = suggestions.filter((s) => (suggestionStatus[s.id] ?? 'pending') === 'pending')
      if (pending.length === 0) {
        return
      }
      setSuggestionStatus((prev) => {
        const next = { ...prev }
        pending.forEach((s) => { next[s.id] = 'dismissed' })
        return next
      })
      void persistSuggestionStatuses(pending.map((suggestion) => ({
        suggestionId: suggestion.id,
        status: 'dismissed',
      })))
        .catch((error) => {
          setSuggestionStatus((prev) => {
            const next = { ...prev }
            pending.forEach((suggestion) => { next[suggestion.id] = 'pending' })
            return next
          })
          void message.error(error instanceof Error ? error.message : t('assistant.chatFailed'))
        })
    },
    [message, persistSuggestionStatuses, suggestionStatus, t],
  )

  const styleLabel = useCallback((style: AiChatStyle | undefined) => {
    switch (style) {
      case 'SAVAGE':
        return t('assistant.styleSavage')
      case 'SARCASTIC':
        return t('assistant.styleSarcastic')
      default:
        return t('assistant.styleNormal')
    }
  }, [t])

  const selectedConversation = useMemo(
    () => conversations.find((item) => item.conversationId === selectedConversationId) ?? null,
    [conversations, selectedConversationId],
  )
  const activeStyleLabel = styleLabel(selectedConversation?.style ?? pendingStyle)

  async function handleSend() {
    const trimmed = input.trim()
    if (!trimmed || streaming) {
      return
    }

    const userMessage: AiChatUiMessage = { id: createClientMessageId(), role: 'user', content: trimmed }
    const assistantId = createClientMessageId()
    const assistantMessage: AiChatUiMessage = { id: assistantId, role: 'assistant', content: '' }
    const activeKnowledgeBaseIds = selectedKnowledgeBaseIds.filter((id) => knowledgeBases.some((item) => item.id === id))
    const knowledgeRequest = activeKnowledgeBaseIds.length > 0
      ? { knowledgeBaseIds: activeKnowledgeBaseIds, knowledgeMode }
      : {}

    setMessages([...messages, userMessage, assistantMessage])
    setInput('')
    shouldAutoScrollRef.current = true
    setStreaming(true)
    let activeConversationId = conversationIdRef.current ?? selectedConversationId
    let receivedAnyEvent = false
    let streamCompleted = false

    const applyAssistantRound = (content: string | undefined, suggestions: AiResumeSuggestion[]) => {
      setMessages((current) => current.map((item) => (
        item.id === assistantId
          ? {
              ...item,
              content: content ?? item.content,
              suggestions: suggestions.length > 0 ? suggestions : undefined,
            }
          : item
      )))

      setSuggestionStatus((prev) => {
        const next = { ...prev }
        suggestions.forEach((suggestion) => {
          next[suggestion.id] = normalizeSuggestionStatus(suggestion.status)
        })
        return next
      })
    }

    try {
      await streamAiChat({
        message: trimmed,
        conversationId: selectedConversationId ?? undefined,
        resumeId: draft.id,
        style: selectedConversationId ? undefined : pendingStyle,
        ...knowledgeRequest,
      }, (event) => {
        receivedAnyEvent = true
        if (event.type === 'error') {
          throw new Error(event.content || t('assistant.chatFailed'))
        }
        if (event.type === 'done') {
          return
        }
        if (event.conversationId && event.conversationId !== selectedConversationId) {
          activeConversationId = event.conversationId
          conversationIdRef.current = event.conversationId
        }
        if (event.type === 'suggestion') {
          const list = parseSuggestionPlan(event.content)
          if (list.length === 0) {
            return
          }
          applyAssistantRound(undefined, list)
          return
        }
        if (event.type === 'sources') {
          const sourcesPayload = parseKnowledgeSources(event.content)
          if (!sourcesPayload) {
            return
          }
          setMessages((current) => current.map((item) => (
            item.id === assistantId ? { ...item, sources: sourcesPayload } : item
          )))
          return
        }
        if (event.type === 'message') {
          setMessages((current) => current.map((item) => (
            item.id === assistantId ? { ...item, content: item.content + event.content } : item
          )))
        }
      })
      streamCompleted = true
      // Skip the immediate history reload that selectedConversationId change would trigger,
      // so the in-memory assistant message (with suggestions) is not overwritten by the
      // historical version that has no suggestions attached.
      skipNextHistoryReloadRef.current = true
    } catch (error) {
      if (!receivedAnyEvent && isStreamBootstrapError(error)) {
        try {
          const response = await completeAiChat({
            message: trimmed,
            conversationId: selectedConversationId ?? undefined,
            resumeId: draft.id,
            style: selectedConversationId ? undefined : pendingStyle,
            ...knowledgeRequest,
          })
          const suggestions = parseSuggestionPlan(response.suggestionJson)
          activeConversationId = response.conversationId || activeConversationId
          applyAssistantRound(response.content, suggestions)
          streamCompleted = true
          skipNextHistoryReloadRef.current = true
        } catch (fallbackError) {
          void message.error(fallbackError instanceof Error ? fallbackError.message : t('assistant.chatFailed'))
          setMessages((current) => current.filter((item) => item.id !== assistantId))
        }
      } else {
        void message.error(error instanceof Error ? error.message : t('assistant.chatFailed'))
        setMessages((current) => current.filter((item) => item.id !== assistantId))
      }
    } finally {
      setStreaming(false)
      if (streamCompleted) {
        if (activeConversationId) {
          conversationIdRef.current = activeConversationId
          setSelectedConversationId(activeConversationId)
        }
        void refreshConversations(activeConversationId).catch((error) => {
          console.warn('Failed to refresh AI chat conversations after send', error)
        })
      }
    }
  }

  async function refreshConversations(preferredConversationId?: string | null) {
    const items = await listAiChatConversations(draft.id)
    setConversations(items)
    if (preferredConversationId && items.some((item) => item.conversationId === preferredConversationId)) {
      setSelectedConversationId(preferredConversationId)
      return
    }
    setSelectedConversationId((current) => current ?? items[0]?.conversationId ?? null)
  }

  function startNewChat() {
    if (streaming) {
      return
    }
    setSelectedConversationId(null)
    conversationIdRef.current = null
    setMessages([])
    setSuggestionStatus({})
    setPendingStyle('NORMAL')
    setActiveTab('chat')
    shouldAutoScrollRef.current = true
    lastMessageCountRef.current = 0
  }

  function selectConversation(conversationId: string) {
    if (streaming) {
      return
    }
    conversationIdRef.current = conversationId
    setSelectedConversationId(conversationId)
    setSuggestionStatus({})
    setActiveTab('chat')
    shouldAutoScrollRef.current = true
  }

  async function handleDeleteConversation(conversationId: string) {
    if (streaming || deletingConversationId) {
      return
    }

    setDeletingConversationId(conversationId)
    try {
      await deleteAiChatConversation(draft.id, conversationId)
      const items = await listAiChatConversations(draft.id)
      setConversations(items)
      if (selectedConversationId === conversationId) {
        setSelectedConversationId(null)
        conversationIdRef.current = null
        setMessages([])
        setSuggestionStatus({})
        lastMessageCountRef.current = 0
      }
      void message.success(t('assistant.deleteHistorySuccess'))
    } catch (error) {
      void message.error(error instanceof Error ? error.message : t('assistant.deleteHistoryFailed'))
    } finally {
      setDeletingConversationId(null)
    }
  }

  function handlePointerDown(event: React.PointerEvent<HTMLButtonElement>) {
    dragState.current = {
      pointerId: event.pointerId,
      startX: event.clientX,
      startY: event.clientY,
      originX: position.x,
      originY: position.y,
    }
    event.currentTarget.setPointerCapture(event.pointerId)
  }

  function handlePointerMove(event: React.PointerEvent<HTMLButtonElement>) {
    const drag = dragState.current
    if (!drag || drag.pointerId !== event.pointerId) {
      return
    }
    const nextX = Math.max(12, Math.min(window.innerWidth - 76, drag.originX + event.clientX - drag.startX))
    const nextY = Math.max(12, Math.min(window.innerHeight - 76, drag.originY + event.clientY - drag.startY))
    setPosition({ x: nextX, y: nextY })
  }

  function handlePointerUp(event: React.PointerEvent<HTMLButtonElement>) {
    const drag = dragState.current
    dragState.current = null
    if (!drag) {
      return
    }
    event.currentTarget.releasePointerCapture(event.pointerId)
    if (Math.abs(event.clientX - drag.startX) < 4 && Math.abs(event.clientY - drag.startY) < 4) {
      event.preventDefault()
      event.stopPropagation()
      window.setTimeout(handleOpen, 50)
    }
  }

  return (
    <>
      <button
        className="ai-floating-trigger"
        style={{ left: position.x, top: position.y }}
        type="button"
        onPointerDown={handlePointerDown}
        onPointerMove={handlePointerMove}
        onPointerUp={handlePointerUp}
        aria-label={t('trigger.ariaLabel')}
      >
        <RobotOutlined />
        <span>{t('trigger.label')}</span>
      </button>

      <ResponsiveModal
        open={open}
        title={t('assistant.modalTitle')}
        onCancel={() => setOpen(false)}
        footer={null}
        width={900}
        destroyOnHidden={false}
        centered
        mobileHeight="100dvh"
        styles={{
          body: {
            height: 'calc(100vh - 140px)',
            display: 'flex',
            flexDirection: 'column',
            overflow: 'hidden',
          },
        }}
      >
        <div className="ai-chat-panel">
          <div className="ai-chat-toolbar">
            <Segmented
              value={activeTab}
              onChange={(value) => setActiveTab(value as 'chat' | 'history')}
              options={[
                { label: <span><MessageOutlined /> {t('assistant.tabChat')}</span>, value: 'chat' },
                { label: <span><HistoryOutlined /> {t('assistant.tabHistory')}</span>, value: 'history' },
              ]}
            />
            <Space className="ai-chat-toolbar__actions" size={8}>
              <Select
                className="ai-chat-style-select"
                value={pendingStyle}
                onChange={(value) => setPendingStyle(value)}
                disabled={!!selectedConversationId || streaming}
                style={{ width: 130 }}
                options={[
                  { label: t('assistant.styleNormal'), value: 'NORMAL' },
                  { label: t('assistant.styleSavage'), value: 'SAVAGE' },
                  { label: t('assistant.styleSarcastic'), value: 'SARCASTIC' },
                ]}
              />
              <Button className="ai-chat-new-button" icon={<PlusOutlined />} onClick={startNewChat} disabled={streaming}>
                {t('assistant.newChat')}
              </Button>
            </Space>
          </div>

          <div className="ai-chat-context">
            {!isMobile ? <Tag color="blue">{t('assistant.boundResume')}</Tag> : null}
            <Text className="ai-chat-context__title" strong>{draft.title}</Text>
            {selectedConversationId ? <Tag color="default">{t('assistant.continuingChat')}</Tag> : <Tag color="green">{t('assistant.newChatTag')}</Tag>}
            <Tag color="purple">{isMobile ? activeStyleLabel : t('assistant.styleLabel', { style: activeStyleLabel })}</Tag>
            {isMobile ? (
              <Tooltip
                destroyOnHidden
                getPopupContainer={() => document.body}
                overlayInnerStyle={{ maxWidth: 240, whiteSpace: 'normal' }}
                placement="topRight"
                title={t('assistant.retentionHintHelp')}
                trigger={['click']}
              >
                <Button
                  aria-label={t('assistant.retentionHintHelp')}
                  className="ai-chat-retention-help"
                  icon={<QuestionCircleOutlined />}
                  size="small"
                  type="text"
                />
              </Tooltip>
            ) : (
              <Text type="secondary" style={{ fontSize: 12 }}>{t('assistant.retentionHint')}</Text>
            )}
          </div>

          {activeTab === 'history' ? (
            <Spin className="ai-chat-history" spinning={loadingConversations}>
              <List
                className="ai-chat-conversation-list"
                dataSource={conversations}
                locale={{ emptyText: t('assistant.historyEmpty') }}
                renderItem={(item) => (
                  <List.Item
                    className={item.conversationId === selectedConversationId ? 'is-active' : ''}
                    actions={[
                      <Popconfirm
                        key="delete"
                        title={t('assistant.deleteHistoryConfirmTitle')}
                        description={t('assistant.deleteHistoryConfirmDescription')}
                        okText={t('assistant.deleteHistoryConfirmOk')}
                        cancelText={t('common:actions.cancel')}
                        okButtonProps={{ danger: true }}
                        onConfirm={(event) => {
                          event?.stopPropagation()
                          void handleDeleteConversation(item.conversationId)
                        }}
                      >
                        <Button
                          danger
                          disabled={streaming}
                          icon={<DeleteOutlined />}
                          loading={deletingConversationId === item.conversationId}
                          size="small"
                          onClick={(event) => event.stopPropagation()}
                        />
                      </Popconfirm>,
                    ]}
                    onClick={() => selectConversation(item.conversationId)}
                  >
                    <List.Item.Meta
                      title={<span>{item.title} {item.style && item.style !== 'NORMAL' ? <Tag color="purple" style={{ marginLeft: 4 }}>{styleLabel(item.style)}</Tag> : null}</span>}
                      description={new Date(item.updatedAt).toLocaleString()}
                    />
                  </List.Item>
                )}
              />
            </Spin>
          ) : (
            <div className="ai-chat-main">
              <Spin spinning={loadingMessages}>
                <div className="ai-chat-messages" ref={messagesContainerRef} onScroll={handleMessagesScroll}>
                  {messages.length === 0 ? (
                    <Empty image={Empty.PRESENTED_IMAGE_SIMPLE} description={t('assistant.chatEmpty')} />
                  ) : null}
                  {messages.map((item) => {
                    const isStreamingThis = streaming && item.role === 'assistant' && item.id === messages[messages.length - 1]?.id
                    return (
                    <div className={`ai-chat-message ai-chat-message--${item.role}`} key={item.id}>
                      <div className="ai-chat-message__bubble">
                        {item.content ? (
                          <MarkdownMessage content={item.content} streaming={isStreamingThis} />
                        ) : (
                          item.role === 'assistant' ? t('assistant.replyingPlaceholder') : ''
                        )}
                      </div>
                      {item.role === 'assistant' && item.suggestions && item.suggestions.length > 0 ? (
                        <SuggestionList
                          suggestions={item.suggestions}
                          statusMap={suggestionStatus}
                          onApply={handleApplySuggestion}
                          onSkip={handleSkipSuggestion}
                          onUndoSkip={handleUndoSkipSuggestion}
                          onApplyAll={handleApplyAllSuggestions}
                          onSkipAll={handleSkipAllSuggestions}
                        />
                      ) : null}
                      {item.role === 'assistant' && item.sources ? (
                        <KnowledgeSources sources={item.sources} />
                      ) : null}
                    </div>
                    )
                  })}
                </div>
              </Spin>
              <div className="ai-chat-composer">
                <div className="ai-chat-knowledge-controls">
                  <Text type="secondary" className="ai-chat-knowledge-controls__label">{t('assistant.knowledgeLabel')}</Text>
                  <Select
                    className="ai-chat-knowledge-select"
                    mode="multiple"
                    allowClear
                    showSearch
                    optionFilterProp="label"
                    maxTagCount="responsive"
                    value={selectedKnowledgeBaseIds}
                    onChange={(value: string[]) => setSelectedKnowledgeBaseIds(value)}
                    options={knowledgeBases.map((item) => ({ value: item.id, label: item.name }))}
                    placeholder={t('assistant.knowledgePlaceholder')}
                    notFoundContent={loadingKnowledgeBases ? <Spin size="small" /> : t('assistant.knowledgeEmpty')}
                    loading={loadingKnowledgeBases}
                    disabled={streaming}
                  />
                  <Segmented
                    className="ai-chat-knowledge-mode"
                    value={knowledgeMode}
                    onChange={(value) => setKnowledgeMode(value as AiKnowledgeMode)}
                    options={[
                      { label: t('assistant.knowledgeModeAuto'), value: 'AUTO' },
                      { label: t('assistant.knowledgeModeForce'), value: 'FORCE' },
                      { label: t('assistant.knowledgeModeOff'), value: 'OFF' },
                    ]}
                    disabled={streaming}
                  />
                  {knowledgeLoadFailed ? (
                    <div className="ai-chat-knowledge-controls__error">
                      <Text type="warning">{t('assistant.knowledgeLoadFailed')}</Text>{' '}
                      <Button size="small" type="link" onClick={() => setKnowledgeReloadTick((tick) => tick + 1)}>
                        {t('assistant.knowledgeRetry')}
                      </Button>
                    </div>
                  ) : null}
                </div>
                <MarkdownComposer
                  value={input}
                  onChange={setInput}
                  onSubmit={() => void handleSend()}
                  placeholder={t('assistant.composerPlaceholder')}
                  disabled={streaming}
                  autoSize={{ minRows: 3, maxRows: 10 }}
                />
                <Button
                  type="primary"
                  icon={<MessageOutlined />}
                  loading={streaming}
                  onClick={() => void handleSend()}
                >
                  {t('assistant.send')}
                </Button>
              </div>
            </div>
          )}
        </div>
      </ResponsiveModal>
    </>
  )
}

interface SuggestionListProps {
  suggestions: AiResumeSuggestion[]
  statusMap: Record<string, SuggestionStatus>
  onApply: (suggestion: AiResumeSuggestion) => void
  onSkip: (suggestion: AiResumeSuggestion) => void
  onUndoSkip: (suggestion: AiResumeSuggestion) => void
  onApplyAll: (suggestions: AiResumeSuggestion[]) => void
  onSkipAll: (suggestions: AiResumeSuggestion[]) => void
}

function SuggestionList({
  suggestions,
  statusMap,
  onApply,
  onSkip,
  onUndoSkip,
  onApplyAll,
  onSkipAll,
}: SuggestionListProps) {
  const { t } = useTranslation('ai')
  const hasPending = suggestions.some((s) => (statusMap[s.id] ?? 'pending') === 'pending')

  return (
    <div className="ai-chat-suggestion-list" style={{ marginTop: 8, display: 'flex', flexDirection: 'column', gap: 8 }}>
      <div style={{ display: 'flex', justifyContent: 'space-between', alignItems: 'center' }}>
        <Text strong>{t('suggestion.groupTitle', { count: suggestions.length })}</Text>
        <Space size={6}>
          <Button size="small" type="primary" disabled={!hasPending} onClick={() => onApplyAll(suggestions)}>
            {t('suggestion.applyAll')}
          </Button>
          <Button size="small" disabled={!hasPending} onClick={() => onSkipAll(suggestions)}>
            {t('suggestion.skipAll')}
          </Button>
        </Space>
      </div>
      {suggestions.map((suggestion) => (
        <SuggestionCard
          key={suggestion.id}
          suggestion={suggestion}
          status={statusMap[suggestion.id] ?? 'pending'}
          onApply={() => onApply(suggestion)}
          onSkip={() => onSkip(suggestion)}
          onUndoSkip={() => onUndoSkip(suggestion)}
        />
      ))}
    </div>
  )
}

interface SuggestionCardProps {
  suggestion: AiResumeSuggestion
  status: SuggestionStatus
  onApply: () => void
  onSkip: () => void
  onUndoSkip: () => void
}

function SuggestionCard({ suggestion, status, onApply, onSkip, onUndoSkip }: SuggestionCardProps) {
  const { t } = useTranslation('ai')
  const sectionLabelKey = SECTION_LABEL_KEYS[suggestion.section]
  const sectionLabel = sectionLabelKey ? t(sectionLabelKey) : suggestion.section
  const indexPart = typeof suggestion.index === 'number' ? t('suggestion.indexSuffix', { index: suggestion.index + 1 }) : ''
  const currentSummary = suggestion.currentValue ? truncate(suggestion.currentValue, 50) : ''
  const dimmed = status === 'dismissed'

  return (
    <Card
      size="small"
      className={`ai-chat-suggestion-card ai-chat-suggestion-card--${status}`}
      style={{ opacity: dimmed ? 0.6 : 1 }}
    >
      <div style={{ display: 'flex', justifyContent: 'space-between', alignItems: 'flex-start', gap: 8 }}>
        <Space size={4} wrap>
          <Tag color="blue">{sectionLabel}{indexPart}</Tag>
          <Tag color="default">{suggestion.field}</Tag>
          {status === 'applied' ? <Tag color="success">{t('suggestion.applied')}</Tag> : null}
          {status === 'dismissed' ? <Tag color="default">{t('suggestion.dismissed')}</Tag> : null}
        </Space>
        <Space size={4}>
          {status === 'pending' ? (
            <>
              <Button size="small" type="primary" onClick={onApply}>{t('suggestion.apply')}</Button>
              <Button size="small" onClick={onSkip}>{t('suggestion.skip')}</Button>
            </>
          ) : null}
          {status === 'applied' ? (
            <Button size="small" type="primary" disabled>{t('suggestion.applied')}</Button>
          ) : null}
          {status === 'dismissed' ? (
            <Button size="small" onClick={onUndoSkip}>{t('suggestion.undoSkip')}</Button>
          ) : null}
        </Space>
      </div>
      <div style={{ display: 'flex', flexDirection: 'column', gap: 4, marginTop: 8 }}>
        {currentSummary ? (
          <div>
            <Text type="secondary" style={{ fontSize: 12 }}>{t('suggestion.currentLabel')}</Text>
            <Text delete style={{ marginLeft: 4 }}>{currentSummary}</Text>
          </div>
        ) : null}
        <div>
          <Text type="secondary" style={{ fontSize: 12 }}>{t('suggestion.suggestedLabel')}</Text>
          <Text style={{ marginLeft: 4 }}>{suggestion.suggestedValue}</Text>
        </div>
        <div>
          <Text type="secondary" style={{ fontSize: 12 }}>{t('suggestion.rationaleLabel')}</Text>
          <Text style={{ marginLeft: 4 }}>{suggestion.rationale}</Text>
        </div>
      </div>
    </Card>
  )
}

function KnowledgeSources({ sources }: { sources: AiChatSourcesPayload }) {
  const { t } = useTranslation('ai')
  if (!sources.used) {
    return null
  }
  if (sources.sources.length === 0) {
    return (
      <div className="ai-chat-sources ai-chat-sources--empty">
        <Text type="secondary" className="ai-chat-sources__empty">{t('assistant.sourcesEmpty')}</Text>
      </div>
    )
  }

  const items = sources.sources.map((source, index) => ({
    key: `${source.kbId}-${source.index}-${index}`,
    label: (
      <span className="ai-chat-sources__label">
        <Tag color="blue" className="ai-chat-sources__index">{source.index}</Tag>
        <span className="ai-chat-sources__title">{source.title}</span>
        {source.location ? (
          <Text type="secondary" className="ai-chat-sources__location">{source.location}</Text>
        ) : null}
      </span>
    ),
    children: (
      <div className="ai-chat-sources__content">
        {source.kbName ? <Text type="secondary">{source.kbName}</Text> : null}
        <pre>{source.content}</pre>
      </div>
    ),
  }))

  return (
    <div className="ai-chat-sources">
      <Text strong className="ai-chat-sources__heading">
        {t('assistant.sourcesTitle', { count: sources.sources.length })}
      </Text>
      <Collapse ghost size="small" items={items} />
    </div>
  )
}

function AiConfigurationModal({ open, onClose }: { open: boolean; onClose: () => void }) {
  const { t } = useTranslation('ai')
  const { message } = App.useApp()
  const [form] = Form.useForm<AiConfigurationRequest>()
  const [embeddingForm] = Form.useForm<EmbeddingFormValues>()
  const selectedVendor = Form.useWatch('vendor', form)
  const selectedEmbeddingVendor = Form.useWatch('vendor', embeddingForm)
  const [activeConfigTab, setActiveConfigTab] = useState<AiConfigTab>('chat')
  const [loading, setLoading] = useState(false)
  const [saving, setSaving] = useState(false)
  const [vendorMetadataList, setVendorMetadataList] = useState<VendorMetadata[]>([])
  const [fetchingModels, setFetchingModels] = useState(false)
  const [fetchedModels, setFetchedModels] = useState<string[] | null>(null)
  const [chatModelPickerOpen, setChatModelPickerOpen] = useState(false)
  const [fetchingEmbeddingModels, setFetchingEmbeddingModels] = useState(false)
  const [fetchedEmbeddingModels, setFetchedEmbeddingModels] = useState<string[] | null>(null)
  const [embeddingModelPickerOpen, setEmbeddingModelPickerOpen] = useState(false)

  const currentVendorMeta = useMemo(
    () => vendorMetadataList.find((m) => m.vendor === selectedVendor),
    [vendorMetadataList, selectedVendor],
  )

  const modelOptions = useMemo(
    () => fetchedModels ?? currentVendorMeta?.suggestedModels ?? [],
    [fetchedModels, currentVendorMeta],
  )

  const vendorOptions = useMemo(() => {
    if (vendorMetadataList.length > 0) {
      return vendorMetadataList.map((m) => ({ label: m.vendor, value: m.vendor }))
    }
    return [
      { label: 'OpenAI', value: 'OpenAI' },
      { label: 'Ollama', value: 'Ollama' },
      { label: 'DeepSeek', value: 'DeepSeek' },
    ]
  }, [vendorMetadataList])

  const embeddingVendorOptions = [
    { label: 'OpenAI', value: 'OpenAI' },
    { label: 'Ollama', value: 'Ollama' },
  ]
  const embeddingVendorValue = selectedEmbeddingVendor || 'Ollama'
  const embeddingBaseUrlPlaceholder = embeddingVendorValue === 'OpenAI'
    ? t('configuration.embedding.baseUrlPlaceholderOpenAI')
    : t('configuration.embedding.baseUrlPlaceholderOllama')
  const embeddingApiKeyPlaceholder = embeddingVendorValue === 'OpenAI'
    ? t('configuration.apiKeyPlaceholderDefault')
    : t('configuration.embedding.apiKeyPlaceholderOllama')
  const embeddingModelOptions = fetchedEmbeddingModels ?? []

  const applyEmbeddingConfiguration = useCallback((configuration: AiConfiguration) => {
    embeddingForm.setFieldsValue({
      vendor: configuration.embeddingVendor || 'Ollama',
      baseUrl: configuration.embeddingBaseUrl ?? '',
      apiKey: configuration.embeddingApiKey ?? '',
      modelName: configuration.embeddingModelName ?? '',
      dimensions: configuration.embeddingDimensions ?? undefined,
    })
  }, [embeddingForm])

  useEffect(() => {
    if (!open) {
      return
    }

    let cancelled = false
    Promise.resolve()
      .then(() => {
        if (!cancelled) {
          setLoading(true)
          setActiveConfigTab('chat')
          setFetchedModels(null)
          setChatModelPickerOpen(false)
          setFetchedEmbeddingModels(null)
          setEmbeddingModelPickerOpen(false)
        }
        return Promise.all([getAiConfiguration(), getAiVendors()])
      })
      .then(([configuration, vendors]) => {
        if (cancelled) {
          return
        }
        setVendorMetadataList(vendors)
        form.setFieldsValue({
          vendor: configuration.vendor || 'OpenAI',
          baseUrl: configuration.baseUrl ?? '',
          apiKey: configuration.apiKey ?? '',
          modelName: configuration.modelName ?? '',
        })
        applyEmbeddingConfiguration(configuration)
      })
      .catch((error) => {
        void message.error(error instanceof Error ? error.message : t('configuration.loadFailed'))
      })
      .finally(() => {
        if (!cancelled) {
          setLoading(false)
        }
      })

    return () => {
      cancelled = true
    }
  }, [applyEmbeddingConfiguration, form, message, open, t])

  async function handleFetchModels() {
    const values = form.getFieldsValue()
    setFetchingModels(true)
    try {
      const response = await listAiModels({
        vendor: values.vendor,
        baseUrl: values.baseUrl || undefined,
        apiKey: values.apiKey || undefined,
      })
      setFetchedModels(response.models)
      if (response.models.length === 0) {
        setChatModelPickerOpen(false)
        void message.info(t('configuration.modelsEmpty'))
      } else {
        setChatModelPickerOpen(true)
      }
    } catch (error) {
      setChatModelPickerOpen(false)
      void message.error(error instanceof Error ? error.message : t('configuration.fetchModelsFailed'))
    } finally {
      setFetchingModels(false)
    }
  }

  async function handleFetchEmbeddingModels() {
    const values = embeddingForm.getFieldsValue()
    setFetchingEmbeddingModels(true)
    try {
      const response = await listAiModels({
        vendor: values.vendor,
        baseUrl: values.baseUrl || undefined,
        apiKey: values.apiKey || undefined,
      })
      setFetchedEmbeddingModels(response.models)
      if (response.models.length === 0) {
        setEmbeddingModelPickerOpen(false)
        void message.info(t('configuration.modelsEmpty'))
      } else {
        setEmbeddingModelPickerOpen(true)
      }
    } catch (error) {
      setEmbeddingModelPickerOpen(false)
      void message.error(error instanceof Error ? error.message : t('configuration.fetchModelsFailed'))
    } finally {
      setFetchingEmbeddingModels(false)
    }
  }

  async function handleSave() {
    const values = await form.validateFields()
    setSaving(true)
    try {
      await saveAiConfiguration(values)
      void message.success(t('configuration.saveSuccess'))
      onClose()
    } catch (error) {
      void message.error(error instanceof Error ? error.message : t('configuration.saveFailed'))
    } finally {
      setSaving(false)
    }
  }

  async function handleSaveEmbedding() {
    let values: EmbeddingFormValues
    try {
      values = await embeddingForm.validateFields()
    } catch {
      return
    }
    setSaving(true)
    try {
      const payload: EmbeddingConfigurationRequest = {
        vendor: values.vendor,
        baseUrl: values.baseUrl?.trim() ?? '',
        apiKey: values.apiKey ?? '',
        modelName: values.modelName?.trim() ?? '',
        dimensions: typeof values.dimensions === 'number' ? values.dimensions : undefined,
      }
      const response = await saveEmbeddingConfiguration(payload)
      applyEmbeddingConfiguration(response)
      void message.success(t('configuration.embedding.saveSuccess'))
      onClose()
    } catch (error) {
      void message.error(error instanceof Error ? error.message : t('configuration.embedding.saveFailed'))
    } finally {
      setSaving(false)
    }
  }

  function handleModalOk() {
    if (activeConfigTab === 'embedding') {
      void handleSaveEmbedding()
      return
    }
    void handleSave()
  }

  return (
    <ResponsiveModal
      open={open}
      title={t('configuration.modalTitle')}
      onCancel={onClose}
      onOk={handleModalOk}
      okText={t('configuration.saveOk')}
      cancelText={t('configuration.cancel')}
      confirmLoading={saving}
      destroyOnHidden
    >
      <Spin spinning={loading}>
        <Segmented
          block
          className="ai-config-tabs"
          value={activeConfigTab}
          onChange={(value) => setActiveConfigTab(value as AiConfigTab)}
          options={[
            { label: t('configuration.tabs.chat'), value: 'chat' },
            { label: t('configuration.tabs.embedding'), value: 'embedding' },
          ]}
        />

        <div hidden={activeConfigTab !== 'chat'}>
          <Form form={form} layout="vertical" initialValues={{ vendor: 'OpenAI' }}>
            <Form.Item name="vendor" label={t('configuration.vendorLabel')} rules={[{ required: true, message: t('configuration.vendorRequired') }]}>
              <Select
                options={vendorOptions}
                onChange={() => {
                  setFetchedModels(null)
                  setChatModelPickerOpen(false)
                }}
              />
            </Form.Item>
            <Form.Item name="baseUrl" label={t('configuration.baseUrlLabel')}>
              <Input placeholder={currentVendorMeta?.baseUrlPlaceholder ?? 'https://api.openai.com'} />
            </Form.Item>
            <Form.Item
              name="apiKey"
              label={t('configuration.apiKeyLabel')}
              rules={currentVendorMeta?.apiKeyRequired === false ? [] : [{ required: true, message: t('configuration.apiKeyRequired') }]}
              extra={currentVendorMeta?.apiKeyRequired === false ? t('configuration.apiKeyNotRequired') : undefined}
            >
              <Input
                autoComplete="off"
                placeholder={currentVendorMeta?.apiKeyPlaceholder ?? t('configuration.apiKeyPlaceholderDefault')}
              />
            </Form.Item>
            <Form.Item label={t('configuration.modelLabel')} required>
              <div className="model-picker__row">
                <Form.Item name="modelName" noStyle rules={[{ required: true, message: t('configuration.modelRequired') }]}>
                  <Input placeholder={currentVendorMeta?.modelNamePlaceholder ?? t('configuration.modelPlaceholderDefault')} />
                </Form.Item>
                <Popover
                  trigger="click"
                  placement="bottomRight"
                  open={chatModelPickerOpen && modelOptions.length > 0}
                  onOpenChange={(nextOpen) => {
                    if (!nextOpen) {
                      setChatModelPickerOpen(false)
                    }
                  }}
                  content={(
                    <ModelList
                      models={modelOptions}
                      onSelect={(model) => {
                        form.setFieldValue('modelName', model)
                        setChatModelPickerOpen(false)
                      }}
                    />
                  )}
                >
                  <Button
                    icon={<CloudDownloadOutlined />}
                    loading={fetchingModels}
                    onClick={() => void handleFetchModels()}
                  >
                    {t('configuration.fetchModels')}
                  </Button>
                </Popover>
              </div>
            </Form.Item>
          </Form>
        </div>
        <div hidden={activeConfigTab !== 'embedding'}>
          <Form form={embeddingForm} layout="vertical" initialValues={{ vendor: 'Ollama' }}>
            <Form.Item
              name="vendor"
              label={t('configuration.embedding.vendorLabel')}
              rules={[{ required: true, message: t('configuration.embedding.vendorRequired') }]}
            >
              <Select
                options={embeddingVendorOptions}
                onChange={() => {
                  setFetchedEmbeddingModels(null)
                  setEmbeddingModelPickerOpen(false)
                }}
              />
            </Form.Item>
            <Form.Item
              name="baseUrl"
              label={t('configuration.embedding.baseUrlLabel')}
              extra={t('configuration.embedding.baseUrlHint')}
            >
              <Input placeholder={embeddingBaseUrlPlaceholder} />
            </Form.Item>
            <Form.Item
              name="apiKey"
              label={t('configuration.embedding.apiKeyLabel')}
              rules={embeddingVendorValue === 'OpenAI'
                ? [{ required: true, message: t('configuration.embedding.apiKeyRequired') }]
                : []}
            >
              <Input
                autoComplete="off"
                placeholder={embeddingApiKeyPlaceholder}
              />
            </Form.Item>
            <Form.Item
              label={t('configuration.embedding.modelLabel')}
              extra={t('configuration.embedding.modelHint')}
            >
              <div className="model-picker__row">
                <Form.Item name="modelName" noStyle>
                  <Input allowClear placeholder={t('configuration.embedding.modelPlaceholder')} />
                </Form.Item>
                <Popover
                  trigger="click"
                  placement="bottomRight"
                  open={embeddingModelPickerOpen && embeddingModelOptions.length > 0}
                  onOpenChange={(nextOpen) => {
                    if (!nextOpen) {
                      setEmbeddingModelPickerOpen(false)
                    }
                  }}
                  content={(
                    <ModelList
                      models={embeddingModelOptions}
                      onSelect={(model) => {
                        embeddingForm.setFieldValue('modelName', model)
                        setEmbeddingModelPickerOpen(false)
                      }}
                    />
                  )}
                >
                  <Button
                    icon={<CloudDownloadOutlined />}
                    loading={fetchingEmbeddingModels}
                    onClick={() => void handleFetchEmbeddingModels()}
                  >
                    {t('configuration.fetchModels')}
                  </Button>
                </Popover>
              </div>
            </Form.Item>
            <Form.Item
              name="dimensions"
              label={t('configuration.embedding.dimensionsLabel')}
              extra={t('configuration.embedding.dimensionsHint')}
            >
              <InputNumber
                min={1}
                precision={0}
                style={{ width: '100%' }}
                placeholder={t('configuration.embedding.dimensionsPlaceholder')}
              />
            </Form.Item>
          </Form>
        </div>
      </Spin>
    </ResponsiveModal>
  )
}

function ModelList({ models, onSelect }: { models: string[]; onSelect: (model: string) => void }) {
  const { t } = useTranslation('ai')
  const [filter, setFilter] = useState('')

  const filtered = useMemo(() => {
    if (!filter.trim()) return models
    const keyword = filter.toLowerCase()
    return models.filter((m) => m.toLowerCase().includes(keyword))
  }, [models, filter])

  return (
    <div className="model-picker-popover">
      <Input
        size="small"
        placeholder={t('modelList.searchPlaceholder')}
        value={filter}
        onChange={(e) => setFilter(e.target.value)}
        allowClear
        className="model-picker-popover__search"
      />
      <div className="model-picker-popover__list">
        {filtered.length === 0 ? (
          <Text type="secondary" className="model-picker-popover__empty">{t('modelList.noMatch')}</Text>
        ) : (
          filtered.map((model) => (
            <button
              type="button"
              key={model}
              className="model-picker-popover__item"
              onClick={() => onSelect(model)}
            >
              {model}
            </button>
          ))
        )}
      </div>
    </div>
  )
}
