# A 简历布局契约与版本

入口为 frontend/src/features/resume/types.ts、后端 ResumeDtos、简历及版本服务与 layout_json。建议在现有 layout 内增加可选 workExperience 规则（日期位置、标题组至正文距离、相邻条目距离），位置用枚举、距离为有限整数 CSS px，建议 0–32，缺失表示继承。内容、模板定义与排版覆盖分开。各端归一化均须识别新字段；服务端拒绝无效写入，旧记录读取容错。保存标题等无关字段不得丢弃规则。

验收：旧 layout 缺失/空/仅含章序、隐藏、重复或未知章键；新结构保存读取、切换模板、创建及恢复快照、复制和最新/快照分享。覆盖未设置与显式 0 的区别。以父 PRD 的旧样本验证非修改用户视觉不变，向 B/C/D 交付 DTO、有效范围与缺省解析示例。

本轮实现、实测范围与保留打开项见[父任务验收矩阵](../12-20-template-layout-parity/implementation.md)。

## 本轮范围

保留 layout.workExperience；其他区段以 sectionRules 存可选规则，无覆盖时省略。快照新增可空模板定义，捕获时参与去重，老记录按旧目录解析。
本轮复核与签收边界见[全模块验收报告](../12-20-template-layout-parity/module-acceptance.md)。
