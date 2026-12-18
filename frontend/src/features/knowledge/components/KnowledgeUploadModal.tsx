import { DeleteOutlined, ExclamationCircleOutlined, InboxOutlined, PaperClipOutlined } from '@ant-design/icons'
import { Alert, App, Button, Popover, Space, Tag, Typography, Upload, type UploadFile, type UploadProps } from 'antd'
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

  function handleClearFiles() {
    if (submitting) {
      return
    }
    setFileList([])
    setLocalError(null)
  }

  function handleRemoveFile(uid: string) {
    if (submitting) {
      return
    }
    setFileList((current) => current.filter((item) => item.uid !== uid))
    setLocalError(null)
  }

  const hasFiles = fileList.length > 0
  const compactDragger = isDocument && hasFiles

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
          padding: 28,
          boxSizing: 'border-box',
          height: 'clamp(300px, calc(52dvh - 100px), 470px)',
          display: 'flex',
          flexDirection: 'column',
          overflow: 'hidden',
        },
      }}
    >
      <div className={`knowledge-upload ${isDocument ? 'knowledge-upload--documents' : ''}`}>
        <div className="knowledge-upload__field">
          <div className="knowledge-upload__field-header">
            <Text strong>{isDocument ? t('upload.documentLabel') : t('upload.codeLabel')}</Text>
            <Popover
              title={t('upload.notesTitle')}
              trigger={['hover', 'focus']}
              placement="bottomLeft"
              content={(
                <div className="knowledge-upload__notes">
                  <div>{t('upload.limits')}</div>
                  <div>{t('upload.privacy')}</div>
                </div>
              )}
            >
              <Button
                type="text"
                size="small"
                shape="circle"
                className="knowledge-upload__field-icon"
                icon={<ExclamationCircleOutlined />}
                aria-label={t('upload.notesTitle')}
              />
            </Popover>
          </div>
          <Text type="secondary" className="knowledge-upload__hint">
            {isDocument ? t('upload.documentHint') : t('upload.codeHint')}
          </Text>
          <Dragger
            className={`knowledge-upload__dragger${compactDragger ? ' knowledge-upload__dragger--compact' : ''}`}
            accept={isDocument ? KNOWLEDGE_DOCUMENT_ACCEPT : KNOWLEDGE_REPOSITORY_ACCEPT}
            multiple={isDocument}
            maxCount={isDocument ? undefined : 1}
            showUploadList={false}
            beforeUpload={handleBeforeUpload}
            fileList={fileList}
            onChange={handleChange}
          >
            {compactDragger ? null : (
              <p className="ant-upload-drag-icon">
                <InboxOutlined />
              </p>
            )}
            <p className="ant-upload-text">
              {compactDragger ? t('upload.dropzoneMore') : t('upload.dropzoneTitle')}
            </p>
            {compactDragger ? null : (
              <p className="ant-upload-hint">{t('upload.dropzoneHint')}</p>
            )}
          </Dragger>
          {localError ? (
            <Alert type="error" showIcon message={localError} closable onClose={() => setLocalError(null)} />
          ) : null}
        </div>

        <div className="knowledge-upload__files">
          <div className="knowledge-upload__files-head">
            <Text strong>{t('upload.filesTitle')}</Text>
            {hasFiles ? (
              <>
                <Tag color="blue">{t('upload.selectedCount', { count: fileList.length })}</Tag>
                <Button
                  type="link"
                  size="small"
                  className="knowledge-upload__clear"
                  disabled={submitting}
                  onClick={handleClearFiles}
                >
                  {t('upload.clearSelected')}
                </Button>
              </>
            ) : null}
          </div>
          {hasFiles ? (
            <div className="knowledge-upload__file-list" role="list">
              {fileList.map((item) => (
                <div className="knowledge-upload__file-item" role="listitem" key={item.uid}>
                  <PaperClipOutlined className="knowledge-upload__file-icon" />
                  <span className="knowledge-upload__file-name" title={item.name}>
                    {item.name}
                  </span>
                  <Button
                    type="text"
                    size="small"
                    shape="circle"
                    className="knowledge-upload__file-remove"
                    icon={<DeleteOutlined />}
                    disabled={submitting}
                    aria-label={t('upload.removeFile', { name: item.name })}
                    onClick={() => handleRemoveFile(item.uid)}
                  />
                </div>
              ))}
            </div>
          ) : (
            <div className="knowledge-upload__files-empty">{t('upload.filesEmpty')}</div>
          )}
        </div>
      </div>
    </ResponsiveModal>
  )
}
