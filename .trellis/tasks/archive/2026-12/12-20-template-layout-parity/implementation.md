# 模板与排版执行验收

本记录对应首次验收；最终结论见[归档总结](acceptance.md)。验收基线为主仓 develop 与分配工作树起点 61b965f。使用同一份含十条中文长经历的合成简历，在 Windows 的真实 Spring Boot、Java Playwright Chromium 1223 和 Word 16.0 上执行。服务使用测试 H2 数据库，模板升级另用原生 PostgreSQL 16.6 验证。浏览器脚本仅接管 SPA 首页导航以及专门测试故障的请求。输入和旧方案见[样本](evidence/fixture.json)、[调研](research.md)。

|子任务|交付及复核路径|
|---|---|
|[数据](../12-20-layout-contract/prd.md)|layout.workExperience 可选。datePosition 为 right/below；bodyGap 与 entryGap 为 0–32 的整数 CSS px。缺省继承模板，显式 0 可保存。同一规则应用所有工作经历；复制、切模板、版本恢复及 SNAPSHOT 保留规则。DTO 与原 layout_json 共用存储。|
|[操作](../12-20-layout-inspector/prd.md)|在纸面点日期或用键盘打开工作经历排版。调整日期至右侧或下一行、分别调标题组至正文与条目间距、单项清除或重置模块。桌面以 10/24 px 保存、刷新实测；390×844 键盘路径见移动端（样张本地留存）与选中日期（样张本地留存）。|
|[目录](../12-20-layout-catalog/prd.md)|四个原模板加日期轨道与项目案例。前者分列对齐日期与经历，后者优先排全宽项目。V33 在已有目录补种，私有同名 key 保留，内置模板分配可用别名。迁移连续执行两次的[普通结果](../12-20-layout-catalog/migration-test.txt)与[冲突结果](../12-20-layout-catalog/migration-collision.txt)。|
|[输出](../12-20-layout-output/prd.md)|编辑/分享使用共享预览；最终 PDF 弹窗展示和下载同一 Blob。PDF 打印等待字体与图片；修正浏览器二次分页导致的续页漏行。图像回退用无损 PNG；失败时可选择本地打印。Word 对应日期位置、段前距和结构，JSON 继续只含可见内容。|

## 验收矩阵

|检查|实测结果与范围|
|---|---|
|主 PDF 与分享纸面|四旧两新依次生成 16 页。grid-slate、ink-flow、date-rail、project-case 各 3 页；pure-form、north-star 各 2 页。逐页按相同顺序找回全部 300 行工作经历正文，十个段末编号每份各一次。每页首中末正文与可见标题/日期的图像配准，在所有采样位置横纵偏移 ≤1 CSS px。其余模块与未采样字段没有逐行坐标证明。[逐页结果](../12-20-layout-output/evidence/comparison.json)|
|边界|含空日期、隐藏技能、显式零间距、越界 33 返回 HTTP 400；一个混排条目跨两页仍可抽取完整正文，修改最新简历不影响快照中的间距与日期规则。[边界结果](../12-20-layout-output/evidence/edges.json)|
|兼容|同一 Chromium 分别渲染 develop 与工作树 dist，四个旧模板 10 页像素差异边界均为空。使用旧结构合成数据；尚缺用户授权的历史脱敏样本。旧模板沿用原系统字体，新模板使用锁版本 Noto Sans SC，附[字体摘要](../12-20-layout-output/evidence/font-manifest.json)及[旧版结果](../12-20-layout-output/evidence/legacy.json)。|
|图像回退|故意使公开 PDF 返回 503，从菜单生成图像型 PDF，无文本层。grid-slate 第二页 (40,600) 色值从旧样张 (244,217,198) 修正为纸面的 (255,249,245)。新预览（样张本地留存）与新回退（样张本地留存）。|
|可搜索 PDF 与系统打印|服务端 PDF 可抽取中文，最终 PDF 弹窗 Blob 与实际下载的 SHA-256 相同。离线打印路径实测至 export.html 完成渲染及调用 print，未操作系统的“另存”对话框。实际服务端 MediaBox 约 595.92 × 842.88 pt，图像 PDF 约 595.28 × 841.89 pt；已归一化的几何结果不能证明两种文件物理尺寸完全相同。|
|DOCX 与 JSON|六份 DOCX 均经本机 Microsoft Word 导出 PDF，再检查完整的十条正文。ink-flow 重排为四页，其余三页。[Word 逐项结果](../12-20-layout-output/evidence/word.json)、[Word 打印原件](../12-20-layout-output/evidence/word)。编辑器菜单实际下载 JSON，经历数组与可见内容相等，未新增 layout 字段。[JSON](../12-20-layout-output/evidence/visible-content.json)|
|构建与回归|前端 lint、TypeScript/Vite build 通过；JDK 21 下后端 Maven 41 套、220 项测试无失败或错误。PostgreSQL 单独实测目录迁移。Docker Linux、生产 pgvector 组合与跨操作系统字体未实测。|

