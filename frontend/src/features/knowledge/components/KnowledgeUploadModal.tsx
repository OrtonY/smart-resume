import { InboxOutlined } from '@ant-design/icons'
import { Alert, App, Button, Space, Typography, Upload, type UploadFile, type UploadProps } from 'antd'
import { useState } from 'react'
import { useTranslation } from 'react-i18next'
import { ResponsiveModal } from '../../../components/shared/ResponsiveModal'
import { uploadKnowledgeDocuments, uploadKnowledgeRepository } from '../api/knowledgeApi'
import {
  KNOWLEDGE_DEFAULT_MODAL_WIDTH,
  KNOWLEDGE_DOCUMENT_ACCEPT,
  KNOWLEDGE_DOCUMENT_EXTENSIONS,
  KNOWLEDGE_REPOSITORY_ACCEPT,
  KNOWLEDGE_REPOSITORY_EXTENSION,
  KNOWLEDGE_REPOSITORY_MAX_BYTES,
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
        void message.error(t('upload.unsupportedDocument', { name: file.name }))
        return Upload.LIST_IGNORE
      }
      return false
    }
    if (extension !== KNOWLEDGE_REPOSITORY_EXTENSION) {
      void message.error(t('upload.unsupportedCode'))
      return Upload.LIST_IGNORE
    }
    if (file.size > KNOWLEDGE_REPOSITORY_MAX_BYTES) {
      void message.error(t('upload.codeTooLarge'))
      return Upload.LIST_IGNORE
    }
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
      void message.success(t('upload.success'))
      onUploaded(base)
    } catch (error) {
      void message.error(error instanceof Error ? error.message : t('upload.failed'))
    } finally {
      setSubmitting(false)
    }
  }

  return (
    <ResponsiveModal
      open={open}
      title={t('upload.title', { name: base.name })}
      onCancel={handleClose}
      footer={null}
      width={KNOWLEDGE_DEFAULT_MODAL_WIDTH}
      destroyOnHidden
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

        <Alert
          type="info"
          showIcon
          message={t('upload.limitsTitle')}
          description={t('upload.limits')}
        />
        <Alert
          type="warning"
          showIcon
          message={t('upload.privacyTitle')}
          description={t('upload.privacy')}
        />

        {localError ? <Alert type="error" showIcon message={localError} /> : null}

        <Space>
          <Button type="primary" loading={submitting} onClick={() => void handleSubmit()}>
            {t('upload.submit')}
          </Button>
          <Button onClick={handleClose} disabled={submitting}>
            {t('common:actions.cancel')}
          </Button>
        </Space>
      </div>
    </ResponsiveModal>
  )
}
