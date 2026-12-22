# Changelog

本文件格式基于 [Keep a Changelog](https://keepachangelog.com/zh-CN/1.1.0/)，
版本号遵循 [Semantic Versioning](https://semver.org/lang/zh-CN/)。

## [Unreleased]

## [1.1.0] - 2026-12-22

### Added
- 应用内语言切换：跟随系统 / 简体中文 / English，选择后立即生效并持久化（设置 → 通用与外观 → 语言）。
- 设置页改为「分类入口 + 二级页」：首页为运行状态摘要卡 + 6 个入口（通用与外观、运行与可靠性、通知与提醒、自动化与集成、数据与备份、关于与更新）；二级页隐藏底部导航，返回键/返回箭头回到设置首页。
- 通知权限、通知渠道、任务执行通知、通知声音与测试通知统一收纳到「通知与提醒」。
- 新增 AppLocale：显式语言时包装 Activity 与后台上下文（通知、前台服务、ViewModel、规则巡检等），并同步默认 Locale 供日期格式化使用。

### Changed
- 设置页 UI 打磨：主题选择改为 2×2 卡片（修复英文长标签挤压）；语言使用单选对话框；统一二级页顶栏、分组卡片圆角与入口行（图标容器 + 摘要 + Chevron）；危险操作独立分区；行内排版避免挤压，卡片末行不再画多余分割线。
- 恢复体检改为结构化 HealthIssue（区分缺失 App 与权限项），不再依赖中文字符串匹配。
- 更新检查错误改为枚举 `UpdateChecker.Error`；漏跑原因改为 `LeakReason` 枚举；HTTP 服务状态错误改为资源 id + 参数。
- 版本号 1.1.0（versionCode 21）。

### Fixed
- 「通知权限」等权限行缺少英文翻译：`Permissions.Perm` 标题/描述迁移到字符串资源。
- 补齐用户可见硬编码中文文案：任务执行/事件监听/HTTP 服务通知与错误、通知渠道名、更新检查错误、更新下载错误、模板变量（星期/充电状态）、默认通知文案、漏跑原因、条件不可读提示、试运行/历史报告步骤名、默认 ADB 任务名、默认任务名（v1 迁移）。

## [1.0.4] - 2026-12-22

### Added
- 历史记录结构化：`HistoryEntry.messageText` / `StepLogEntry.detailText`（`HistoryText` = 字符串资源名 + 参数），显示时按当前语言渲染，切换语言后历史记录跟着变；旧数据（已渲染文本）按已知形状尽力还原（`LegacyHistoryText`），还原不了时回退显示原文。
- 条件未满足的历史失败原因带结构化信息（`ConditionResult.failedType/failedValue/failedUnreadable`），`condition_unmet` 文案按当前语言重新渲染。
- 补齐 WakeTrampoline 的 10 条硬编码中文提示到 strings 资源（中英）。

### Fixed
- 设置页 `InfoRow` 在英文下被长值文本挤成 0 宽 → 标题逐字换行撑出约 560px 空白（真机当前页面可见）：左右各占一半并右对齐值文本。
- CSV 导出的 message 列改用当前语言渲染（`HistoryStats.toCsv(entries, messageOf)`）。

## [1.0.3] - 2026-12-22

### Fixed
- 任务编辑页「事件类型」有 7 个选项，SegmentedButton 等分宽度把英文标签压成一字一行；改为可换行的 FilterChip 流式排布（中文界面同样更清爽）。
- 历史页分段控件（Records/Diagnostics、All/Success/Restricted、日志过滤）英文标签换行撑高控件；`Segments` 统一单行显示，并精简过长英文标签。

### Changed
- 英文文案精简：`Random within a window` → `Random window`、`Chinese workdays` → `CN workdays`、`Interval loop` → `Interval`、`Diagnostic logs` → `Diagnostics`、`Restricted & failed` → `Restricted`、`Warnings & errors` → `Warnings`。

## [1.0.2] - 2026-12-22

### Fixed
- 英文界面在真机上的三处排版缺陷（v1.0.1 遗留，仅英文/长文案触发）：
  - 可靠性自检行内「Manual confirmation needed on some devices」标签被父布局压成一字一行；
  - 设置页自检项的长英文说明被右侧「Go to settings」按钮挤成窄条；
  - 任务编辑页「Action sequence」标题与「2 steps · Long-press the handle to reorder」计数重叠。
- `Pill` 统一改为允许换行但最多两行，避免长标签竖排或截断。

### Changed
- README 中英双语的 HTTP API 表补齐 `GET /api/tasks/{id}`、`GET|POST /api/hook/{token}/{id}`、`GET /api/openapi.json`。
- `.gitignore` 忽略本地 `.scratch/` 与 `.scratch_*` 草稿与临时脚本。

## [1.0.1] - 2026-12-14

### Changed
- 完整英文界面：所有用户可见文案从 Compose/model/engine 迁移到 Android 字符串资源（`res/values` 中文默认 + `res/values-en` 英文），覆盖导航、任务列表、编辑、设置、历史、文档、弹窗与枚举标签，并跟随系统语言切换。
- 纯函数 `ConditionEvaluator` 支持注入标签与失败格式（默认保留中文以便单测），运行时用资源本地化条件原因。


## [1.0.0] - 2026-12-12

首个稳定发布里程碑。

### Added
- 崩溃兜底：全局未捕获异常写入本地诊断日志（不上报、不外传）。
- 全字段序列化回归测试 `TaskSerializationTest`（覆盖调度/条件/事件/变量/标签/新动作字段与旧 JSON 默认值）。
- CI 门禁：单元测试与 Lint（abortOnError）必过；release 走 lintVital。

### Changed
- 版本号 1.0.0（versionCode 16）。

### Known limitations（backlog）
- 完整英文界面字符串抽取；
- 桌面小组件 AppWidget。

## [0.10.0] - 2026-12-12

### Added
- 可分享配方：新增 `data/TaskRecipe`（单任务配方 JSON，含 schemaVersion，兼容导入），任务「更多操作」新增「分享配方」（SAF 导出）。
- 模板库扩充：新增睡前勿扰 / 上班连 WiFi 提醒 / 工作日闹钟等模板。
- 备份格式定稿：导出封装 schemaVersion=v1；恢复体检新增「一次性任务已过期」检查。
- i18n 基础：`res/values-en` 资源与 `data/TimeFormat`（Locale 感知日期时间格式化）；完整英文界面抽取持续跟进。
- fastlane / F-Droid 元数据（中英描述与变更日志）。

## [0.9.2] - 2026-12-12

### Added
- 任务级变量与标签：`Task.variables`（键值，通知文本用 `{var:key}` 引用；HTTP 请求动作可通过 `varName` 把响应写入运行期变量）、`Task.tags`（列表按标签筛选）。
- HTTP 集成：`GET/POST /api/hook/{token}/{id}` webhook 触发（路径 token 校验，免 Bearer 闸门）、`GET /api/tasks/{id}` 单任务查询、`GET /api/openapi.json` 最小 OpenAPI 文档。
- QS 磁贴：`QuickTileService` 一键触发设置里指定的任务。（桌面小组件 AppWidget 列入后续 backlog。）

## [0.9.1] - 2026-12-12

### Added
- 事件触发标准集：`TriggerType`/`EventType`，Task 增 triggerType/eventType/eventThreshold；开机完成（BootReceiver）、充电/断电（新增 PowerReceiver）通过 manifest 接收；电量阈值穿越 / WiFi 连断 / 屏幕亮灭 由按需启动的 `EventMonitorService`（前台低优先级通知）监听，仅当存在事件任务且用户开启时运行；设置项「事件触发监听」默认开。UI 标注事件触发可靠性低于时间触发。

## [0.9.0] - 2026-12-12

### Added
- 约束条件（仅当）：`Condition`（CHARGING/BATTERY_ABOVE/BELOW/WIFI_CONNECTED/DISCONNECTED/BLUETOOTH_CONNECTED/SCREEN_ON/OFF），`engine/ConditionEvaluator` 求值；`CoreActions.runTask` 执行前判断，不满足整条跳过并记入历史。
- 新动作：打开 URL、HTTP 请求（GET/POST，仅 http/https，10s 超时）、勿扰模式（需勿扰访问授权）、媒体控制（best-effort）、拨号/短信（打开预填，不静默发送）；WiFi/蓝牙在受限系统明确提示。
- 体验：整条任务试运行（逐步展示结果，不写历史）；历史统计（成功/受限/失败/成功率/平均漂移）与 CSV 导出（SAF）。

## [0.8.2] - 2026-12-12

### Added
- 任务级生效窗口与临时暂停：`Task.activeFrom/activeUntil/pausedUntil`，Scheduler 在暂停期与生效窗口外不触发，恢复后按原规则继续；编辑页「生效与暂停」区块可设起止日期与暂停到某日，列表显示「已暂停/已过期/未到生效日」。
- 升级/ROM 变更巡检与降级提示：新增 `engine/RuleInspector`，开机完成与应用升级（BOOT_COMPLETED / MY_PACKAGE_REPLACED）后巡检可靠性设置，发现待处理项则发通知提醒（24 小时去重）。
- 失败通知直达：任务执行完成通知带点击跳转，点击进入该次执行详情（历史）。

## [0.8.1] - 2026-12-12

### Added
- 「上次为何没跑」诊断：新增 `data/RuntimeStateRepository`（runtime.json，独立于 tasks.json/备份），记录每个任务的 lastScheduledFor/lastFiredAt/lastOutcome；打开 App 或下拉刷新时回看疑似漏跑（now > 计划+2 分钟且未触发）并给出可能原因（精确闹钟/电池白名单/Doze/强锁屏/厂商限制）；TaskCard 显示「疑似漏跑 · 计划 HH:mm」徽标，点开看原因与去自检。
- 本机自动备份 + 恢复体检：新增 `data/BackupManager`，任务变更（TaskRepository 保存回调）或每日首次打开时以导出封装格式写入 `filesDir/backups/`，保留最近 10 份滚动删除；设置页新增「自动备份（本机）」开关、上次备份时间、「立即备份」与「从备份恢复」（恢复前体检缺失 App / 权限）。备份仅存本机、不外传。

## [0.8.0] - 2026-12-12

### Added
- 可靠性自检面板 + OEM 防杀向导：汇总精确闹钟 / 电池白名单 / 通知 / 悬浮窗等可查项，并对自启动、后台弹出界面、关联启动、常驻通知、省电策略等厂商私有权限给出机型化文字路径与 best-effort 深链（无法检测项统一标「需手动确认」，跳转失败回退应用详情页）。
- 间隔循环漂移修正：以任务 id 或 `intervalAnchorMillis` 为锚做绝对对齐，消除 Doze 延迟导致的累计漂移。
- 一次性定时：新增「一次性」调度档，指定日期时间触发一次，触发后自动停用。
- 变量占位符：通知文本支持 `{time}`/`{date}`/`{weekday}`/`{battery}`/`{charging}`/`{task}`（大小写不敏感，未知 token 原样保留）。
- 导出到文件（SAF）：数据管理新增「导出到文件」，导出带 `schemaVersion` 封装的 JSON，导入兼容旧纯数组与新封装。

## [0.7.0] - 2026-12-12

### Added
- HTTP 控制服务新增 `PUT /api/tasks/{id}`（全量替换）与 `PATCH /api/tasks/{id}`（局部更新）：保留原任务 id 与 order，更新后先取消旧闹钟再按 `enabled` 重排，语义对齐 App 内编辑；抽出 `model/TaskMutator` 纯函数并补单元测试。
- HTTP 控制服务支持可选 Bearer Token 鉴权（`Authorization: Bearer <token>` 或 `X-Auth-Token`，默认关闭，留空不校验，`GET /api/health` 免鉴权）；请求体上限 1 MiB，超出返回 `413`。
- 设置页「HTTP 控制服务」新增「访问令牌（可选）」输入行（可一键生成随机令牌），保存即生效、无需重启服务。

## [0.6.1] - 2026-12-12

### Changed
- 发布 APK 改为正式 release keystore 签名，并附加 Sigstore cosign 供应链签名（每个 APK 附 .cosign.bundle）。

## [0.6.0] - 2026-12-03

### Added
- 定时、手动、HTTP 与 ADB 触发共用前台串行队列。支持唤醒跳板、启动重试、失败后继续或中止，并记录强锁屏与系统限制。
- 结构化执行记录包含触发来源、调度漂移、设备环境与步骤结果，同时保留旧历史格式兼容。滚动诊断日志可复制或分享，HTTP 新增 `GET /api/history` 和 `GET /api/logs`。
- 任务、日志、设置三 Tab 保留独立状态。任务主页提供就绪度、模板、正在执行和最近结果，删除支持撤销。
- 编辑器支持固定时间与间隔调度、单步启停与试运行、真实应用图标和可靠性设置。设置页支持即时应用 HTTP 端口、合并或覆盖导入以及测试通知。
- 定时支持「每周 / 大小周」周期：大周周一~周六、小周周一~周五逐周交替，用户可指定参考周锚定。
- 固定时间支持「时间区间随机」：在开始~结束（分钟级，可跨午夜）内按「任务+日期」确定性抽取执行时刻。
- 周期新增「中国工作日」：内置 holiday-cn 2025–2027 法定节假日/调休数据，法定节假日跳过、调休上班日照常，未覆盖年份按周一~周五兜底。

### Fixed
- 定时任务先重排再执行，重启、应用更新及日期时间或时区变更后恢复调度。应用启动、WiFi 和蓝牙受系统限制时给出明确结果。
- 任务及历史使用同步锁与原子写入。编辑器按动作行的实际尺寸拖拽排序，清空任务前取消系统闹钟。

## [0.5.0] - 2026-11-26

### Added
- 多主题模式：深色 / 纯黑 AMOLED / 浅色 / 跟随系统，设置页「通用」四档分段控件，点击即时全局生效
- 主题自适应：状态栏/导航栏底色与图标明暗随主题自动切换；浅色采用近白底 + 深炭黑字 + 深绿强调，保证对比度

### Changed
- 列表页搜索框改为紧凑胶囊样式（约 46dp、小字号），「仅启用」筛选收进可展开区（圆形筛选按钮触发）
- 任务编辑页「动作序列」改为**拖拽手柄**排序（长按手柄拖动，带悬浮阴影/位移动画），移除上下箭头
- 动作行整行可点击进入配置

### Fixed
- 新增「启动 App」等动作后像没反应：现在需要配置的动作类型（启动 App / 等待 / 音量 / 通知 / WiFi / 蓝牙）新增后自动弹出配置框；未选目标 App 时给出明确提示并禁止保存
- 动作序列增删/编辑时索引错位、点错行的问题（为动作列表引入稳定 key）
- 总任务列表移除基于固定高度估算的长按拖拽排序（易跳位），改为按创建顺序稳定排列
- 移除权限中心里悬空的「通知使用权」项：App 未注册 NotificationListenerService，系统授权列表本就不会出现 AutoPilot，该项无效易误导，已删除


## [0.4.0] - 2026-11-24

### Added
- 版本更新检查：查询 GitHub 最新 release（redirect 方式，无需 API/不受限流），设置页手动检查 + 启动时自动检查（可开关），发现新版本弹窗提示
- 任务执行历史：记录每次执行结果与逐步明细，JSON 文件最多保留 200 条，可清空
- 任务列表交互增强：长按拖拽排序、下拉刷新、搜索（按任务名/应用名）、仅启用筛选
- 批量操作：顶栏「选择」进入多选模式，批量启用/停用/删除
- 任务复制/克隆

### Fixed
- 搜索框输入文字显示不完整（调整字号与布局）
- 系统返回键在子页面稳定返回上一级，不再误跳到其他应用

### Added
- issue/PR 模板 (.github/ISSUE_TEMPLATE, PULL_REQUEST_TEMPLATE.md)
- 英文版 CONTRIBUTING.en.md / RELEASE.en.md

## [0.3.0] - 2026-11-24

### Added
- 主设置界面（任务页右上角齿轮进入），含六个模块：权限中心 / 通用 / HTTP 服务 / 通知 / 数据管理 / 关于
- 权限中心：检测并一键跳转引导 精确闹钟 / 通知 / 电池优化白名单 / 通知使用权 / 悬浮窗，实时显示授权状态
- 通用设置：开机自启、新任务默认启用、主题
- HTTP 服务设置：随应用启动开关、自定义端口、显示本机访问地址
- 通知设置：任务执行通知、通知声音
- 数据管理：导出任务(JSON 到剪贴板) / 导入任务 / 清空所有任务
- 关于页：版本号(versionName+versionCode)、构建类型、隐私政策、开源许可、开源地址
- PRIVACY.md 隐私政策 + LICENSES.md 第三方许可声明（App 内可查看）
- 设置使用 SharedPreferences 持久化，并真正影响运行行为


## [0.2.0] - 2026-11-24

### Added
- 多动作序列：任务可编排多个动作按序执行，支持 8 种动作类型
  （唤醒屏幕 / 启动 App / 等待 / 调节音量 / WiFi 开关 / 蓝牙开关 / 发送通知 / 提示音震动）
- 编辑页支持动作添加 / 删除 / 上移下移排序，每个动作独立参数配置
- 自适应启动图标（黑底荧光绿播放三角）
- v1 旧任务自动迁移到 v2 多动作格式

### Changed
- 全面重做 UI：极简黑白 + 荧光绿风格（Nothing/iOS 观感），Material 3
- 任务卡片、编辑页、动作序列卡片全新设计

## [0.1.0] - 2026-11-24

### Added
- 首个版本：任务列表 + 新建任务（时间 / 星期 / 重复间隔 / 选择目标 App）
- 到点执行：精确闹钟唤醒 → 唤醒屏幕 → 打开目标 App
- 内建 HTTP 控制服务（:8080）+ ADB broadcast 直通
- 开机自动恢复任务