## 复核

从工作树根目录打开 [evidence](../12-20-layout-output/evidence)。每个模板都有同名 PDF、DOCX，以及按页编号的 preview-N.png、pdf-N.png、正文与日期锚点。按相同编号并排查看。Word PDF 由 Word 16.0 Documents.Open 读取 DOCX 后调用 ExportAsFixedFormat，格式 17。

1. 使用 JDK 21，在 frontend 安装锁文件依赖并运行 npm run build，在 backend 运行 mvn test。Windows 预装 Playwright Chromium headless shell 1223，与服务端依赖匹配。
2. 在根目录运行 [start-native.ps1](../12-20-layout-output/evidence/start-native.ps1)。脚本取 Surefire 的类路径和测试 schema，在 target 的副本为 users.id 开启自增供测试注册使用；服务仅监听回环地址。
3. 另开终端，Python 安装 playwright、pypdfium2、Pillow。依次运行 evidence 下的 [verify.py](../12-20-layout-output/evidence/verify.py)、[edges.py](../12-20-layout-output/evidence/edges.py)、[measure.py](../12-20-layout-output/evidence/measure.py)。legacy.py 接受基线和当前 dist 两个路径。所有账号和简历均为测试生成。
4. 后端存储约束与前端纸面交互规则分别见 .trellis/spec/backend/database-guidelines.md 和 .trellis/spec/frontend/component-guidelines.md。

## 保留打开

- 历史版本保存 templateKey、内容和布局；ResumeVersionService.toSnapshotResponse 仍按当下目录解析模板定义。用户在创建快照后重新配色或删除私有模板时，旧版工作经历规则仍在，但不能保证模板外观冻结。补验时应先记录私有模板原定义，再创建快照、改色、删除，逐项验证历史预览、PDF 与恢复后的行为。历史记录没有保存过的私有定义无法从版本本身还原。
- 旧版像素回归使用构造样本；尚缺真实历史脱敏样本的打开、保存重开和恢复对照。未以物理设备验证移动端系统打印。整页抽取与有限锚点覆盖范围见上表，不能把它扩展为每种字体和设备均满足 2 px。

## 故障回退扩测

六个模板均经过 503、用户选择图像 PDF、下载和按页栅格化，共 16 页回退样张。排查中发现 html-to-image 复制 computed style 时会把字体大小向下取整再减去 0.1 px；日期轨道第一页的长段落曾触及 6 px 搜索边界。现在在绘制 PNG 前恢复各节点实际字号。以打开导出菜单前的纸面作基准，六种回退的页数均与服务端一致，标题、日期、正文采样误差最大 1 CSS px。图像 PDF 无法用文本层证明每个字的位置。所有数值可运行 [check_results.py](../12-20-layout-output/evidence/check_results.py) 复查，超过容差会以非零状态退出。[验收汇总](../12-20-layout-output/evidence/acceptance.json) · [后端测试统计](../12-20-layout-output/evidence/backend-tests.json)
后续已修复私有模板快照漂移并完成打印到文件；最新结论见[全模块验收](module-acceptance.md)。
