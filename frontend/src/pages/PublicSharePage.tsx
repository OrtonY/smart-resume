import { Button, Card, Dropdown, Form, Input, Result, Spin, message } from 'antd'
import { DownloadOutlined, LockOutlined } from '@ant-design/icons'
import { useCallback, useEffect, useRef, useState } from 'react'
import { useTranslation } from 'react-i18next'
import { useParams } from 'react-router-dom'
import { EmptyPreview, ResumePreview } from '../features/resume/components/ResumePreview'
import { getPublicShare, getPublicShareAccess, verifySharePassword } from '../features/resume/api/resumeApi'
import { exportShareDocx } from '../features/resume/export/docxExport'
import { choosePdfFallback } from '../features/resume/export/pdfFallback'
import { FinalPdfPreview } from '../features/resume/components/FinalPdfPreview'
import { exportSharePdf, fetchSharePdf } from '../features/resume/export/serverPdfExport'
import { useResumeTemplateCatalog } from '../features/resume/hooks/useResumeTemplateCatalog'
import type { ResumeDetail } from '../features/resume/types'

const SHARE_TOKEN_KEY_PREFIX = 'smart-resume-share-token:'
const SHARE_AUTH_ERROR_KEYWORDS = ['password', 'token', 'share token', '\u5bc6\u7801', '\u4ee4\u724c']

function getShareToken(shareCode: string): string | undefined {
  return sessionStorage.getItem(`${SHARE_TOKEN_KEY_PREFIX}${shareCode}`) || undefined
}

function setShareToken(shareCode: string, token: string) {
  sessionStorage.setItem(`${SHARE_TOKEN_KEY_PREFIX}${shareCode}`, token)
}

function clearShareToken(shareCode: string) {
  sessionStorage.removeItem(`${SHARE_TOKEN_KEY_PREFIX}${shareCode}`)
}

type PublicSharePageState =
  | { status: 'loading' }
  | { status: 'password' }
  | { status: 'ready'; resume: ResumeDetail }
  | { status: 'error'; message: string }

function isShareAuthError(messageText: string) {
  const normalizedMessage = messageText.toLowerCase()
  return SHARE_AUTH_ERROR_KEYWORDS.some((keyword) => normalizedMessage.includes(keyword))
}

