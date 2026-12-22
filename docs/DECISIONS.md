# AutoPilot — 项目决策记录 (ADR-000)

开源：GitHub @simon1uo
状态：已与用户逐项确认

| # | 项目 | 决定 |
|---|------|------|
| 1 | App 名称 | **AutoPilot** |
| 2 | 包名 (applicationId) | **io.github.simon1uo.autopilot** |
| 3 | 框架 | **Kotlin + Jetpack Compose + MVVM** |
| 4 | 控制/调试通道 | **内建 HTTP Server + ADB 命令直通**（不做 CDP；WebSocket 二期） |
| 5 | 任务模型 | **一条龙：定时→亮屏→打开指定App** |
| 6 | 定时规则 | 每天 HH:mm + 选星期几 + **重复间隔(每N分/时)** |
| 7 | 代码复用 | **开源模板骨架 + 关键库直接依赖**（附清单待确认） |
| 8 | minSdk | **26 (Android 8.0)**，targetSdk 34+ |

测试机：Pixel/Redmi 4a (Android 14/34) + TCL (Android 11/30, adb 无线)。

## 功能范围 (v1)
- 任务列表页：展示已有任务，可启停/删除/立即触发。
- 新建/编辑任务：选时间(时分) + 星期勾选 + 重复间隔 + 选目标App。
- 到点执行：setAlarmClock 唤醒 -> WakeLock 亮屏 -> ACTION_MAIN 启动App。
- 权限引导：精确闹钟权限、通知权限、查询已安装应用。
- HTTP 控制层：本地端口(默认 8080)，JSON API 增删改查+立即触发。
- ADB 直通：am broadcast 命令控制（建任务/触发/查询）。

## 三家核心逻辑落点
- 定时：AlarmManager.setAlarmClock / setExactAndAllowWhileIdle
- 亮屏：PowerManager.newWakeLock(0x3000000A).acquire(1000)
- 打开：Intent(ACTION_MAIN)+setClassName+NEW_TASK

