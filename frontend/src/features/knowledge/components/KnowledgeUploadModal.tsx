import { InboxOutlined } from '@ant-design/icons'
import { Alert, App, Button, Space, Typography, Upload, type UploadFile, type UploadProps } from 'antd'
import { useState } from 'react'
import { useTranslation } from 'react-i18next'
import { ResponsiveModal } from '../../../components/shared/ResponsiveModal'
import { uploadKnowledgeDocuments, uploadKnowledgeRepository } from '../api/knowledgeApi'
import {
  KNOWLEDGE_DOCUMENT_ACCEPT,
  KNOWLEDGE_DOCUMENT_EXTENSIONS,
  KNOWLEDGE_REPOSITORY_ACCEPT,
  KNOWLEDGE_REPOSITORY_EXTENSION,
  KNOWLEDGE_REPOSITORY_MAX_BYTES,
  KNOWLEDGE_UPLOAD_MODAL_WIDTH,
} from '../constants'
import type { KnowledgeBase } from '../types'

const { Dragger } = Upload
const { Text } = Typography

interface KnowledgeUploadModalProps {
  open: boolean
  base: KnowledgeBase
  onClose: () => void
  onUploaded: (base: KnowledgeBase) => void
}

function getFileExtension(fileName: string) {
  const index = fileName.lastIndexOf('.')
  return index >= 0 ? fileName.slice(index + 1).toLowerCase() : ''
}

export function KnowledgeUploadModal({ open, base, onClose, onUploaded }: KnowledgeUploadModalProps) {
  const { t } = useTranslation('knowledge')
  const { message } = App.useApp()
  const [fileList, setFileList] = useState<UploadFile[]>([])
  const [submitting, setSubmitting] = useState(false)
  const [localError, setLocalError] = useState<string | null>(null)

  const isDocument = base.type === 'DOCUMENT'

  function handleClose() {
    if (submitting) {
      return
    }
    onClose()
  }

  const handleBeforeUpload: UploadProps['beforeUpload'] = (file) => {
    const extension = getFileExtension(file.name)
    if (isDocument) {
      if (!(KNOWLEDGE_DOCUMENT_EXTENSIONS as readonly string[]).includes(extension)) {
        setLocalError(t('upload.unsupportedDocument', { name: file.name }))
        return Upload.LIST_IGNORE
      }
      setLocalError(null)
      return false
    }
    if (extension !== KNOWLEDGE_REPOSITORY_EXTENSION) {
      setLocalError(t('upload.unsupportedCode'))
      return Upload.LIST_IGNORE
    }
    if (file.size > KNOWLEDGE_REPOSITORY_MAX_BYTES) {
      setLocalError(t('upload.codeTooLarge'))
      return Upload.LIST_IGNORE
    }
    setLocalError(null)
    return false
  }

  const handleChange: UploadProps['onChange'] = ({ fileList: nextFileList }) => {
    setFileList(nextFileList)
    setLocalError(null)
  }

  async function handleSubmit() {
    if (submitting) {
      return
    }
    const files: File[] = []
    fileList.forEach((item) => {
      if (item.originFileObj) {
        files.push(item.originFileObj)
      }
    })
    if (files.length === 0) {
      setLocalError(t('upload.noFiles'))
      return
    }

    setSubmitting(true)
    setLocalError(null)
    try {
      if (isDocument) {
        await uploadKnowledgeDocuments(base.id, files)
      } else {
        await uploadKnowledgeRepository(base.id, files[0])
      }
      onUploaded(base)
      void message.success(t('upload.success'))
    } catch (error) {
      setLocalError(error instanceof Error ? error.message : t('upload.failed'))
    } finally {
      setSubmitting(false)
    }
  }

  const footer = (
    <Space wrap>
      <Button onClick={handleClose} disabled={submitting}>
        {t('common:actions.cancel')}
      </Button>
      <Button type="primary" loading={submitting} onClick={() => void handleSubmit()}>
        {t('upload.submit')}
      </Button>
    </Space>
  )

  return (
    <ResponsiveModal
      open={open}
      title={t('upload.title', { name: base.name })}
      onCancel={handleClose}
      footer={footer}
      mobileFooter={footer}
      width={KNOWLEDGE_UPLOAD_MODAL_WIDTH}
      destroyOnHidden
      styles={{
        body: {
          padding: 20,
          maxHeight: 'min(68vh, calc(100dvh - 240px))',
          overflowY: 'auto',
        },
      }}
    >
      <div className="knowledge-upload">
        <div className="knowledge-upload__field">
          <Text strong>{isDocument ? t('upload.documentLabel') : t('upload.codeLabel')}</Text>
          <Text type="secondary" className="knowledge-upload__hint">
            {isDocument ? t('upload.documentHint') : t('upload.codeHint')}
          </Text>
          <Dragger
            accept={isDocument ? KNOWLEDGE_DOCUMENT_ACCEPT : KNOWLEDGE_REPOSITORY_ACCEPT}
            multiple={isDocument}
            maxCount={isDocument ? undefined : 1}
            beforeUpload={handleBeforeUpload}
            fileList={fileList}
            onChange={handleChange}
          >
            <p className="ant-upload-drag-icon">
              <InboxOutlined />
            </p>
            <p className="ant-upload-text">{t('upload.dropzoneTitle')}</p>
            <p className="ant-upload-hint">{t('upload.dropzoneHint')}</p>
          </Dragger>
        </div>

        {localError ? (
          <Alert type="error" showIcon message={localError} closable onClose={() => setLocalError(null)} />
        ) : null}

        <Alert
          type="info"
          showIcon
          message={t('upload.notesTitle')}
          description={(
            <div className="knowledge-upload__notes">
              <div>{t('upload.limits')}</div>
              <div>{t('upload.privacy')}</div>
            </div>
          )}
        />
      </div>
    </ResponsiveModal>
  )
}
