# 现状证据与建议依据

## 仓库与可选目录（源码）

2026-12-20，在主仓 工作目录 执行 git status -sb，分支 develop 跟踪 origin/develop，。分配工作树 OrtonY/template-layout-parity 为独立任务分支，创建任务前工作区干净。git rev-parse HEAD develop 两个结果均为 61b965f5e8dca5f0812fb3748a512ba673db922d。未写入主仓。

原始 key 分别来自 backend/src/main/resources/templates/catalog.json、frontend/public/templates/catalog.json 和 frontend/src/features/resume/templateCatalog.ts；三者去重后四项。前端 api/templateCatalogApi.ts 在公开目录 API 失败时回退静态 manifest，再回退代码。登录模板管理走 /api/templates；TemplateCatalogService 按内置和当前用户可访问的自建模板加载，私有 key 可复制出同结构的多种样式。账号实际总量取其目录按 key 去重；四是出厂目录数，无法从仓库推断线上某账号的私人记录数。

|内置 key|纸面信息结构；对应 components/preview/templates 下实现|
|---|---|
|north-star|ClassicResumeTemplate，通栏头部、下方按章序单列。|
|pure-form|MinimalResumeTemplate，同一 ResumeHeader 和章节堆栈，主要区别为极简单列的样式和密度。|
|grid-slate|ModernSplitResumeTemplate，身份、联系方式、技能、荣誉、证书进侧栏；摘要、工作、项目、教育进主栏。|
|ink-flow|EditorialResumeTemplate，顶部身份与摘要并列；工作/项目居主区，教育等在注记栏。隐藏摘要还要测摘要面板的占位提示。|

四个 renderer 实际形成三种大体结构（两款同为通栏）。同一章序并不能把固定分栏的技能拖进另一栏。新增项目案例与日期轨道分别改变阅读优先级和条目对齐方式，意义见子任务 C。

## 谁能改什么（源码）

- 在 WorkspacePage 和 ResumeEditorView，内容表单编辑姓名、经历、描述等，章节可排序和隐藏；个人信息位于独立头部。types.ts 的 ResumeLayout 只保留 sectionOrder / hiddenSections。数据库 V3__persist_resume_layout.sql 在简历与版本分别写 layout_json，V4 调整默认顺序；前端归一化过滤未知章、去重、补齐缺项，空布局使用默认。不能把新字段仅加在编辑面板，现有 normalizeResumeLayout 会在保存/再次读取时丢弃。
- useTemplateGalleryController 的 handleApplyTemplateToResume 将已加载的 title/content/layout 原样与新 templateKey 一同 PUT，浏览模板与应用模板是两个动作。引用同一自建 key 的多份简历按该定义渲染，改自建模板可能共同变化；内置只读，用户可复制再改。模板库编辑器可设名称、描述、分类、四种布局、主题颜色/渐变与缩略图色值。数据在用户模板表保存，主题变量和 preview 配色分别映射；删除/不可用 key 触发前端 resolveResumeTemplate 的默认解析（默认 pure-form）。需单测历史分享遇到模板改名、删除或同 key 同时存在时的行为；目前分享页仅在目录中没有该 key 时插入 resolvedTemplate。
- previewUtils 将工作日期格式化成 meta，PreviewPrimitives 把它作为 entry-meta 节点；编辑器点纸面打开预览对话框。没有日期的持久化位置、某条经历的 ID 或正文/条目间距控制。浏览器缩放改变显示比例，不改变 layout_json。新控制应存于简历布局，以免调一份影响其他同模板简历。

## 编辑到输出（源码与待验风险）

