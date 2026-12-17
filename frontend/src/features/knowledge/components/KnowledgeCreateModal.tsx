import { App, Button, Form, Input, Select, Space } from 'antd'
import { useState } from 'react'
import { useTranslation } from 'react-i18next'
import { ResponsiveModal } from '../../../components/shared/ResponsiveModal'
import { createKnowledgeBase } from '../api/knowledgeApi'
import { KNOWLEDGE_DEFAULT_MODAL_WIDTH, KNOWLEDGE_NAME_MAX_LENGTH } from '../constants'
import type { KnowledgeBase, KnowledgeType } from '../types'

interface CreateFormValues {
  name: string
  type: KnowledgeType
  description?: string
}

interface KnowledgeCreateModalProps {
  open: boolean
  onClose: () => void
  onCreated: (base: KnowledgeBase) => void
}

export function KnowledgeCreateModal({ open, onClose, onCreated }: KnowledgeCreateModalProps) {
  const { t } = useTranslation('knowledge')
  const { message } = App.useApp()
  const [form] = Form.useForm<CreateFormValues>()
  const [submitting, setSubmitting] = useState(false)

  function handleClose() {
    if (submitting) {
      return
    }
    form.resetFields()
    onClose()
  }

  async function handleSubmit(values: CreateFormValues) {
    setSubmitting(true)
    try {
      const created = await createKnowledgeBase({
        name: values.name.trim(),
        type: values.type,
        description: values.description?.trim() || undefined,
      })
      void message.success(t('create.success'))
      form.resetFields()
      onCreated(created)
      onClose()
    } catch (error) {
      void message.error(error instanceof Error ? error.message : t('create.failed'))
    } finally {
      setSubmitting(false)
    }
  }

  return (
    <ResponsiveModal
      open={open}
      title={t('create.title')}
      onCancel={handleClose}
      footer={null}
      width={KNOWLEDGE_DEFAULT_MODAL_WIDTH}
      destroyOnHidden
    >
      <Form
        form={form}
        layout="vertical"
        initialValues={{ type: 'DOCUMENT' }}
        onFinish={(values) => void handleSubmit(values)}
      >
        <Form.Item
          name="name"
          label={t('create.nameLabel')}
          rules={[
            { required: true, whitespace: true, message: t('create.nameRequired') },
            { max: KNOWLEDGE_NAME_MAX_LENGTH, message: t('create.nameMax') },
          ]}
        >
          <Input maxLength={KNOWLEDGE_NAME_MAX_LENGTH} placeholder={t('create.namePlaceholder')} />
        </Form.Item>
        <Form.Item
          name="type"
          label={t('create.typeLabel')}
          rules={[{ required: true, message: t('create.typeRequired') }]}
        >
          <Select
            options={[
              { label: t('create.typeDocument'), value: 'DOCUMENT' },
              { label: t('create.typeCode'), value: 'CODE' },
            ]}
          />
        </Form.Item>
        <Form.Item name="description" label={t('create.descriptionLabel')}>
          <Input.TextArea rows={3} placeholder={t('create.descriptionPlaceholder')} />
        </Form.Item>
        <Space>
          <Button type="primary" htmlType="submit" loading={submitting}>
            {t('create.submit')}
          </Button>
          <Button onClick={handleClose} disabled={submitting}>
            {t('common:actions.cancel')}
          </Button>
        </Space>
      </Form>
    </ResponsiveModal>
  )
}
