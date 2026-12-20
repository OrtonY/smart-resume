# 全模块排版与输出验收

本轮在 dc8b14e 之上扩展至个人信息和七个内容模块。下图从左至右为分享预览、服务端 PDF 和离线图像 PDF。查看原尺寸对比（样张本地留存）

|模块|可见操作|
|---|---|
|工作、教育、项目、荣誉|设置日期位于右侧或下一行，分别调整标题组到正文及相邻条目的间距|
|证书|设置日期与编号的位置、证书条目间距。数据没有正文字段|
|个人信息|调整姓名及副标题对齐、二者间距及联系项间距|
|简介|调整文字对齐和标题到正文间距|
|技能|调整文字对齐、标题到列表间距和分隔间距|

从纸面点选区段，也可用键盘选模块。教育设为下一行、17/26 px，项目设为右侧、2/4 px。真实编辑器重置项目后教育保持原值；重开检查保存值，并测得日期分别在标题下方与右侧。其他区段控件按结构显示。[实测数据](../12-20-layout-output/evidence/modules/verification.json) · [浏览器脚本](../12-20-layout-output/evidence/modules.py)

## 快照与旧数据

V34 后捕获的快照固定模板定义并参与版本去重。在原生 Spring Boot/H2 上，新快照与公开分享经历私有模板改色、删除仍返回原色，改色后另建快照能得到新色。恢复后保存和复制保留定义；切换其他模板解除固定。PostgreSQL 16.6 用仓内 V1 schema 插入旧简历与版本后执行 V34，确认内容不变，两列均为 NULL。回归测试验证此类记录能读到尚存的模板，模板已删除也仍能恢复内容。此前未存储的旧配色需要历史模板定义或备份才能恢复。[迁移实测](../12-20-layout-contract/frozen-migration.txt)

四个旧模板与 develop 构建对照共 10 页，像素差异均为空。仅使用仓内合成 fixture 与历史 schema，未读取私人数据库。[像素对照](../12-20-layout-output/evidence/legacy.json)

## 输出与范围

|路径|实测结论|
|---|---|
|两条 PDF|六模板各 16 页，服务端 300 行工作正文按页、按顺序匹配。两条路径的采样偏移最大 1 CSS px。八模块样本各两页、23 个文字锚点，服务端最大偏移 1 px，图像回退为 0 px。图像版无文本层。[逐项测量](../12-20-layout-output/evidence/modules/output-matrix.json)|
|Word 16.0|教育与项目的标题组到正文实测 255 和 30 twips，对应 17 和 2 CSS px。ink-flow 原第一页只有页眉和简介；在表格间加分隔段仍为四页。空备注栏改用可流动正文后实测三页，十段描述完整；有备注仍用双栏。Word 页末至第 03、09、10 段，浏览器至 02、06、10 段。Word 可编辑，仍会重排；联系人与技能分隔的细间距以 PDF 为准。Word 修复前后与服务端首页（样张本地留存）|
|打印到文件|已安装 Chrome 从实际 export.html 打印，两页抽取文本与服务端相同。将页面栅格送至 Microsoft Print to PDF 后，Windows 驱动实际写出两页 A4；该样张无文本层。隔离 Chrome profile 的 kiosk 另存尝试在 20 秒内没有产生文件；此前已验证 iframe 调用 print。本轮未人工操作系统对话框。Chrome 文件（样张本地留存） · Windows 文件（样张本地留存）|
|JSON|实际下载可见内容，与输入经历逐项相同，不包含排版字段。|

前端 lint 与生产构建、后端 41 套 221 项测试通过。[后端统计](../12-20-layout-output/evidence/backend-tests.json)

沿用 implementation.md 的原生启动步骤，运行 verify.py、legacy.py、edges.py、measure.py、check_results.py。新样本运行 modules.py、print_file.py、native-print.ps1；Word 用 Documents.Open 与 ExportAsFixedFormat(17) 打印 DOCX，再运行 module_results.py。脚本均在 layout-output/evidence。

本阶段记录的真实历史样本覆盖边界见[归档总结](acceptance.md)。最小操作为提供一份经授权的脱敏旧导出，或确认接受历史 schema、fixture 和像素对照。若还需人工签收桌面保存流程，在目标桌面点一次打印并保存；如要求外部 Word 阅读器验收，需指定产品与版本。本轮未覆盖 Linux 容器。
