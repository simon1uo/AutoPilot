<div align="center">

<img src="docs/icon-512.png" width="120" alt="AutoPilot icon" />

# AutoPilot

**Minimal Android automation · schedule → wake screen → run actions**

[![CI](https://github.com/simon1uo/AutoPilot/actions/workflows/ci.yml/badge.svg)](https://github.com/simon1uo/AutoPilot/actions/workflows/ci.yml)
[![Release](https://img.shields.io/github/v/release/simon1uo/AutoPilot?include_prereleases&sort=semver)](https://github.com/simon1uo/AutoPilot/releases)
[![License: MIT](https://img.shields.io/badge/License-MIT-D6FF3F.svg)](LICENSE)
[![Platform](https://img.shields.io/badge/Android-8.0%2B%20(API%2026)-D6FF3F.svg)](#)
[![Kotlin](https://img.shields.io/badge/Kotlin-Compose-7F52FF?logo=kotlin&logoColor=white)](#)

[简体中文](README.md) · **[English](README.en.md)** · [Screenshots](#screenshots) · [Contributing](CONTRIBUTING.en.md) · [Release](RELEASE.en.md) · [Privacy](PRIVACY.md)

</div>

---

AutoPilot is an **open-source, free, no-subscription** lightweight Android automation tool that does one simple job:
**wake the screen at a scheduled time and run a sequence of actions** (launch an app, set volume, wait, send a notification…).

All data stays on your device — no upload, no tracking, no ads (see the [Privacy Policy](PRIVACY.md)).

## Table of Contents

- [Features](#features)
- [Screenshots](#screenshots)
- [Download](#download)
- [Quick Start](#quick-start)
- [Build](#build)
- [HTTP Control API](#http-control-api)
- [ADB Control](#adb-control)
- [Data & Privacy](#data--privacy)
- [Tech Stack](#tech-stack)
- [Project Layout](#project-layout)
- [Contributing & License](#contributing--license)

## Features

**Scheduling**
- Fixed time: daily `HH:mm` with weekday selection
- Interval repeat: loop every N minutes / hours (anchor-aligned absolute schedule, no cumulative drift)
- Big/small week alternation: big week Mon–Sat, small week Mon–Fri, rotating weekly with a configurable anchor week
- Chinese workdays: bundled 2025–2027 statutory holiday / make-up workday data; holidays skipped, make-up workdays run as normal, uncovered years fall back to weekdays
- Random time window: pick an execution time within a minute-level `start–end` window, deterministically per task + date (cross-midnight supported)
- One-shot schedule: fire once at a chosen date-time, then auto-disable
- Task-level active window & temporary pause: set an active date range or pause until a date; no triggers while paused/out of window
- Event triggers: boot / power connect·disconnect / battery threshold crossing / Wi-Fi connect·disconnect / screen on·off (subject to Doze / OEM limits; less reliable than time triggers)
- Exact-alarm wake-up that pierces Doze; restores all tasks on boot

**Action sequences**
- Chain multiple actions per task, executed in order; add / delete / drag-handle reorder / per-step enable & dry-run
- 13 action types: Wake screen · Launch app · Wait · Set volume · Wi-Fi toggle · Bluetooth toggle · Notify · Beep/vibrate · Open URL · HTTP request · Do Not Disturb · Media control · Dial/SMS (opens pre-filled, never silent)
- Notification text supports template tokens: `{time}` `{date}` `{weekday}` `{battery}` `{charging}` `{task}` (case-insensitive, unknown tokens kept as-is)

**Execution & history**
- Scheduled, manual, HTTP and ADB triggers share one foreground serial queue: wake trampoline → launch retry → continue or abort on failure
- Structured execution history: trigger source, schedule drift, device environment and per-step results, backward compatible with the old format
- Conditions ("only when"): charging / battery threshold / Wi-Fi / Bluetooth / screen on-off; the whole task is skipped when unmet and recorded
- Whole-task dry-run; history stats (success rate / drift) and CSV export
- Rolling diagnostic log, copyable and shareable
- "Why didn't it run last time" diagnosis: records planned/fired/result; on app open flags likely missed runs with possible causes (undetectable while app isn't running; review-only, not a real-time watchdog)
- Failure notification tap-through: tapping the task-run notification opens that execution's details

**Interaction & settings**
- Task list: readiness hints, templates, running-now and latest result, search, enabled-only filter, pull-to-refresh
- Batch multi-select (enable / disable / delete), task clone, undo delete
- Reliability self-check: summarizes checkable items (exact alarm / notifications / battery whitelist / overlay) and gives brand-specific text paths and deep links for OEM-private permissions such as auto-start / background pop-up (undetectable ones marked "needs manual check"); auto-inspects after upgrade/reboot and shows a downgrade hint
- Data management: JSON import / export, export to file (SAF), on-device auto backup with restore health check, clear all
- Task variables & tags: per-task key-value variables (referenced as `{var:key}` in notification text; HTTP requests can write them) and tags, filterable in the list
- Templates & shareable recipes: more built-in templates; export a single task as a recipe JSON to share, import to restore
- Localization foundation: en resources and locale-aware date/time formatting (full English UI in progress)
- Stability: crash fallback writes a local diagnostic log (no upload); unit tests and Lint enforced as CI gates
- On-device auto backup: backs up on task change or first open of the day (keeps latest 10), pre-restore check for missing apps / permissions
- Multi-theme: dark / pure-black AMOLED / light / follow system (Material 3)
- English UI: all interface text is resource-based and follows the system language (Chinese / English)
- Update check: compares against the latest GitHub release, auto-check on launch + manual check (the `direct` flavor supports in-app self-update)

**Control channels**
- Built-in HTTP control server (default `:8080`) for scripted CRUD, PUT/PATCH updates and immediate runs, with optional Bearer-token auth, HTTP webhook trigger, single-task query and OpenAPI doc; a QS tile to trigger a task
- ADB `am broadcast` command passthrough — no tapping needed for tests

## Screenshots

<div align="center">

| Task list | Edit task | Actions | Add action | Settings · Permissions |
|:---:|:---:|:---:|:---:|:---:|
| <img src="docs/screenshots/01-task-list.png" width="180"/> | <img src="docs/screenshots/02-task-edit.png" width="180"/> | <img src="docs/screenshots/03-task-actions.png" width="180"/> | <img src="docs/screenshots/04-add-action.png" width="180"/> | <img src="docs/screenshots/05-settings.png" width="180"/> |

</div>

## Download

Grab the latest APK from [Releases](https://github.com/simon1uo/AutoPilot/releases).
The stable build is the `direct` flavor (with in-app self-update); every APK ships with a Sigstore cosign supply-chain signature (`.cosign.bundle`).

## Quick Start

1. Install and open the app, then complete **exact alarm / notifications / battery-optimization whitelist** in "Settings → Permissions".
2. Create a task and pick a trigger time (or interval / big-small week / Chinese workdays / random window).
3. Add actions under "Action sequence" — e.g. "Wake screen → Launch app → Wait → Set volume" — reorder by dragging, and configure each action.
4. Save and enable. At the scheduled time the screen wakes and the actions run in order; see the result under "History".

## Build

Requires **JDK 21** and the Android SDK (`platform 36`, `build-tools 35.0.0`):

```bash
export JAVA_HOME=/path/to/jdk-21
export ANDROID_HOME=$HOME/Library/Android/sdk   # adjust to your SDK path
cd app

./gradlew assembleDirectDebug     # direct-flavor debug; release via assembleDirectRelease
# or the foss flavor: assembleFossDebug / assembleFossRelease (no self-update, for F-Droid / stores)

adb install -r app/build/outputs/apk/direct/debug/app-direct-debug.apk
```

## HTTP Control API

The server listens on `http://<phone-ip>:8080` by default and starts automatically with the app (toggle and custom port available in Settings).
All responses are `application/json`.

| Method | Path | Description |
|---|---|---|
| GET | `/api/health` | Health check |
| GET | `/api/tasks` | List all tasks |
| POST | `/api/tasks` | Create a task (body is Task JSON) |
| POST | `/api/tasks/{id}/trigger` | Run now |
| POST | `/api/tasks/{id}/toggle` | Toggle enable/disable |
| DELETE | `/api/tasks/{id}` | Delete |
| PUT | `/api/tasks/{id}` | Full replace (keeps id / order) |
| PATCH | `/api/tasks/{id}` | Partial update (overlay provided fields only) |
| GET | `/api/tasks/{id}` | Get a single task |
| GET | `/api/history?limit=50` | Execution history (up to 200 entries) |
| GET | `/api/logs?lines=200` | Recent diagnostic log |
| GET/POST | `/api/hook/{token}/{id}` | Webhook trigger (path token check, skips the Bearer gate) |
| GET | `/api/openapi.json` | Minimal OpenAPI 3.0 document |

```bash
# List tasks
curl http://<phone-ip>:8080/api/tasks
# Run the task with id=123
curl -X POST http://<phone-ip>:8080/api/tasks/123/trigger
# Full replace (PUT) / partial update (PATCH): keeps id and order
curl -X PUT   http://<phone-ip>:8080/api/tasks/123 -H "Content-Type: application/json" --data-binary @task.json
curl -X PATCH http://<phone-ip>:8080/api/tasks/123 -H "Content-Type: application/json" --data-binary '{"name":"Morning","enabled":false}'
```

**Optional auth**: once an access token is set under "Settings → HTTP control server → Access token", every request except `GET /api/health` must send `Authorization: Bearer <token>` (or `X-Auth-Token`), otherwise `401`. Leave it blank to disable (default). Request body is capped at 1 MiB; larger bodies return `413`.

## ADB Control

```bash
# List tasks
adb shell am broadcast -a io.github.simon1uo.autopilot.CONTROL \
  -n io.github.simon1uo.autopilot/.control.ControlReceiver --es cmd list
# Run now
adb shell am broadcast -a io.github.simon1uo.autopilot.CONTROL \
  -n io.github.simon1uo.autopilot/.control.ControlReceiver --es cmd trigger --el id <id>
# Create a task (wake screen + launch the given app)
adb shell am broadcast -a io.github.simon1uo.autopilot.CONTROL \
  -n io.github.simon1uo.autopilot/.control.ControlReceiver --es cmd create \
  --es name "Wake up" --ei hour 7 --ei minute 0 --es pkg com.android.chrome
```

## Data & Privacy

- Tasks, history and settings live only in this device's private app storage — no upload, no tracking, no ads, no third-party analytics SDK.
- The only network access comes from the update check you enable and the built-in HTTP server (local-network listener only).
- Uninstalling removes all local data. See the [Privacy Policy](PRIVACY.md) and [third-party licenses](LICENSES.md).

## Tech Stack

Kotlin · Jetpack Compose · MVVM · NanoHTTPD · kotlinx.serialization · minSdk 26 / targetSdk 36

## Project Layout

```text
app/                                   # Android project (Gradle wrapper lives in app/)
  app/src/main/java/io/github/simon1uo/autopilot/
    ui/                                # Compose UI (task list / editor / settings / history)
    engine/                            # scheduling, task runner, permissions, update checker
    model/                             # Task / Action / HistoryEntry data models
    data/                              # atomic JSON persistence, settings, logging
    control/                           # HTTP server and ADB broadcast receiver
docs/                                  # icon, screenshots, signing / publishing / decision docs
```

## Contributing & License

- Commit and branch conventions: [CONTRIBUTING.en.md](CONTRIBUTING.en.md) (Conventional Commits + SemVer).
- Release process: [RELEASE.en.md](RELEASE.en.md); signing details: [docs/SIGNING.md](docs/SIGNING.md).
- Licensed under [MIT](LICENSE) © 2026 simon1uo; third-party licenses in [LICENSES.md](LICENSES.md).

> This document ships in both Chinese and English — please keep [README.md](README.md) and [README.en.md](README.en.md) in sync when editing.
