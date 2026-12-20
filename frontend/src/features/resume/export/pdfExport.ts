import i18n from '../../../i18n'
import { createExportFilename, downloadBlob } from './fileDownload'

const A4_WIDTH_MM = 210
const A4_HEIGHT_MM = 297

export async function exportResumePdf(previewRoot: HTMLElement, title: string) {
  const [{ toSvg, getFontEmbedCSS }, { jsPDF }] = await Promise.all([
    import('html-to-image'),
    import('jspdf'),
  ])
  const pages = Array.from(previewRoot.querySelectorAll<HTMLElement>('.resume-preview-paper--page'))

  if (pages.length === 0) {
    throw new Error(i18n.t('export.noPreviewError', { ns: 'template' }))
  }

  await document.fonts.ready
  await waitForImages(previewRoot)

  const usesBundledFont = previewRoot.querySelector('.preview--date-rail, .preview--project-case') !== null
  const fontEmbedCSS = usesBundledFont ? await getFontEmbedCSS(pages[0]) : undefined
  const pdf = new jsPDF({
    orientation: 'portrait',
    unit: 'mm',
    format: 'a4',
    compress: true,
  })

  for (const [pageIndex, page] of pages.entries()) {
    // html-to-image rounds computed font sizes in its SVG clone. Keep each
    // source size so narrow columns wrap at the same character as the preview.
    const nodes = [page, ...page.querySelectorAll<HTMLElement>('*')]
    const sizes = nodes.map(node => getComputedStyle(node).fontSize)
    let svgUrl: string
    try {
      nodes.forEach((node, index) => node.setAttribute('data-export-font-index', String(index)))
      svgUrl = await toSvg(page, {
        backgroundColor: '#ffffff',
        style: { boxShadow: 'none' },
        fontEmbedCSS,
        skipFonts: !usesBundledFont,
      })
    } finally {
      nodes.forEach(node => node.removeAttribute('data-export-font-index'))
    }
    const xml = new DOMParser().parseFromString(decodeURIComponent(svgUrl.slice(svgUrl.indexOf(',') + 1)), 'image/svg+xml')
    xml.querySelectorAll<HTMLElement>('[data-export-font-index]').forEach(node => {
      node.style.fontSize = sizes[Number(node.getAttribute('data-export-font-index'))]
      node.removeAttribute('data-export-font-index')
    })
    const image = new Image()
    image.src = 'data:image/svg+xml;charset=utf-8,' + encodeURIComponent(new XMLSerializer().serializeToString(xml))
    await image.decode()
    const canvas = document.createElement('canvas')
    const ratio = Math.min(2, window.devicePixelRatio || 1.5)
    canvas.width = Math.round(image.naturalWidth * ratio)
    canvas.height = Math.round(image.naturalHeight * ratio)
    const context = canvas.getContext('2d')
    if (!context) throw new Error(i18n.t('pdfFallback.failed', { ns: 'template' }))
    context.drawImage(image, 0, 0, canvas.width, canvas.height)
    const imageData = canvas.toDataURL('image/png')

    if (pageIndex > 0) {
      pdf.addPage()
    }

    pdf.addImage(imageData, 'PNG', 0, 0, A4_WIDTH_MM, A4_HEIGHT_MM)
  }

  downloadBlob(pdf.output('blob'), createExportFilename(title, 'pdf'))
}

async function waitForImages(root: HTMLElement) {
  const images = Array.from(root.querySelectorAll<HTMLImageElement>('img'))

  await Promise.all(images.map((image) => {
    image.loading = 'eager'

    if (image.complete) {
      return Promise.resolve()
    }

    return new Promise<void>((resolve) => {
      image.addEventListener('load', () => resolve(), { once: true })
      image.addEventListener('error', () => resolve(), { once: true })
    })
  }))
}
