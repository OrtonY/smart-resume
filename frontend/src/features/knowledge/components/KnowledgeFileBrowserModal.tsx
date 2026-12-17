import {
  CaretDownOutlined,
  CaretRightOutlined,
  FileTextOutlined,
  FolderOpenOutlined,
  FolderOutlined,
} from '@ant-design/icons'
import { Alert, Empty, Spin, Tag, Typography } from 'antd'
import { useCallback, useEffect, useMemo, useRef, useState } from 'react'
import { useTranslation } from 'react-i18next'
import { ResponsiveModal } from '../../../components/shared/ResponsiveModal'
import { LazyCodeBlock } from '../../../lib/markdown/LazyCodeBlock'
import { getKnowledgeFileContent } from '../api/knowledgeApi'
import { KNOWLEDGE_FILE_BROWSER_MODAL_WIDTH } from '../constants'
import type { KnowledgeBase, KnowledgeFile, KnowledgeFileContent } from '../types'
import { formatBytes } from '../utils'

const { Text } = Typography

interface DirectoryNode {
  name: string
  path: string
  directories: DirectoryNode[]
  files: KnowledgeFile[]
}

function buildDirectoryTree(files: KnowledgeFile[]): DirectoryNode {
  const root: DirectoryNode = { name: '', path: '', directories: [], files: [] }
  const directoryIndex = new Map<string, DirectoryNode>([['', root]])
  const ensureDirectory = (segments: string[]): DirectoryNode => {
    let current = root
    let currentPath = ''
    for (const segment of segments) {
      currentPath = currentPath ? `${currentPath}/${segment}` : segment
      let next = directoryIndex.get(currentPath)
      if (!next) {
        next = { name: segment, path: currentPath, directories: [], files: [] }
        directoryIndex.set(currentPath, next)
        current.directories.push(next)
      }
      current = next
    }
    return current
  }

  files.forEach((file) => {
    const segments = file.path.split('/').filter(Boolean)
    if (segments.length === 0) {
      return
    }
    const directories = segments.slice(0, -1)
    const target = ensureDirectory(directories)
    target.files.push(file)
  })

  const sortNode = (node: DirectoryNode) => {
    node.directories.sort((a, b) => a.name.localeCompare(b.name))
    node.files.sort((a, b) => a.path.localeCompare(b.path))
    node.directories.forEach(sortNode)
  }
  sortNode(root)
  return root
}

function collectAncestorDirectories(path: string): string[] {
  const segments = path.split('/').filter(Boolean)
  const result: string[] = []
  for (let index = 0; index < segments.length - 1; index++) {
    result.push(segments.slice(0, index + 1).join('/'))
  }
  return result
}

function collectTopLevelDirectoryPaths(node: DirectoryNode): string[] {
  return node.directories.map((directory) => directory.path)
}

interface KnowledgeFileBrowserModalProps {
  open: boolean
  base: KnowledgeBase
  initialPath?: string | null
  onClose: () => void
}