export function PublicSharePage() {
  const { shareCode = '' } = useParams()
  const { t } = useTranslation('share')
  const [pageState, setPageState] = useState<PublicSharePageState>({ status: 'loading' })
  const [verifying, setVerifying] = useState(false)
  const [downloadingDocx, setDownloadingDocx] = useState(false)
  const [downloadingPdf, setDownloadingPdf] = useState(false)
  const [messageApi, contextHolder] = message.useMessage()
  const exportPreviewRef = useRef<HTMLDivElement | null>(null)
  const { templates } = useResumeTemplateCatalog({ scope: 'public' })
  const resume = pageState.status === 'ready' ? pageState.resume : null
  const resolvedTemplate = resume?.resolvedTemplate
  const previewTemplates = resolvedTemplate
    ? [resolvedTemplate, ...templates.filter(template => template.key !== resolvedTemplate.key)]
    : templates

  const loadProtectedShare = useCallback(async (token?: string) => {
    const shareToken = token || getShareToken(shareCode)
    return getPublicShare(shareCode, shareToken)
  }, [shareCode])

  const initializePage = useCallback(async () => {
    setPageState({ status: 'loading' })

    try {
      const accessInfo = await getPublicShareAccess(shareCode)
      if (accessInfo.hasPassword) {
        const cachedToken = getShareToken(shareCode)
        if (!cachedToken) {
          setPageState({ status: 'password' })
          return
        }

        try {
          const sharedResume = await loadProtectedShare(cachedToken)
          setPageState({ status: 'ready', resume: sharedResume })
          return
        } catch (error) {
          const msg = error instanceof Error ? error.message : t('page.loadFailed')
          if (isShareAuthError(msg)) {
            clearShareToken(shareCode)
            setPageState({ status: 'password' })
            return
          }

          setPageState({ status: 'error', message: t('notFound.subtitle') })
          return
        }
      }

      const sharedResume = await getPublicShare(shareCode)
      setPageState({ status: 'ready', resume: sharedResume })
    } catch {
      setPageState({ status: 'error', message: t('notFound.subtitle') })
    }
  }, [loadProtectedShare, shareCode, t])

  useEffect(() => {
    const timeoutId = window.setTimeout(() => {
      void initializePage()
    }, 0)

    return () => window.clearTimeout(timeoutId)
  }, [initializePage])

  const handlePasswordSubmit = async (values: { password: string }) => {
    setVerifying(true)
    try {
      const { token } = await verifySharePassword(shareCode, values.password)
      setShareToken(shareCode, token)
      const sharedResume = await loadProtectedShare(token)
      setPageState({ status: 'ready', resume: sharedResume })
    } catch (error) {
      const msg = error instanceof Error ? error.message : t('page.verifyFailed')
      if (isShareAuthError(msg)) {
        clearShareToken(shareCode)
        setPageState({ status: 'password' })
      }
      void messageApi.error(msg)
    } finally {
      setVerifying(false)
    }
  }

  if (pageState.status === 'password') {
    return (
      <div className="public-share-page public-share-page--password">
        {contextHolder}
        <Card className="auth-card public-share-page__password-card" bordered={false}>
          <LockOutlined style={{ fontSize: 48, color: '#1677ff', marginBottom: 16 }} />
          <h2 style={{ marginBottom: 8 }}>{t('passwordGate.title')}</h2>
          <p style={{ color: '#666', marginBottom: 24 }}>{t('passwordGate.subtitle')}</p>
          <Form onFinish={handlePasswordSubmit} layout="vertical">
            <Form.Item name="password" rules={[{ required: true, message: t('passwordGate.passwordRequired') }]}>
              <Input.Password placeholder={t('passwordGate.passwordPlaceholder')} size="large" autoFocus />
            </Form.Item>
            <Form.Item>
              <Button type="primary" htmlType="submit" loading={verifying} block size="large">
                {t('passwordGate.verifyButton')}
              </Button>
            </Form.Item>
          </Form>
        </Card>
      </div>
    )
  }

  async function handleDownloadPdf() {
    if (!resume || downloadingPdf) return
    setDownloadingPdf(true)
    try {
      try {
        const shareToken = getShareToken(shareCode)
        await exportSharePdf(shareCode, resume.title, shareToken)
      } catch {
        if (!exportPreviewRef.current) {
          throw new Error(t('page.downloadFailed'))
        }

        const choice = await choosePdfFallback(exportPreviewRef.current, resume, previewTemplates)
        if (choice !== 'image') return
      }

      void messageApi.success(t('page.downloadStarted'))
    } catch (error) {
      void messageApi.error(error instanceof Error ? error.message : t('page.downloadFailed'))
    } finally {
      setDownloadingPdf(false)
    }
  }

  async function handleDownloadDocx() {
    if (!resume || downloadingDocx) return
    setDownloadingDocx(true)
    try {
      const shareToken = getShareToken(shareCode)
      await exportShareDocx(shareCode, resume.title, shareToken)
      void messageApi.success(t('page.downloadDocxStarted'))
      void messageApi.info(t('page.downloadDocxStyleNotice'))
    } catch (error) {
      void messageApi.error(error instanceof Error ? error.message : t('page.downloadDocxFailed'))
    } finally {
      setDownloadingDocx(false)
    }
  }

  return (
    <div className="public-share-page">
      {contextHolder}
      <Card className="public-share-page__card" bordered={false}>
        {pageState.status === 'loading' ? (
          <div className="full-page-center" style={{ minHeight: 320 }}>
            <Spin size="large" tip={t('page.loading')} />
          </div>
        ) : pageState.status === 'ready' ? (
          <>
            <div style={{ marginBottom: 12, textAlign: 'right' }}>
              <FinalPdfPreview title={pageState.resume.title} load={() => fetchSharePdf(shareCode, getShareToken(shareCode))} />
              <Dropdown
                trigger={['click']}
                menu={{
                  items: [
                    {
                      key: 'pdf',
                      label: t('page.downloadPdf'),
                      icon: <DownloadOutlined />,
                      disabled: downloadingPdf,
                      onClick: () => void handleDownloadPdf(),
                    },
                    {
                      key: 'docx',
                      label: t('page.downloadWord'),
                      icon: <DownloadOutlined />,
                      disabled: downloadingDocx,
                      onClick: () => void handleDownloadDocx(),
                    },
                  ],
                }}
              >
                <Button icon={<DownloadOutlined />} loading={downloadingPdf || downloadingDocx}>
                  {t('page.download')}
                </Button>
              </Dropdown>
            </div>
            <ResumePreview resume={pageState.resume} templates={previewTemplates} previewMode="a4-paged" />
            <div className="resume-export-source" ref={exportPreviewRef} aria-hidden="true">
              <ResumePreview resume={pageState.resume} templates={previewTemplates} previewMode="a4-paged" />
            </div>
          </>
        ) : (
          <Result status="404" title={t('notFound.title')} subTitle={pageState.message || t('notFound.subtitle')} />
        )}

        {pageState.status === 'error' ? <EmptyPreview /> : null}
      </Card>
    </div>
  )
}
