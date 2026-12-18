import {
  ArrowUpOutlined,
  CheckCircleOutlined,
  CloudDownloadOutlined,
  CopyOutlined,
  ExclamationCircleOutlined,
  ReloadOutlined,
  SyncOutlined,
} from '@ant-design/icons'
import { App, Button, Popover, Space, theme, Typography } from 'antd'
import { useCallback, useEffect, useRef, useState } from 'react'
import type { ReactNode } from 'react'
import { useTranslation } from 'react-i18next'
import { copyToClipboard } from '../../../lib/copyToClipboard'
import { checkForUpdate, getUpdateStatus, getUpdateVersion, requestUpdate } from '../api/systemApi'
import type {
  UpdateCheckResponse,
  UpdateRequestResponse,
  UpdateStatusResponse,
  UpdateVersionInfo,
} from '../types'

const { Text } = Typography
const POLL_INTERVAL_MS = 2000
const MAX_POLL_ATTEMPTS = 150
const TERMINAL_STATES = ['succeeded', 'failed', 'rolled_back']
const POPOVER_TRIGGER: ('hover' | 'focus')[] = ['hover', 'focus']

function errorMessage(error: unknown, fallback: string) {
  return error instanceof Error && error.message ? error.message : fallback
}

export function VersionUpdateCard() {
  const { message, modal } = App.useApp()
  const { t } = useTranslation('system')
  const { token } = theme.useToken()

  const [versionInfo, setVersionInfo] = useState<UpdateVersionInfo | null>(null)
  const [loadingVersion, setLoadingVersion] = useState(true)
  const [versionError, setVersionError] = useState<string | null>(null)

  const [checking, setChecking] = useState(false)
  const [checkResult, setCheckResult] = useState<UpdateCheckResponse | null>(null)
  const [checkError, setCheckError] = useState<string | null>(null)
  const [checkPopoverOpen, setCheckPopoverOpen] = useState(false)

  const [requesting, setRequesting] = useState(false)
  const [requestError, setRequestError] = useState<string | null>(null)
  const [requestResult, setRequestResult] = useState<UpdateRequestResponse | null>(null)

  const [status, setStatus] = useState<UpdateStatusResponse | null>(null)
  const [statusError, setStatusError] = useState<string | null>(null)
  const pollingRef = useRef<number | null>(null)

  const stopPolling = useCallback(() => {
    if (pollingRef.current !== null) {
      window.clearInterval(pollingRef.current)
      pollingRef.current = null
    }
  }, [])

  useEffect(() => {
    let cancelled = false
    getUpdateVersion()
      .then((info) => {
        if (cancelled) {
          return
        }
        setVersionInfo(info)
        setVersionError(null)
      })
      .catch((error: unknown) => {
        if (cancelled) {
          return
        }
        setVersionError(errorMessage(error, t('update.messages.versionFailed')))
      })
      .finally(() => {
        if (!cancelled) {
          setLoadingVersion(false)
        }
      })
    getUpdateStatus()
      .then((nextStatus) => {
        if (!cancelled) {
          setStatus(nextStatus)
        }
      })
      .catch(() => {
        // Initial status refresh is best effort; the check-version result is still useful.
      })
    return () => {
      cancelled = true
    }
  }, [t])

  useEffect(() => stopPolling, [stopPolling])

  const startPolling = useCallback(
    (requestId: string | null) => {
      stopPolling()
      let attempts = 0
      let inFlight = false

      const poll = async () => {
        if (inFlight) {
          return
        }
        inFlight = true
        attempts += 1
        try {
          const nextStatus = await getUpdateStatus()
          setStatus(nextStatus)
          setStatusError(null)

          const isTerminal = TERMINAL_STATES.includes(nextStatus.state)
          const matchesRequest = !requestId || nextStatus.requestId === requestId
          if (isTerminal && matchesRequest) {
            stopPolling()
            if (nextStatus.state === 'succeeded') {
              void message.success(t('update.messages.succeeded', { version: nextStatus.targetVersion ?? '' }))
            } else if (nextStatus.state === 'rolled_back') {
              void message.warning(t('update.messages.rolledBack'))
            } else {
              void message.error(t('update.messages.failed'))
            }
            return
          }
          if (attempts >= MAX_POLL_ATTEMPTS) {
            stopPolling()
            void message.warning(t('update.updater.pendingHint'))
          }
        } catch (error: unknown) {
          setStatusError(errorMessage(error, t('update.messages.statusFailed')))
        } finally {
          inFlight = false
        }
      }

      void poll()
      pollingRef.current = window.setInterval(() => {
        void poll()
      }, POLL_INTERVAL_MS)
    },
    [message, stopPolling, t],
  )

  async function handleCheck() {
    setChecking(true)
    setCheckError(null)
    try {
      const result = await checkForUpdate(true)
      setCheckResult(result)
    } catch (error: unknown) {
      const text = errorMessage(error, t('update.messages.checkFailed'))
      setCheckResult(null)
      setCheckError(text)
      void message.error(text)
    } finally {
      setChecking(false)
    }
  }

  async function handleRequestUpdate(version: string) {
    setRequesting(true)
    setRequestError(null)
    setRequestResult(null)
    try {
      const result = await requestUpdate(version)
      setRequestResult(result)
      if (result.mode === 'updater') {
        setStatus({
          mode: 'updater',
          pending: true,
          state: 'requested',
          targetVersion: result.version,
          previousVersion: null,
          message: null,
          startedAt: null,
          finishedAt: null,
          requestId: result.requestId,
        })
        void message.info(t('update.updater.started'))
        startPolling(result.requestId)
      }
    } catch (error: unknown) {
      const text = errorMessage(error, t('update.messages.requestFailed'))
      setRequestError(text)
      void message.error(text)
    } finally {
      setRequesting(false)
    }
  }

  function handleUpdateClick() {
    if (!checkResult || !checkResult.updateAvailable) {
      return
    }
    const version = checkResult.latestVersion
    setCheckPopoverOpen(false)
    modal.confirm({
      title: t('update.confirm.title', { version }),
      content: (
        <div style={{ whiteSpace: 'pre-wrap' }}>{t('update.confirm.content', { version })}</div>
      ),
      okText: t('update.confirm.ok'),
      cancelText: t('update.confirm.cancel'),
      onOk: () => handleRequestUpdate(version),
    })
  }

  async function handleCopyCommand(command: string) {
    const copied = await copyToClipboard(command)
    if (copied) {
      void message.success(t('update.manual.copied'))
    } else {
      void message.error(t('update.manual.copyFailed'))
    }
  }

  function stateLabel(state: string) {
    return t(`update.states.${state}`, { defaultValue: state })
  }

  const showStatusSection =
    status !== null &&
    (status.pending || status.state !== 'idle' || requestResult?.mode === 'updater')
  const statusInProgress =
    requesting || (status !== null && (status.pending || !TERMINAL_STATES.includes(status.state)))
  const hasStatusError =
    Boolean(versionError || requestError || statusError) ||
    status?.state === 'failed' ||
    status?.state === 'rolled_back'
  const showManualCommand = requestResult?.mode === 'manual' && Boolean(requestResult.command)
  const showStatusIcon = hasStatusError || showManualCommand || showStatusSection || requesting

  let statusIcon: ReactNode = <SyncOutlined spin={statusInProgress} />
  let statusIconColor = token.colorPrimary
  if (hasStatusError) {
    statusIcon = <ExclamationCircleOutlined />
    statusIconColor = token.colorError
  } else if (status?.state === 'succeeded') {
    statusIcon = <CheckCircleOutlined />
    statusIconColor = token.colorSuccess
  } else if (showManualCommand) {
    statusIcon = <ExclamationCircleOutlined />
    statusIconColor = token.colorWarning
  }

  const statusPopoverContent = (
    <div className="version-update-popover">
      {versionError ? <Text type={'danger'}>{versionError}</Text> : null}
      {requestError ? <Text type={'danger'}>{requestError}</Text> : null}
      {statusError ? <Text type={'danger'}>{statusError}</Text> : null}
      {requesting ? <Text>{t('update.submitting')}</Text> : null}
      {showManualCommand && requestResult?.command ? (
        <div className="version-update-popover__section">
          <Text strong>{t('update.manual.title')}</Text>
          <Text>{t('update.manual.description')}</Text>
          <Space align={'center'} size={8} wrap>
            <Text code>{requestResult.command}</Text>
            <Button
              size={'small'}
              icon={<CopyOutlined />}
              onClick={() => void handleCopyCommand(requestResult.command ?? '')}
            >
              {t('update.manual.copy')}
            </Button>
          </Space>
          <Text type={'secondary'}>{t('update.manual.hint')}</Text>
        </div>
      ) : null}
      {showStatusSection && status ? (
        <div className="version-update-popover__section">
          <Text strong>{`${t('update.updater.title')}: ${stateLabel(status.state)}`}</Text>
          {status.targetVersion ? (
            <Text>{t('update.updater.targetVersion', { version: status.targetVersion })}</Text>
          ) : null}
          {status.message ? (
            <div className="version-update-popover__message">{status.message}</div>
          ) : null}
          {status.startedAt ? (
            <Text type={'secondary'}>
              {status.finishedAt ? `${status.startedAt} → ${status.finishedAt}` : status.startedAt}
            </Text>
          ) : null}
          {status.pending || !TERMINAL_STATES.includes(status.state) ? (
            <Text type={'secondary'}>{t('update.updater.pendingHint')}</Text>
          ) : null}
          {status.state === 'failed' || status.state === 'rolled_back' ? (
            <Text type={'secondary'}>{t('update.updater.failureHint')}</Text>
          ) : null}
        </div>
      ) : null}
    </div>
  )

  const hasCheckResult = Boolean(checkError || checkResult)
  let checkIcon: ReactNode = <CheckCircleOutlined />
  let checkIconColor = token.colorSuccess
  let checkTitle = ''
  let checkAriaLabel = t('update.resultIconLabel')
  let checkContent: ReactNode = null

  if (checkError) {
    checkIcon = <ExclamationCircleOutlined />
    checkIconColor = token.colorError
    checkTitle = t('update.messages.checkFailed')
    checkAriaLabel = t('update.messages.checkFailed')
    checkContent = (
      <div className="version-update-popover">
        <Text type={'danger'}>{checkError}</Text>
      </div>
    )
  } else if (checkResult && !checkResult.updateAvailable) {
    checkIcon = <CheckCircleOutlined />
    checkIconColor = token.colorSuccess
    checkTitle = t('update.upToDate', { version: checkResult.currentVersion })
    checkAriaLabel = checkTitle
    checkContent = (
      <div className="version-update-popover">
        <Text>{t('update.upToDate', { version: checkResult.currentVersion })}</Text>
      </div>
    )
  } else if (checkResult && checkResult.updateAvailable) {
    checkIcon = <ArrowUpOutlined />
    checkIconColor = token.colorWarning
    checkTitle = t('update.updateAvailable', { version: checkResult.latestVersion })
    checkAriaLabel = checkTitle
    checkContent = (
      <div className="version-update-popover">
        {checkResult.publishedAt ? (
          <Text type={'secondary'}>
            {t('update.publishedAt', { time: checkResult.publishedAt })}
          </Text>
        ) : null}
        {checkResult.releaseNotes ? (
          <div className="version-update-popover__section">
            <Text strong>{t('update.releaseNotes')}</Text>
            <div className="version-update-popover__notes">{checkResult.releaseNotes}</div>
          </div>
        ) : (
          <Text type={'secondary'}>{t('update.noReleaseNotes')}</Text>
        )}
        {checkResult.releaseUrl ? (
          <a
            href={checkResult.releaseUrl}
            target={'_blank'}
            rel={'noopener noreferrer'}
            className="version-update-popover__link"
          >
            {t('update.releaseLink')}
          </a>
        ) : null}
        <div className="version-update-popover__actions">
          <Button type={'primary'} loading={requesting} onClick={() => handleUpdateClick()}>
            {t('update.updateButton')}
          </Button>
        </div>
      </div>
    )
  }

  return (
    <div style={{ borderTop: '1px solid rgba(20, 33, 61, 0.08)', paddingTop: 16 }}>
      <Space direction={'vertical'} size={12} style={{ width: '100%' }}>
        <Space align={'center'} size={8}>
          <CloudDownloadOutlined />
          <Text strong>{t('update.title')}</Text>
        </Space>

        <div className="version-update-card__row">
          <div className="version-update-card__version">
            <Text type={'secondary'}>{t('update.currentVersion')}: </Text>
            <Text strong>{loadingVersion ? '...' : versionInfo?.version ?? '-'}</Text>
            {versionInfo?.buildTime ? (
              <Text type={'secondary'}> ({t('update.buildTime', { time: versionInfo.buildTime })})</Text>
            ) : null}
          </div>
          {showStatusIcon ? (
            <Popover
              title={t('update.statusTitle')}
              content={statusPopoverContent}
              trigger={POPOVER_TRIGGER}
              placement={'bottomLeft'}
            >
              <Button
                type={'text'}
                size={'small'}
                shape={'circle'}
                className={'version-update-card__icon'}
                icon={statusIcon}
                style={{ color: statusIconColor }}
                aria-label={t('update.statusIconLabel')}
              />
            </Popover>
          ) : null}
        </div>

        <div className="version-update-card__row">
          <Button
            icon={<ReloadOutlined />}
            loading={checking}
            onClick={() => void handleCheck()}
          >
            {checking ? t('update.checking') : t('update.checkButton')}
          </Button>
          {hasCheckResult ? (
            <Popover
              title={checkTitle}
              content={checkContent}
              trigger={POPOVER_TRIGGER}
              placement={'bottomLeft'}
              open={checkPopoverOpen}
              onOpenChange={setCheckPopoverOpen}
            >
              <Button
                type={'text'}
                size={'small'}
                shape={'circle'}
                className={'version-update-card__icon'}
                icon={checkIcon}
                style={{ color: checkIconColor }}
                aria-label={checkAriaLabel}
              />
            </Popover>
          ) : null}
        </div>
      </Space>
    </div>
  )
}