|真实入口|数据、渲染、分页、字体及可见偏差|
|---|---|
|工作台预览、模板库、分享页|ResumeEditorView 用 deferredDraft，TemplateGalleryPreviewPanel 和 PublicSharePage 同用 ResumePreview 的 a4-paged；卡片是 a4-fit。previewPagination 与 useResumePreviewMetrics 在隐藏 DOM 测量条目/行框，以 794×1123 px 切片，续页预留 56 px；每页复制 DOM 并按 offset、inset 裁取，显示时缩放。index.css 的 IBM Plex Sans/Segoe UI、标题栈及系统中文替代字体依环境解析。字体变化可能改变行末与切点。|
|工作台/分享 PDF 正常路径|WorkspacePage.handleExportPdf / PublicSharePage → serverPdfExport → ExportController → PdfExportService 将服务端简历及 resolvedTemplate、语言组成 payload，可内联头像 → PdfDocumentRenderer 的 Chromium 打开 static/export.html → frontend/src/export/main.tsx 调 ResumePreview → A4 零边距带背景打印。入口双 RAF 并等图片 complete，未显式等 document.fonts.ready 或稳定页片。编辑器刚改文本而导出 API 按 id 取已保存版时可能滞后；这是代码风险，未在线上复现。|
|同一按钮 PDF 回退|服务器异常且有 exportPreviewRef 时，pdfExport.ts 等图片，对每个 .resume-preview-paper--page 用 html2canvas，按设备比例生成 JPEG，jsPDF 铺满 210×297 mm。使用客户端字体与截图 CSS 支持范围，无文本层。隐藏导出树宽度、缩放、渐变和裁剪均需测。样张已证实同页视觉差异，不能单凭相同组件保证结果。|
|工作台/分享 DOCX|docxExport → ExportController → DocxExportService 按布局和可见章序选写法，DocxResumeWriter 用 POI 写段落、表格、A4 和 720 twip 边距；MarkdownToDocxRenderer 处理描述，DocxFonts 指定 Arial/Microsoft YaHei。阅读软件再排页；长表格和未安装指定字体会影响换页。下载提示已说明风格差异。需要显式映射两种段距与日期位置，保留文本可编辑。|
|工作台 JSON|jsonExport.exportResumeJson 直接取客户端草稿，固定字段输出 title、personalInfo 和未隐藏章节；未序列化 templateKey、布局或视觉章序。无需分页或字体。同一简历隐藏技能时应从 JSON 移除该字段。|

## 两个开源项目（固定版本源码核查，未做其产品实测）

**Reactive Resume** 的布局面板支持在页面、主栏与侧栏间拖动章节；数据来自 resume.data.metadata.layout.pages，模板列数、sidebarSide 与书写方向决定可用栏位。PDF 模块接收 ResumeData，向 worker 派发渲染，保留本线程渲染路径；预览画布用 PDF.js 加载 PDF 文档。可借鉴页/栏/章的语义模型及最终 PDF 校样。这里的源码说明章节操作，不能据此声称它支持点选单个工作日期。[布局交互](https://github.com/reactive-resume/reactive-resume/blob/0d44d18061487c6138e8aa2365212b64f58ab83c/apps/web/src/routes/builder/$resumeId/-sidebar/right/sections/layout/pages.tsx) · [PDF 生成](https://github.com/reactive-resume/reactive-resume/blob/0d44d18061487c6138e8aa2365212b64f58ab83c/apps/web/src/features/resume/export/pdf-document.ts) · [PDF 预览](https://github.com/reactive-resume/reactive-resume/blob/0d44d18061487c6138e8aa2365212b64f58ab83c/apps/web/src/features/resume/preview/pdf-canvas.tsx)

**OpenResume** 将表单内容与 settings 分成 Redux 切片。settings 管理 themeColor、fontFamily、fontSize、formsOrder、可见性等；预览有缩放控制，普通 iframe 显示 ResumePDF 的非 PDF 模式。下载控制收到同样 resume/settings 构造的 isPDF=true 文档，使用 @react-pdf/renderer 的 Document、Page，按设置选择 A4/Letter 和可见章节，并注册字体和断词规则。可借鉴共享输入与字体配置；同一组件的两种渲染模式仍要分别跑行宽测试。[设置状态](https://github.com/xitanggg/open-resume/blob/4f8255a2c763479837f69f1dccf2a3338730cd79/src/app/lib/redux/settingsSlice.ts) · [预览与下载入口](https://github.com/xitanggg/open-resume/blob/4f8255a2c763479837f69f1dccf2a3338730cd79/src/app/components/Resume/index.tsx) · [PDF 组件](https://github.com/xitanggg/open-resume/blob/4f8255a2c763479837f69f1dccf2a3338730cd79/src/app/components/Resume/ResumePDF/index.tsx)

本项目已经共享 React 组件，主要证据缺口在同版数据、字体资产、分页稳定时机与真实打印结果。引入第二套排版引擎会扩大本轮旧模板回归面。父 PRD 将最终 PDF 校验放在共享 DOM 之后，并把可编辑 DOCX 和 JSON 的保证单列。