## v0.6.0 调度增强（2026-12）
| # | 项目 | 决定 |
|---|------|------|
| 9 | 大小周排班 | 大周：周一~周六（周日休）；小周：周一~周五（周六日休），逐周交替 |
| 10 | 大周锚定 | 用户指定参考周（本周为大周/小周），存任务上的 bigWeekAnchorEpochDay，逐周交替 |
| 11 | 周期维度 | Task.weekPeriod = WEEKLY / ALTERNATING；大小周时星期勾选不参与 |
| 12 | 时间区间随机 | 固定模式支持 [开始, 结束] 分钟级随机，允许跨午夜；窗口无效（开始=结束）拒绝保存 |
| 13 | 随机确定性 | 以 (task.id, 日期) 做 SplitMix64 确定性抽取，同任务同日结果稳定、不回写 |
| 14 | 与间隔循环 | 随机区间只用于固定时间模式，间隔循环保持不变 |
| 15 | 中国工作日 | 新增 WeekPeriod.CN_WORKDAY；内置 holiday-cn 2025–2027 JSON（MIT），法定节假日跳过、调休上班日照常，未覆盖年份按周一~周五兜底，UI 提示覆盖范围 |
## v0.7.0 HTTP 更新接口与可选鉴权（2026-12）
| # | 项目 | 决定 |
|---|------|------|
| 16 | 更新语义 | 全量替换 `PUT /api/tasks/{id}` + 局部更新 `PATCH /api/tasks/{id}`，共用一套合并/校验 |
| 17 | 改后一致性 | 保留原 id/order；先取消旧闹钟再按 enabled 重排；与 App 内编辑对齐；补单元测试 |
| 18 | 鉴权 | 可选 Bearer Token，默认关闭、留空不校验；`/api/health` 免鉴权；常量时间比较 |
| 19 | PATCH 合并 | 浅合并，仅覆盖出现的键；`id`/`order` 忽略；`actions` 整体替换 |
| 20 | 请求体上限 | 1 MiB，超出返回 413 |
| 21 | 版本 | v0.7.0（versionCode 8） |
## v0.8.0 可靠性优先 P0（2026-12）
| # | 项目 | 决定 |
|---|------|------|
| 22 | 间隔漂移修正 | 以 `intervalAnchorMillis`（默认 0→用任务 id）为锚做绝对对齐 `anchor + k*interval`，无累计漂移 |
| 23 | 一次性触发 | `Task.onceAt`（epoch ms），触发后自动 `enabled=false`；onceAt 必须未来 |
| 24 | 变量占位符 | 纯函数 `Template.render`，token `{time}{date}{weekday}{battery}{charging}{task}`，大小写不敏感、未知原样，仅用于文本类动作 |
| 25 | 可靠性自检 | `ReliabilityAdvisor` 汇总可查项；厂商私有权限一律 UNKNOWN + 文字/深链引导，best-effort 回退应用详情页 |
| 26 | 导出到文件 | SAF `CreateDocument`，导出 `{schemaVersion:1,exportedAt,app,tasks}`；导入兼容旧纯数组 |
| 27 | 版本 | v0.8.0（versionCode 9） |
## v0.8.1 可靠性优先 P1（2026-12）
| # | 项目 | 决定 |
|---|------|------|
| 28 | 漏跑诊断 | 新增 runtime.json（独立、不进备份）记 lastScheduledFor/lastFiredAt/lastOutcome；打开/下拉刷新时回看式检测（now>计划+2min 且未触发），非实时守护 |
| 29 | 诊断写入点 | Scheduler.schedule 记 lastScheduledFor；AlarmReceiver 记 lastFiredAt；TaskRunner 完成记 lastOutcome |
| 30 | 自动备份 | BackupManager 以导出封装写 filesDir/backups/，任务变更或每日首次打开触发，保留最近 10 份滚动删除 |
| 31 | 恢复体检 | 恢复前检测任务数、目标 App 是否安装、缺失权限项，恢复后逐条提示；备份仅本机不外传 |
| 32 | 版本 | v0.8.1（versionCode 10） |
## v0.8.2 可靠性补强（2026-12）
| # | 项目 | 决定 |
|---|------|------|
| 33 | 生效窗口/暂停 | Task 增 activeFrom/activeUntil/pausedUntil；暂停期与窗口外不触发，恢复后按原规则继续 |
| 34 | 升级巡检 | RuleInspector 在 BOOT_COMPLETED/MY_PACKAGE_REPLACED 巡检可靠性设置，待处理项发通知（24h 去重） |
| 35 | 失败通知直达 | 执行完成通知带 contentIntent，点击进入该任务历史详情 |
| 36 | 版本 | v0.8.2（versionCode 11） |
## v0.9.0 能力扩容·核心（2026-12）
| # | 项目 | 决定 |
|---|------|------|
| 37 | 约束条件 | Task.conditions（带默认空）、ConditionEvaluator 求值；不满足整条跳过并记 SKIPPED |
| 38 | 新动作 | OPEN_URL/HTTP_REQUEST/DND/MEDIA_CONTROL/DIAL_SMS；HTTP 仅 http/https 10s 超时；短信仅打开预填不静默发送 |
| 39 | 试运行/统计 | 整条试运行不写历史；历史统计与 CSV 导出（SAF） |
| 40 | 版本 | v0.9.0（versionCode 12） |
## v0.9.1 事件触发（2026-12）
| # | 项目 | 决定 |
|---|------|------|
| 41 | 事件模型 | Task.triggerType(TIME/EVENT)+eventType+eventThreshold；EVENT 不排时间闹钟 |
| 42 | 接收器 | 开机/充电用 manifest（BootReceiver/PowerReceiver）；电量/WiFi/屏幕用按需 EventMonitorService |
| 43 | 可靠性边界 | 事件受 Doze/厂商杀后台影响，可靠性低于时间触发；无事件任务不常驻 |
| 44 | 版本 | v0.9.1（versionCode 13） |
## v0.9.2 集成与变量（2026-12）
| # | 项目 | 决定 |
|---|------|------|
| 45 | 任务变量 | Task.variables Map，Template {var:key} 引用；HTTP 请求经 Action.varName 写入运行期变量 |
| 46 | 标签 | Task.tags，列表按标签筛选 |
| 47 | HTTP 集成 | webhook /api/hook/{token}/{id}（路径 token 校验）、单任务 GET、OpenAPI |
| 48 | QS 磁贴 | QuickTileService 触发 SettingsStore.tileTaskId；AppWidget 列入 backlog |
| 49 | 版本 | v0.9.2（versionCode 14） |
## v0.10.0 数据迁移 + 国际化（2026-12）
| # | 项目 | 决定 |
|---|------|------|
| 50 | 可分享配方 | data/TaskRecipe 单任务 JSON（schemaVersion，tasks 数组，兼容导入） |
| 51 | 模板库 | 扩充内置模板 |
| 52 | 备份定稿 | 导出封装 schemaVersion=v1；恢复体检增「一次性过期」检查 |
| 53 | i18n | values-en 资源 + TimeFormat（Locale 感知日期）；完整英文 UI 抽取列为后续（backlog） |
| 54 | 元数据 | fastlane/F-Droid 中英描述与变更日志 |
| 55 | 版本 | v0.10.0（versionCode 15） |

