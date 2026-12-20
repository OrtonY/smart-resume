import { Button, message } from 'antd'
import { useEffect, useState } from 'react'
import { useTranslation } from 'react-i18next'
import { ResponsiveModal } from '../../../components/shared/ResponsiveModal'
import { createExportFilename } from '../export/fileDownload'

export function FinalPdfPreview({ load, title, disabled }: {
  load: () => Promise<Blob>
  title: string
  disabled?: boolean
}) {
  const { t } = useTranslation('template')
  const [busy, setBusy] = useState(false)
  const [url, setUrl] = useState('')
  const [messageApi, holder] = message.useMessage()
  useEffect(() => () => { if (url) URL.revokeObjectURL(url) }, [url])

  async function open() {
    setBusy(true)
    try {
      setUrl(URL.createObjectURL(await load()))
    } catch (error) {
      void messageApi.error(error instanceof Error ? error.message : t('pdfFallback.failed'))
    } finally {
      setBusy(false)
    }
  }
  return <>
    {holder}
    <Button disabled={disabled} loading={busy} onClick={() => void open()}>{t('pdfFallback.proof')}</Button>
    <ResponsiveModal open={Boolean(url)} title={t('pdfFallback.proof')} width={960}
      onCancel={() => setUrl('')} destroyOnHidden
      footer={<Button href={url} download={createExportFilename(title, 'pdf')}>{t('pdfFallback.save')}</Button>}>
      {url && <iframe src={url} title={t('pdfFallback.proof')} style={{ width: '100%', height: '70vh', border: 0 }} />}
    </ResponsiveModal>
  </>
}