export function KnowledgeFileBrowserModal({
  open,
  base,
  initialPath = null,
  onClose,
}: KnowledgeFileBrowserModalProps) {
  const { t } = useTranslation('knowledge')
  const tree = useMemo(() => buildDirectoryTree(base.files), [base.files])
  const [selectedPath, setSelectedPath] = useState<string | null>(initialPath)
  const [expandedDirs, setExpandedDirs] = useState<Set<string>>(() => new Set())
  const [fileResult, setFileResult] = useState<{
    key: string
    content: KnowledgeFileContent | null
    error: string | null
  } | null>(null)
  const requestIdRef = useRef(0)
  const initializedKeyRef = useRef<string | null>(null)
  const resultKey = selectedPath ? `${base.id}:${selectedPath}` : null
  const currentResult = fileResult && fileResult.key === resultKey ? fileResult : null
  const content = currentResult?.content ?? null
  const contentError = currentResult?.error ?? null
  const contentLoading = Boolean(selectedPath) && !currentResult

  useEffect(() => {
    if (!open) {
      return
    }
    const initKey = `${base.id}:${initialPath ?? ''}`
    if (initializedKeyRef.current === initKey) {
      return
    }
    initializedKeyRef.current = initKey
    const nextPath = initialPath ?? base.files[0]?.path ?? null
    setSelectedPath(nextPath)
    const expanded = new Set<string>(collectTopLevelDirectoryPaths(tree))
    if (nextPath) {
      collectAncestorDirectories(nextPath).forEach((dir) => expanded.add(dir))
    }
    setExpandedDirs(expanded)
  }, [base.files, base.id, initialPath, open, tree])

  useEffect(() => {
    if (!open || !selectedPath) {
      return
    }
    requestIdRef.current += 1
    const requestId = requestIdRef.current
    const key = `${base.id}:${selectedPath}`
    getKnowledgeFileContent(base.id, selectedPath)
      .then((response) => {
        if (requestIdRef.current === requestId) {
          setFileResult({ key, content: response, error: null })
        }
      })
      .catch((error) => {
        if (requestIdRef.current === requestId) {
          setFileResult({
            key,
            content: null,
            error: error instanceof Error ? error.message : t('fileViewer.loadFailed'),
          })
        }
      })
  }, [base.id, open, selectedPath, t])

  const toggleDirectory = useCallback((path: string) => {
    setExpandedDirs((current) => {
      const next = new Set(current)
      if (next.has(path)) {
        next.delete(path)
      } else {
        next.add(path)
      }
      return next
    })
  }, [])

  const selectedFile = useMemo(
    () => base.files.find((file) => file.path === selectedPath) ?? null,
    [base.files, selectedPath],
  )

  const renderNode = (node: DirectoryNode, depth: number) => (
    <>
      {node.directories.map((directory) => {
        const expanded = expandedDirs.has(directory.path)
        return (
          <div key={`dir:${directory.path}`} className="knowledge-file-tree__group">
            <button
              type="button"
              className="knowledge-file-tree__item knowledge-file-tree__item--dir"
              style={{ paddingLeft: 10 + depth * 14 }}
              onClick={() => toggleDirectory(directory.path)}
              aria-expanded={expanded}
            >
              <span className="knowledge-file-tree__caret">
                {expanded ? <CaretDownOutlined /> : <CaretRightOutlined />}
              </span>
              {expanded ? <FolderOpenOutlined /> : <FolderOutlined />}
              <span className="knowledge-file-tree__label">{directory.name}</span>
            </button>
            {expanded ? renderNode(directory, depth + 1) : null}
          </div>
        )
      })}
      {node.files.map((file) => {
        const filename = file.path.split('/').pop() ?? file.path
        const selected = file.path === selectedPath
        return (
          <button
            type="button"
            key={`file:${file.path}`}
            className={`knowledge-file-tree__item${selected ? ' knowledge-file-tree__item--selected' : ''}`}
            style={{ paddingLeft: 10 + depth * 14 + 18 }}
            onClick={() => setSelectedPath(file.path)}
            title={file.path}
            aria-current={selected ? 'true' : undefined}
          >
            <FileTextOutlined />
            <span className="knowledge-file-tree__label">{filename}</span>
          </button>
        )
      })}
    </>
  )

  return (
    <ResponsiveModal
      open={open}
      title={t('fileViewer.title', { name: base.name })}
      onCancel={onClose}
      footer={null}
      width={KNOWLEDGE_FILE_BROWSER_MODAL_WIDTH}
      destroyOnHidden
      styles={{
        body: {
          padding: 0,
          display: 'flex',
          flexDirection: 'column',
          minHeight: 0,
          height: 'min(72vh, calc(100dvh - 200px))',
          overflow: 'hidden',
        },
      }}
    >
      <div className="knowledge-file-browser">
        <aside className="knowledge-file-browser__sidebar">
          <div className="knowledge-file-browser__sidebar-head">
            <Text strong>{t('fileViewer.filesTitle', { count: base.files.length })}</Text>
          </div>
          {base.files.length === 0 ? (
            <Text type="secondary" className="knowledge-file-browser__empty">
              {t('fileViewer.emptyFiles')}
            </Text>
          ) : (
            <div className="knowledge-file-tree" role="tree" aria-label={t('fileViewer.treeLabel')}>
              {renderNode(tree, 0)}
            </div>
          )}
        </aside>

        <section className="knowledge-file-browser__content">
          {selectedFile ? (
            <div className="knowledge-file-browser__header">
              <Text strong className="knowledge-file-browser__path" title={selectedFile.path}>
                {selectedFile.path}
              </Text>
              <div className="knowledge-file-browser__meta">
                <Tag>{content?.language || selectedFile.language || '-'}</Tag>
                <Text type="secondary">{formatBytes(selectedFile.sizeBytes)}</Text>
                <Text type="secondary">
                  {t('detail.fileLinesValue', { count: selectedFile.lineCount })}
                </Text>
              </div>
            </div>
          ) : (
            <div className="knowledge-file-browser__header">
              <Text type="secondary">{t('fileViewer.selectFile')}</Text>
            </div>
          )}

          <div className="knowledge-file-browser__body">
            {!selectedFile ? (
              <Empty image={Empty.PRESENTED_IMAGE_SIMPLE} description={t('fileViewer.selectFile')} />
            ) : contentLoading ? (
              <div className="knowledge-file-browser__state">
                <Spin />
                <Text type="secondary">{t('fileViewer.loading')}</Text>
              </div>
            ) : contentError ? (
              <Alert type="error" showIcon message={contentError} />
            ) : content ? (
              <>
                {content.truncated ? (
                  <Alert type="warning" showIcon message={t('fileViewer.truncated')} />
                ) : null}
                {content.content.length === 0 ? (
                  <Text type="secondary">{t('fileViewer.emptyContent')}</Text>
                ) : (
                  <div className="knowledge-file-browser__code">
                    <LazyCodeBlock code={content.content} language={content.language || 'text'} />
                  </div>
                )}
              </>
            ) : null}
          </div>
        </section>
      </div>
    </ResponsiveModal>
  )
}
