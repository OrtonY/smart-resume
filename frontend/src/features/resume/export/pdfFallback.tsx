import { Button, Modal } from 'antd'
import i18n from '../../../i18n'
import type { ResumeTemplateDefinition } from '../templateCatalog'
import type { ResumeDetail } from '../types'
import { exportResumePdf } from './pdfExport'

export async function choosePdfFallback(root: HTMLElement, resume: ResumeDetail, templates: ResumeTemplateDefinition[]) {
  const t = (key: string) => i18n.t(`pdfFallback.${key}`, { ns: 'template' })
  const choice = await new Promise<'print' | 'image' | 'cancel'>(resolve => {
    const choose = (option: 'print' | 'image' | 'cancel') => { modal.destroy(); resolve(option) }
    const modal = Modal.info({
      title: t('title'),
      content: t('detail'),
      onCancel: () => resolve('cancel'),
      footer: <>
        <Button onClick={() => choose('cancel')}>{t('cancel')}</Button>
        <Button onClick={() => choose('image')}>{t('image')}</Button>
        <Button type="primary" onClick={() => choose('print')}>{t('print')}</Button>
      </>,
    })
  })
  if (choice === 'image') await exportResumePdf(root, resume.title)
  if (choice !== 'print') return choice
  const frame = document.createElement('iframe')
  frame.title = t('print')
  frame.style.cssText = 'position:fixed;left:-200vw;top:0;width:1280px;height:900px;border:0'
  const loaded = new Promise<void>((resolve, reject) => {
    frame.onload = () => resolve()
    frame.onerror = () => reject(new Error(t('failed')))
  })
  frame.src = '/export.html'
  document.body.appendChild(frame)
  try {
    await loaded
    const output = frame.contentWindow
    if (!output?.smartResumeExportRender) throw new Error(t('failed'))
    await output.smartResumeExportRender({ resume, templates, language: i18n.language.startsWith('zh') ? 'zh-CN' : 'en-US' })
    output.document.title = resume.title
    output.addEventListener('afterprint', () => frame.remove(), { once: true })
    output.focus()
    output.print()
  } catch (error) {
    frame.remove()
    throw error
  }
  return choice
}