### backlog
- 完整英文界面字符串抽取（Compose 硬编码文案迁移到 strings.xml 并按 Locale 切换）。
- 桌面小组件 AppWidget。
## v1.0.0 稳定化发布（2026-12）
| # | 项目 | 决定 |
|---|------|------|
| 56 | 崩溃兜底 | 全局未捕获异常写本地诊断日志，不上报、不外传 |
| 57 | CI 门禁 | 单测 + Lint（abortOnError）必过；release 走 lintVital |
| 58 | 回归 | 新增全字段序列化回归 TaskSerializationTest |
| 59 | 版本 | v1.0.0（versionCode 16） |

### backlog（v1.0.x）
- 完整英文界面字符串抽取；
- 桌面小组件 AppWidget。
## v1.0.1 完整英文界面（2026-12）
| # | 项目 | 决定 |
|---|------|------|
| 60 | 机制 | Android 字符串资源 values(zh 默认)+values-en(en)，按系统语言切换；Compose 用 stringResource，非组合用 ctx.getString |
| 61 | 覆盖 | 导航/任务列表/编辑/设置/历史/文档/弹窗/枚举标签/调度与动作摘要/ViewModel 消息/主界面/执行结果与通知 |
| 62 | 条件原因 | ConditionEvaluator 注入 labelOf/unmetFormat，纯函数默认为中文（保测试），运行时按资源本地化 |
| 63 | 版本 | v1.0.1（versionCode 17） |

### backlog
- NotificationChannel 名称与 AppLogger 诊断日志仍为中文（系统设置/开发者日志，非主界面）。
- 应用内单独切换语言（不随系统）需 LocaleManager/AppCompat 方案，未包含。

## v1.0.2 英文排版修复（2026-12）
| # | 项目 | 决定 |
|---|------|------|
| 64 | 真机验收 | 经 tailscale + adb 连真机（2411DRN47C / Android 14），用 `cmd locale set-app-locales` 切 en-US 走查主要界面 |
| 65 | Pill 规则 | `Pill` 统一 maxLines=2 + 允许换行；长英文标签不再被父布局压成一字一行 |
| 66 | 自检行布局 | 标题/手动确认标签/说明纵向堆叠，「去设置」按钮移到内容末尾，长英文说明占满整行宽度 |
| 67 | 动作序列标题 | 标题与「N 步 · 长按拖动排序」改为上下堆叠，避免中英混排重叠 |
| 68 | 版本 | v1.0.2（versionCode 18） |

