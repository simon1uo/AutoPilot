<div align="center">

<img src="docs/icon-512.png" width="120" alt="AutoPilot 图标" />

# AutoPilot

**极简 Android 自动化 · 定时 → 唤醒屏幕 → 编排动作**

[![CI](https://github.com/simon1uo/AutoPilot/actions/workflows/ci.yml/badge.svg)](https://github.com/simon1uo/AutoPilot/actions/workflows/ci.yml)
[![Release](https://img.shields.io/github/v/release/simon1uo/AutoPilot?include_prereleases&sort=semver)](https://github.com/simon1uo/AutoPilot/releases)
[![License: MIT](https://img.shields.io/badge/License-MIT-D6FF3F.svg)](LICENSE)
[![Platform](https://img.shields.io/badge/Android-8.0%2B%20(API%2026)-D6FF3F.svg)](#)
[![Kotlin](https://img.shields.io/badge/Kotlin-Compose-7F52FF?logo=kotlin&logoColor=white)](#)

**[简体中文](README.md)** · [English](README.en.md) · [截图](#截图--screenshots) · [贡献](CONTRIBUTING.md) · [发布](RELEASE.md) · [隐私](PRIVACY.md)

</div>

---

AutoPilot 是一款**开源、免费、无订阅**的轻量 Android 自动化工具，只专注一件简单的事：
**在指定时间自动唤醒屏幕，并按顺序执行一串动作**（打开 App、调音量、等待、发通知……）。

所有数据仅保存在本地设备，不上传、不追踪、无广告（见[隐私政策](PRIVACY.md)）。

## 目录

- [功能特性](#功能特性)
- [截图](#截图--screenshots)
- [下载](#下载)
- [快速上手](#快速上手)
- [构建](#构建)
- [HTTP 控制 API](#http-控制-api)
- [ADB 直通](#adb-直通)
- [数据与隐私](#数据与隐私)
- [技术栈](#技术栈)
- [项目结构](#项目结构)
- [贡献与许可](#贡献与许可)

## 功能特性

**调度**
- 固定时间：每天 `HH:mm`，可勾选星期几
- 间隔重复：每 N 分钟 / 小时循环（以任务锚点绝对对齐，无累计漂移）
- 大小周交替：大周周一~周六、小周周一~周五逐周轮换，可指定参考周锚定
- 中国工作日：内置 2025–2027 法定节假日 / 调休数据，节假日跳过、调休照常，未覆盖年份按工作日兜底
- 时间区间随机：在 `开始–结束` 分钟级窗口内，按「任务 + 日期」确定性抽取执行时刻（支持跨午夜）
- 一次性定时：指定某天某时触发一次，触发后自动停用
- 任务级生效窗口与临时暂停：可设生效起止日期，或临时暂停到某日，期间不触发
- 事件触发：开机完成 / 充电·断电 / 电量阈值穿越 / WiFi 连断 / 屏幕亮灭（受 Doze / 厂商限制，可靠性低于时间触发）
- 精确闹钟唤醒，可穿透 Doze 待机；开机自动恢复全部任务

**动作序列**
- 一个任务可编排多个动作，按顺序执行，支持添加 / 删除 / 拖拽手柄排序 / 单步启停与试运行
- 13 种动作类型：唤醒屏幕 · 启动 App · 等待 · 调节音量 · WiFi 开关 · 蓝牙开关 · 发送通知 · 提示音/震动 · 打开 URL · HTTP 请求 · 勿扰模式 · 媒体控制 · 拨号/短信（打开预填，不静默发送）
- 通知文本支持变量占位符：`{time}` `{date}` `{weekday}` `{battery}` `{charging}` `{task}`（大小写不敏感，未知原样保留）

**执行与记录**
- 定时、手动、HTTP、ADB 触发共用前台串行队列：唤醒跳板 → 启动重试 → 失败可继续或中止
- 结构化执行历史：记录触发来源、调度漂移、设备环境与逐步结果，兼容旧历史格式
- 约束条件（仅当）：充电中 / 电量阈值 / WiFi / 蓝牙 / 屏幕亮灭，不满足则整条任务跳过并记录
- 整条任务试运行；历史统计（成功率 / 漂移）与 CSV 导出
- 滚动诊断日志，可复制或分享
- 「上次为何没跑」诊断：记录计划/触发/结果，打开 App 回看疑似漏跑并给出可能原因（应用未运行时无法检测，非实时守护）
- 失败通知直达：任务执行通知点击进入该次执行详情

**交互与设置**
- 任务列表：就绪度提示、模板、正在执行与最近结果、搜索、仅启用筛选、下拉刷新
- 批量多选（启用 / 停用 / 删除）、任务克隆、删除撤销
- 可靠性自检：汇总精确闹钟 / 通知 / 电池白名单 / 悬浮窗等可查项，并为自启动 / 后台弹出界面等厂商私有权限给出机型化文字路径与深链（无法检测项标「需手动确认」）；升级/重启后自动巡检并给出降级提示
- 数据管理：JSON 导入 / 导出、导出到文件（SAF）、本机自动备份与恢复体检、清空
- 任务变量与标签：任务内键值变量（通知文本用 `{var:key}` 引用，HTTP 请求可写入变量）与标签，列表可按标签筛选
- 模板库与可分享配方：内置更多模板；单任务可导出为配方 JSON（分享），导入即可还原
- 本地化基础：en 资源与按 Locale 格式化的日期时间（完整英文界面持续完善）
- 稳定性：崩溃兜底写入本地诊断日志（不上报、不外传）；单元测试与 Lint 作为 CI 门禁
- 本机自动备份：任务变更或每日首次打开自动备份（保留最近 10 份），恢复前体检缺失 App / 权限
- 多主题：深色 / 纯黑 AMOLED / 浅色 / 跟随系统（Material 3）
- 英文界面：全部界面文案已资源化，跟随系统语言显示中文 / English
- 版本更新：对比 GitHub 最新版本，启动自动检查 + 手动检查（`direct` 渠道支持应用内自更新）

**控制通道**
- 内建 HTTP 控制服务（默认 `:8080`），脚本化增删改查、PUT/PATCH 更新与立即执行，可选 Bearer Token 鉴权、HTTP webhook 触发、单任务查询与 OpenAPI 文档；QS 磁贴一键触发任务
- ADB `am broadcast` 命令直通，测试无需手动点屏

## 截图 / Screenshots

<div align="center">

| 任务列表 / Task list | 编辑任务 / Edit task | 动作序列 / Actions | 添加动作 / Add action | 设置·权限中心 / Settings |
|:---:|:---:|:---:|:---:|:---:|
| <img src="docs/screenshots/01-task-list.png" width="180"/> | <img src="docs/screenshots/02-task-edit.png" width="180"/> | <img src="docs/screenshots/03-task-actions.png" width="180"/> | <img src="docs/screenshots/04-add-action.png" width="180"/> | <img src="docs/screenshots/05-settings.png" width="180"/> |

</div>

## 下载

前往 [Releases](https://github.com/simon1uo/AutoPilot/releases) 下载最新 APK。
稳定版为 `direct` 渠道（带应用内自更新），每个 APK 附带 Sigstore cosign 供应链签名（`.cosign.bundle`）。

## 快速上手

1. 安装并打开 App，在「设置 → 权限中心」依次完成**精确闹钟 / 通知 / 电池优化白名单**等授权。
2. 新建任务：选择触发时间（或间隔 / 大小周 / 中国工作日 / 随机窗口）。
3. 在「动作序列」中添加动作，例如「唤醒屏幕 → 启动 App → 等待 → 调节音量」，拖动排序并配置参数。
4. 保存并启用。到点后自动唤醒屏幕并按顺序执行；执行结果可在「历史」中查看。

## 构建

需要 **JDK 21** 与 Android SDK（`platform 36`、`build-tools 35.0.0`）：

```bash
export JAVA_HOME=/path/to/jdk-21
export ANDROID_HOME=$HOME/Library/Android/sdk   # 按本机 SDK 路径调整
cd app

./gradlew assembleDirectDebug     # direct 渠道 Debug；正式包用 assembleDirectRelease
# 或 foss 渠道：assembleFossDebug / assembleFossRelease（无自更新，供 F-Droid / 商店）

adb install -r app/build/outputs/apk/direct/debug/app-direct-debug.apk
```

## HTTP 控制 API

服务默认监听 `http://<手机IP>:8080`，App 启动后自动运行（可在设置中开关并自定义端口）。
所有响应均为 `application/json`。

| 方法 | 路径 | 说明 |
|---|---|---|
| GET | `/api/health` | 健康检查 |
| GET | `/api/tasks` | 列出所有任务 |
| POST | `/api/tasks` | 新建任务（body 为 Task JSON） |
| POST | `/api/tasks/{id}/trigger` | 立即执行 |
| POST | `/api/tasks/{id}/toggle` | 启停切换 |
| DELETE | `/api/tasks/{id}` | 删除 |
| PUT | `/api/tasks/{id}` | 全量替换任务（保留 id / order） |
| PATCH | `/api/tasks/{id}` | 局部更新任务（仅覆盖给出的字段） |
| GET | `/api/tasks/{id}` | 查询单个任务 |
| GET | `/api/history?limit=50` | 执行历史（最多 200 条） |
| GET | `/api/logs?lines=200` | 最近诊断日志 |
| GET/POST | `/api/hook/{token}/{id}` | Webhook 触发（路径 token 校验，免 Bearer 闸门） |
| GET | `/api/openapi.json` | 最小 OpenAPI 3.0 文档 |

```bash
# 列出任务
curl http://<手机IP>:8080/api/tasks
# 立即执行 id=123 的任务
curl -X POST http://<手机IP>:8080/api/tasks/123/trigger
# 全量替换（PUT）/ 局部更新（PATCH）：保留 id 与 order
curl -X PUT   http://<手机IP>:8080/api/tasks/123 -H "Content-Type: application/json" --data-binary @task.json
curl -X PATCH http://<手机IP>:8080/api/tasks/123 -H "Content-Type: application/json" --data-binary '{"name":"早班","enabled":false}'
```

**可选鉴权**：在「设置 → HTTP 控制服务 → 访问令牌」填入 token 后，除 `GET /api/health` 外所有请求需带 `Authorization: Bearer <token>`（或 `X-Auth-Token`），否则返回 `401`；留空则不校验（默认）。请求体上限 1 MiB，超出返回 `413`。

## ADB 直通

```bash
# 列出任务
adb shell am broadcast -a io.github.simon1uo.autopilot.CONTROL \
  -n io.github.simon1uo.autopilot/.control.ControlReceiver --es cmd list
# 立即执行
adb shell am broadcast -a io.github.simon1uo.autopilot.CONTROL \
  -n io.github.simon1uo.autopilot/.control.ControlReceiver --es cmd trigger --el id <id>
# 新建任务（唤醒屏幕 + 启动指定 App）
adb shell am broadcast -a io.github.simon1uo.autopilot.CONTROL \
  -n io.github.simon1uo.autopilot/.control.ControlReceiver --es cmd create \
  --es name "起床" --ei hour 7 --ei minute 0 --es pkg com.android.chrome
```

## 数据与隐私

- 任务、历史与设置仅保存在本机应用私有目录，不上传、不追踪、无广告、无第三方分析 SDK。
- 唯一联网行为来自你主动开启的版本检查与内建 HTTP 服务（仅局域网监听）。
- 卸载即删除全部本地数据。详见[隐私政策](PRIVACY.md)与[第三方许可](LICENSES.md)。

## 技术栈

Kotlin · Jetpack Compose · MVVM · NanoHTTPD · kotlinx.serialization · minSdk 26 / targetSdk 36

## 项目结构

```text
app/                                   # Android 工程（Gradle wrapper 位于 app/）
  app/src/main/java/io/github/simon1uo/autopilot/
    ui/                                # Compose 界面（任务列表 / 编辑 / 设置 / 历史）
    engine/                            # 调度、任务执行、权限、更新检查
    model/                             # Task / Action / HistoryEntry 数据模型
    data/                              # 原子 JSON 持久化、设置、日志
    control/                           # HTTP 服务与 ADB 广播接收器
docs/                                  # 图标、截图、签名 / 发布 / 决策文档
```

## 贡献与许可

- 提交与分支规范见 [CONTRIBUTING.md](CONTRIBUTING.md)（Conventional Commits + SemVer）。
- 发包流程见 [RELEASE.md](RELEASE.md)，签名说明见 [docs/SIGNING.md](docs/SIGNING.md)。
- 项目采用 [MIT](LICENSE) 许可 © 2026 simon1uo，第三方开源许可见 [LICENSES.md](LICENSES.md)。

> 本文档提供中英两个版本，修改时请同步更新 [README.md](README.md) 与 [README.en.md](README.en.md)。
