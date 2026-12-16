import { CloudDownloadOutlined, CopyOutlined, ReloadOutlined } from '@ant-design/icons'
import { Alert, App, Button, Space, Typography } from 'antd'
import { useCallback, useEffect, useRef, useState } from 'react'
import type { CSSProperties } from 'react'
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
// Single-line inline alerts match the default 32px Ant Design button height next to them.
const INLINE_ALERT_STYLE: CSSProperties = { padding: '4px 12px' }

function errorMessage(error: unknown, fallback: string) {
  return error instanceof Error && error.message ? error.message : fallback
}

export function VersionUpdateCard() {
  const { message, modal } = App.useApp()
  const { t } = useTranslation('system')

  const [versionInfo, setVersionInfo] = useState<UpdateVersionInfo | null>(null)
  const [loadingVersion, setLoadingVersion] = useState(true)
  const [versionError, setVersionError] = useState<string | null>(null)

  const [checking, setChecking] = useState(false)
  const [checkResult, setCheckResult] = useState<UpdateCheckResponse | null>(null)
  const [checkError, setCheckError] = useState<string | null>(null)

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
  const statusAlertType =
    status?.state === 'succeeded'
      ? 'success'
      : status?.state === 'failed' || status?.state === 'rolled_back'
        ? 'error'
        : 'info'

  return (
    <div style={{ borderTop: '1px solid rgba(20, 33, 61, 0.08)', paddingTop: 16 }}>
      <Space direction={'vertical'} size={12} style={{ width: '100%' }}>
        <Space align={'center'} size={8}>
          <CloudDownloadOutlined />
          <Text strong>{t('update.title')}</Text>
        </Space>

        <div>
          <Text type={'secondary'}>{t('update.currentVersion')}: </Text>
          <Text strong>{loadingVersion ? '...' : versionInfo?.version ?? '-'}</Text>
          {versionInfo?.buildTime ? (
            <Text type={'secondary'}> ({t('update.buildTime', { time: versionInfo.buildTime })})</Text>
          ) : null}
        </div>

        {versionError ? <Alert type={'error'} showIcon message={versionError} /> : null}

        <div style={{ display: 'flex', alignItems: 'flex-start', gap: 12, width: '100%', minWidth: 0 }}>
          <Button
            icon={<ReloadOutlined />}
            loading={checking}
            style={{ flexShrink: 0 }}
            onClick={() => void handleCheck()}
          >
            {checking ? t('update.checking') : t('update.checkButton')}
          </Button>

          <div style={{ flex: '1 1 0', minWidth: 0 }}>
            {checkError ? (
              <Alert type={'error'} showIcon message={checkError} style={INLINE_ALERT_STYLE} />
            ) : null}

            {checkResult && !checkResult.updateAvailable ? (
              <Alert
                type={'success'}
                showIcon
                message={t('update.upToDate', { version: checkResult.currentVersion })}
                style={INLINE_ALERT_STYLE}
              />
            ) : null}

            {checkResult && checkResult.updateAvailable ? (
              <Alert
                type={'info'}
                showIcon
                message={t('update.updateAvailable', { version: checkResult.latestVersion })}
                description={
                  <Space direction={'vertical'} size={8} style={{ width: '100%' }}>
                    {checkResult.publishedAt ? (
                      <Text type={'secondary'}>
                        {t('update.publishedAt', { time: checkResult.publishedAt })}
                      </Text>
                    ) : null}
                    {checkResult.releaseNotes ? (
                      <div>
                        <Text strong>{t('update.releaseNotes')}</Text>
                        <div style={{ whiteSpace: 'pre-wrap', overflowWrap: 'anywhere', marginTop: 4 }}>
                          {checkResult.releaseNotes}
                        </div>
                      </div>
                    ) : (
                      <Text type={'secondary'}>{t('update.noReleaseNotes')}</Text>
                    )}
                    {checkResult.releaseUrl ? (
                      <a
                        href={checkResult.releaseUrl}
                        target={'_blank'}
                        rel={'noopener noreferrer'}
                        style={{ overflowWrap: 'anywhere' }}
                      >
                        {t('update.releaseLink')}
                      </a>
                    ) : null}
                    <div>
                      <Button
                        type={'primary'}
                        loading={requesting}
                        onClick={() => handleUpdateClick()}
                      >
                        {t('update.updateButton')}
                      </Button>
                    </div>
                  </Space>
                }
              />
            ) : null}
          </div>
        </div>

        {requestError ? <Alert type={'error'} showIcon message={requestError} /> : null}

        {requestResult?.mode === 'manual' && requestResult.command ? (
          <Alert
            type={'warning'}
            showIcon
            message={t('update.manual.title')}
            description={
              <Space direction={'vertical'} size={8} style={{ width: '100%' }}>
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
              </Space>
            }
          />
        ) : null}

        {statusError ? <Alert type={'error'} showIcon message={statusError} /> : null}

        {showStatusSection && status ? (
          <Alert
            type={statusAlertType}
            showIcon
            message={`${t('update.updater.title')}: ${stateLabel(status.state)}`}
            description={
              <Space direction={'vertical'} size={4} style={{ width: '100%' }}>
                {status.targetVersion ? (
                  <Text>{t('update.updater.targetVersion', { version: status.targetVersion })}</Text>
                ) : null}
                {status.message ? (
                  <div style={{ whiteSpace: 'pre-wrap' }}>{status.message}</div>
                ) : null}
                {status.startedAt ? (
                  <Text type={'secondary'}>
                    {status.finishedAt
                      ? `${status.startedAt} → ${status.finishedAt}`
                      : status.startedAt}
                  </Text>
                ) : null}
                {status.pending || !TERMINAL_STATES.includes(status.state) ? (
                  <Text type={'secondary'}>{t('update.updater.pendingHint')}</Text>
                ) : null}
                {status.state === 'failed' || status.state === 'rolled_back' ? (
                  <Text type={'secondary'}>{t('update.updater.failureHint')}</Text>
                ) : null}
              </Space>
            }
          />
        ) : null}
      </Space>
    </div>
  )
}