### backlog
- 仍需在英文母语者视角润色个别措辞（当前为直译风格）。
- 应用内单独切换语言（不随系统）仍未包含。

## v1.0.3 分段控件英文排版（2026-12）
| # | 项目 | 决定 |
|---|------|------|
| 69 | 事件类型控件 | 7 项事件类型改用 FlowRow + FilterChip（可换行），不再用等分 SegmentedButton |
| 70 | Segments 单行 | `Segments` 标签统一 maxLines=1，禁止换行撑高控件 |
| 71 | 英文精简 | 过长分段标签统一缩短，保证 2–3 等分内单行可读 |
| 72 | 版本 | v1.0.3（versionCode 19） |

### backlog
- 英文文案仍为直译风格，建议后续由母语者润色。
- 应用内单独切换语言（不随系统）仍未包含。

## v1.0.4 历史记录结构化 + 设置页 InfoRow（2026-12）
| # | 项目 | 决定 |
|---|------|------|
| 73 | 结构化文案 | `HistoryText(key, args)`：key 为 strings 资源名（或特殊 key `condition_unmet`），args 为字符串参数；渲染时按当前语言解析 |
| 74 | 新字段 | `HistoryEntry.messageText`、`StepLogEntry.detailText` 优先显示；旧数据 `message`/`detail` 保留兜底 |
| 75 | 旧数据还原 | `LegacyHistoryText` 按已知中英文文案形状反解旧记录（成功/失败文案 + 常见 detail）；解不了回退原文 |
| 76 | 条件未满足 | `ConditionResult.failedType/failedValue/failedUnreadable` + `condition_unmet` 特殊 key 按当前语言渲染 |
| 77 | 其他 | WakeTrampoline 10 条硬编码中文补资源；CSV message 列按当前语言渲染 |
| 78 | InfoRow 修复 | Row 两侧各 weight(1f) 并右对齐值，避免长英文值把标题挤到 0 宽、逐字换行撑出空白 |
| 79 | 版本 | v1.0.4（versionCode 20） |

### backlog
- 仍有部分 detail（HTTP 请求的动态 snippet 等）未结构化（本身无固定文案）。
- 英文文案仍为直译风格，建议后续由母语者润色。

## v1.1.0 设置重构 + 应用内语言切换（2026-12）
| # | 项目 | 决定 |
|---|------|------|
| 80 | 设置信息架构 | 分类入口 + 二级页：首页状态摘要卡 + 6 入口（通用与外观/运行与可靠性/通知与提醒/自动化与集成/数据与备份/关于与更新）；二级页隐藏底部导航，返回回首页 |
| 81 | 通知收纳 | 通知权限、通知渠道、执行通知/声音、测试通知统一归入「通知与提醒」；可靠性自检只保留状态检查 |
| 82 | 语言切换 | 应用内三档 system/zh/en 存 SettingsStore；不引入 AppCompat，由 AppLocale.wrap 包装 Activity/后台 Context，切换时 Activity.recreate() |
| 83 | i18n 审计 | Perm 标题/描述资源化；服务通知/渠道/错误、更新错误、模板变量、漏跑原因、恢复体检、默认文案全部资源化；枚举/结构化替代中文判断 |
| 84 | UI 打磨 | 主题改 2×2 卡片；语言单选对话框；统一顶栏/卡片圆角 20dp/入口行图标容器；行高与触控 ≥48dp；危险操作独立分区 |
| 85 | 边界 | HTTP API 的 TaskMutator 校验错误仍为中文（接口返回，不在界面展示）；日志/诊断内部字段保持英文或历史中文兜底 |
| 86 | 版本 | v1.1.0（versionCode 21） |

### backlog
- 英文文案仍为直译风格，建议后续由母语者润色。
- HTTP API 校验错误与诊断日志尚未按语言本地化。
- 应用内语言与 Android 13+ 系统 per-app language 页面尚未联动。



