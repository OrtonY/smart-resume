# 样张复现与证据边界

## 怎样读这组样张

使用 [合成输入](fixture.json)，grid-slate 模板，10 段带编号的中文工作经历，每段包含长公司名、职位、年月、重复的正文与唯一段末标记。纸张与窗口的尺寸分开记录。对照第二页可见回退 PDF 的侧栏底色明显更深。不能只凭页数相同判断同版。

|页|编辑台纸面|分享页纸面（全尺寸基准）|下载菜单实际生成的回退 PDF|打印页测试驱动生成的 PDF|
|---|---|---|---|---|
|1|编辑 1（样张本地留存）|预览 1（样张本地留存）|PDF 1（样张本地留存）|打印 1（样张本地留存）|
|2|编辑 2（样张本地留存）|预览 2（样张本地留存）|PDF 2（样张本地留存）|打印 2（样张本地留存）|

编辑器整屏（样张本地留存） · 下载原件（样张本地留存） · 打印原件（样张本地留存） · [分页与像素测量](comparison.json) · [浏览器与日期实际字体](browser.json)

## 复现条件与结果

1. 在本提交构建 frontend/dist。在已安装 Chrome、Python Playwright 的 Windows 环境，运行 `py capture.py <frontend/dist的绝对路径>`。脚本只为当前 Playwright 浏览器拦截请求，提供合成会话和简历 API 应答、服务静态资源；打开真实 /app/resumes/fixture 和 /share/demo 路由。导出菜单点击 PDF 时注入服务不可用，保留客户端实际生成的下载。没有使用生产账号、真实数据库或生产简历。
2. 使用同一 dist/export.html，注入同一数据、模板与语言，调用 smartResumeExportRender，然后按后端相同的 A4、零边距、打印背景参数调用 Chrome page.pdf。这条是渲染入口级实验；服务端 Java 请求、头像获取与 Linux 容器字体需要单独验证。工作区启动检查中 8080/5173 未监听，docker info 报 `failed to connect to the docker API at npipe:////./pipe/dockerDesktopLinuxEngine ... The system cannot find the file specified`。本次没有真实服务端 PDF、DOCX 下载或数据库保存重开实测。
3. 安装 pypdfium2 和 Pillow，运行 `py compare.py`。逐页记录 PDF 页面框、可抽取文本字数及段末编号；前两页以 96 dpi 渲染并统一到分享页截图尺寸。mean_abs_rgb 是整页每个通道 0–255 的平均绝对差，包含背景和抗锯齿，不能作为行高或日期位置误差。
4. Chrome 159.0.8154.112、1440×1000、中文环境。编辑页/分享页/两种 PDF 均为三页。回退 PDF 每页没有文本层，前两页与分享截图有明显色差。打印路径能提取正文，三页段末编号分别为 01–04、05–08、09–10。比较文件还记录两种 PDF 的实际页面框；即使选项都标 A4，导出物的点数仍需实测。该样本不证明所有模板、字体和条目长度均无截断。子任务 D 需要在同一服务版本对真实鉴权导出接口补测。


编辑台同一份草稿还从导出菜单下载了 [可见内容 JSON](visible-content.json)。脚本断言十条工作经历与输入逐项相等，且导出对象没有 layout。最终样张使用分配工作树源文件和同基线主仓已安装依赖的工作树内副本，通过 Vite 构建后复跑。CDP 字形检查表明日期命中 Segoe UI Semibold，正文使用 Noto Sans SC 与 Segoe UI。
