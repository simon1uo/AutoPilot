package io.github.simon1uo.autopilot.engine

import android.Manifest
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.bluetooth.BluetoothManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.media.AudioManager
import android.net.Uri
import android.net.wifi.WifiManager
import android.os.BatteryManager
import android.os.Build
import android.os.PowerManager
import android.os.SystemClock
import android.os.VibrationEffect
import android.os.Vibrator
import android.view.KeyEvent
import io.github.simon1uo.autopilot.MainActivity
import io.github.simon1uo.autopilot.R
import io.github.simon1uo.autopilot.data.AppLocale
import io.github.simon1uo.autopilot.data.AppLogger
import io.github.simon1uo.autopilot.data.HistoryRepository
import io.github.simon1uo.autopilot.data.SettingsStore
import io.github.simon1uo.autopilot.data.TaskRepository
import io.github.simon1uo.autopilot.data.historyTextOf
import io.github.simon1uo.autopilot.data.renderHistoryText
import io.github.simon1uo.autopilot.model.Action
import io.github.simon1uo.autopilot.model.HistoryText
import io.github.simon1uo.autopilot.model.ActionType
import io.github.simon1uo.autopilot.model.ExecutionEnvironment
import io.github.simon1uo.autopilot.model.HistoryEntry
import io.github.simon1uo.autopilot.model.StepLogEntry
import io.github.simon1uo.autopilot.model.StepStatus
import io.github.simon1uo.autopilot.model.Task
import io.github.simon1uo.autopilot.model.summary
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.net.HttpURLConnection
import java.net.URL

object CoreActions {
    private const val TAG = "CoreActions"
    private val executionLock = Mutex()

    suspend fun runTask(
        ctx: Context,
        task: Task,
        triggerSource: String = "MANUAL",
        scheduledAt: Long? = null,
        onProgress: (Int, Int, String) -> Unit = { _, _, _ -> },
    ): HistoryEntry = executionLock.withLock {
        val startedAt = System.currentTimeMillis()
        val startedElapsed = SystemClock.elapsedRealtime()
        val lctx = AppLocale.wrap(ctx)
        val logger = AppLogger(ctx)
        val power = ctx.getSystemService(PowerManager::class.java)
        val screenOnBefore = power.isInteractive
        val readiness = Permissions.readUnattendedReadiness(ctx)
        val battery = ctx.getSystemService(BatteryManager::class.java)
        val steps = mutableListOf<StepLogEntry>()
        var aborted = false
        logger.info(TAG, "Started taskId=${task.id} source=$triggerSource scheduledAt=$scheduledAt")
        val runtimeVars = task.variables.toMutableMap()

        // 前置条件：全部启用条件均满足才执行后续动作。
        if (task.conditions.any { it.enabled }) {
            val cond = evaluate(lctx, task.conditions)
            if (!cond.passed) {
                val reason = cond.failedReason ?: lctx.getString(R.string.core_condition_unmet_generic)
                val messageText = cond.failedType?.let { t ->
                    HistoryText(
                        "condition_unmet",
                        listOf(t.name, cond.failedValue.toString(), if (cond.failedUnreadable) "1" else "0"),
                    )
                }
                val entry = HistoryEntry(
                    taskId = task.id, taskName = task.name, timestamp = startedAt,
                    success = false, message = reason, messageText = messageText,
                    stepLog = listOf(lctx.getString(R.string.core_step_log_condition_skipped, reason)),
                    triggerSource = triggerSource, scheduledAt = scheduledAt,
                    startedAt = startedAt, finishedAt = System.currentTimeMillis(),
                    durationMs = SystemClock.elapsedRealtime() - startedElapsed,
                    driftMs = scheduledAt?.let { startedAt - it }, warningCount = 0,
                    environment = null, steps = emptyList(),
                )
                withContext(Dispatchers.IO) { HistoryRepository(ctx).add(entry) }
                logger.info(TAG, "Task skipped by condition taskId=${task.id} reason=$reason")
                return@withLock entry
            }
        }

        for ((index, action) in task.actions.withIndex()) {
            onProgress(index + 1, task.actions.size, localizedActionLabel(lctx, action.type))
            val stepStart = SystemClock.elapsedRealtime()
            var attempts = 0
            val result = when {
                aborted -> ActionResult(StepStatus.SKIPPED, lctx.getString(R.string.core_aborted_previous_step), detailText = historyTextOf(lctx, R.string.core_aborted_previous_step))
                !action.enabled -> ActionResult(StepStatus.SKIPPED, lctx.getString(R.string.core_step_disabled), detailText = historyTextOf(lctx, R.string.core_step_disabled))
                else -> {
                    val maxAttempts = if (action.type == ActionType.LAUNCH_APP)
                        1 + task.retryCount.coerceIn(0, 3) else 1
                    var outcome: ActionResult
                    do {
                        attempts++
                        outcome = executeSafely(lctx, action, task.wakeHoldSeconds, task, runtimeVars)
                        if (!outcome.retryable || attempts == maxAttempts) break
                        logger.warn(TAG, "Retry taskId=${task.id} step=$index attempt=$attempts: ${outcome.detail}")
                        delay(1_000)
                    } while (true)
                    outcome
                }
            }
            if (result.status == StepStatus.FAILED && !task.continueOnError) aborted = true
            val step = StepLogEntry(index, action.type, localizedActionLabel(lctx, action.type), localizedActionSummary(lctx, action),
                result.status, SystemClock.elapsedRealtime() - stepStart, attempts, result.detail, result.detailText)
            steps.add(step)
            val message = "taskId=${task.id} step=$index type=${step.type} status=${step.status} " +
                "attempts=$attempts durationMs=${step.durationMs} detail=${step.detail}"
            when (result.status) {
                StepStatus.FAILED -> logger.error(TAG, message)
                StepStatus.RESTRICTED -> logger.warn(TAG, message)
                else -> logger.info(TAG, message)
            }
        }

        val failures = steps.count { it.status == StepStatus.FAILED }
        val warnings = steps.count { it.status == StepStatus.RESTRICTED }
        val success = failures == 0 && warnings == 0
        val messageText = if (success)
            HistoryText("core_success", listOf(steps.count { it.status == StepStatus.SUCCESS }.toString()))
        else HistoryText("core_summary_fail", listOf(failures.toString(), warnings.toString()))
        val message = renderHistoryText(lctx, messageText)
        val entry = HistoryEntry(
            taskId = task.id, taskName = task.name, timestamp = startedAt,
            success = success, message = "", messageText = messageText,
            stepLog = steps.map { "${it.label}: ${it.status}${if (it.detail.isBlank()) "" else " ${it.detail}"}" },
            triggerSource = triggerSource, scheduledAt = scheduledAt,
            startedAt = startedAt, finishedAt = System.currentTimeMillis(),
            durationMs = SystemClock.elapsedRealtime() - startedElapsed,
            driftMs = scheduledAt?.let { startedAt - it }, warningCount = warnings,
            environment = ExecutionEnvironment(
                screenOnBefore, power.isInteractive, readiness.isKeyguardLocked, readiness.isDeviceLocked,
                battery.getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY).takeIf { it in 0..100 },
                battery.isCharging, readiness.isDozeMode, readiness.canScheduleExact,
                readiness.ignoringBatteryOpt, readiness.canDrawOverlays,
            ),
            steps = steps,
        )
        withContext(Dispatchers.IO) { HistoryRepository(ctx).add(entry) }
        logger.info(TAG, "Finished taskId=${task.id} success=$success durationMs=${entry.durationMs} driftMs=${entry.driftMs} warnings=$warnings")
        // 一次性任务执行完成后自动停用并保存，避免残留。
        // 在动作执行之后再停用：TaskRunnerService 会跳过 source=SCHEDULED 且 enabled=false 的任务。
        if (task.onceAt > 0 && task.onceAt <= System.currentTimeMillis()) {
            runCatching {
                withContext(Dispatchers.IO) {
                    TaskRepository(ctx).update<Unit> { list ->
                        val index = list.indexOfFirst { it.id == task.id }
                        if (index >= 0) list[index] = list[index].copy(enabled = false)
                    }
                }
            }.onFailure { logger.warn(TAG, "Disable once task failed: ${it.message}") }
        }
        val settings = SettingsStore(ctx)
        if (settings.notifyOnTaskRun) {
            runCatching { notify(lctx, Template.render(lctx.getString(R.string.core_task_done, task.name, message), Template.varsFrom(lctx, task).copy(variables = runtimeVars)), runNotification = true, sound = settings.notifySound, taskId = task.id) }
                .onFailure { logger.warn(TAG, "Task completion notification failed: ${it.message}") }
        }
        entry
    }

    suspend fun runSingleAction(ctx: Context, action: Action, wakeHoldSeconds: Int = 10): StepLogEntry =
        executionLock.withLock {
            val startedAt = SystemClock.elapsedRealtime()
            val lctx = AppLocale.wrap(ctx)
            val result = if (action.enabled) executeSafely(lctx, action, wakeHoldSeconds)
                else ActionResult(StepStatus.SKIPPED, lctx.getString(R.string.core_step_disabled), detailText = historyTextOf(lctx, R.string.core_step_disabled))
            StepLogEntry(0, action.type, localizedActionLabel(lctx, action.type), localizedActionSummary(lctx, action), result.status,
                SystemClock.elapsedRealtime() - startedAt, if (action.enabled) 1 else 0, result.detail, result.detailText)
        }

    private suspend fun executeSafely(ctx: Context, action: Action, wakeHoldSeconds: Int, task: Task? = null, vars: MutableMap<String,String> = mutableMapOf()): ActionResult =
        try {
            execute(ctx, action, wakeHoldSeconds, task, vars)
        } catch (e: CancellationException) {
            throw e
        } catch (e: SecurityException) {
            ActionResult(StepStatus.RESTRICTED, ctx.getString(R.string.core_restricted_permission, e.message ?: e.javaClass.simpleName), detailText = historyTextOf(ctx, R.string.core_restricted_permission, e.message ?: e.javaClass.simpleName))
        } catch (e: Exception) {
            ActionResult(StepStatus.FAILED, e.message ?: e.javaClass.simpleName)
        }

    private suspend fun execute(ctx: Context, action: Action, holdSeconds: Int, task: Task?, vars: MutableMap<String,String>): ActionResult {
        when (action.type) {
            ActionType.WAKE_SCREEN -> return wakeScreen(ctx, holdSeconds)
            ActionType.LAUNCH_APP -> return launchApp(ctx, action, holdSeconds)
            ActionType.WAIT -> delay(action.waitSeconds.coerceAtLeast(0) * 1000L)
            ActionType.SET_VOLUME -> {
                val audio = ctx.getSystemService(AudioManager::class.java)
                val max = audio.getStreamMaxVolume(AudioManager.STREAM_MUSIC)
                audio.setStreamVolume(AudioManager.STREAM_MUSIC, max * action.volumePercent.coerceIn(0, 100) / 100, 0)
            }
            ActionType.TOGGLE_WIFI -> return toggleWifi(ctx, action.turnOn)
            ActionType.TOGGLE_BLUETOOTH -> return toggleBluetooth(ctx, action.turnOn)
            ActionType.NOTIFY -> {
                val notifications = ctx.getSystemService(NotificationManager::class.java)
                if (!notifications.areNotificationsEnabled() ||
                    notifications.getNotificationChannel("autopilot_task")?.importance == NotificationManager.IMPORTANCE_NONE
                )
                    return ActionResult(StepStatus.RESTRICTED, ctx.getString(R.string.core_notifications_disabled), detailText = historyTextOf(ctx, R.string.core_notifications_disabled))
                val msg = action.message.ifBlank { ctx.getString(R.string.core_default_notify_message) }
                notify(ctx, Template.render(msg, Template.varsFrom(ctx, task ?: Task(name = "")).copy(variables = vars)), taskId = task?.id)
            }
            ActionType.BEEP_VIBRATE -> {
                @Suppress("DEPRECATION")
                val vibrator = ctx.getSystemService(Vibrator::class.java)
                vibrator.vibrate(VibrationEffect.createOneShot(500, VibrationEffect.DEFAULT_AMPLITUDE))
                ctx.getSystemService(AudioManager::class.java).playSoundEffect(AudioManager.FX_KEY_CLICK)
            }
            ActionType.OPEN_URL -> return openUrl(ctx, action)
            ActionType.HTTP_REQUEST -> return httpRequest(ctx, action, vars)
            ActionType.DND -> return setDnd(ctx, action)
            ActionType.MEDIA_CONTROL -> return mediaControl(ctx, action)
            ActionType.DIAL_SMS -> return dialSms(ctx, action)
        }
        return ActionResult()
    }

    @Suppress("DEPRECATION")
    private suspend fun wakeScreen(ctx: Context, holdSeconds: Int): ActionResult {
        val power = ctx.getSystemService(PowerManager::class.java)
        val keyguard = ctx.getSystemService(android.app.KeyguardManager::class.java)
        val lock = if (!power.isInteractive) power.newWakeLock(
            PowerManager.SCREEN_BRIGHT_WAKE_LOCK or PowerManager.ACQUIRE_CAUSES_WAKEUP or
                PowerManager.ON_AFTER_RELEASE, "autopilot:screen"
        ) else null
        try {
            if (lock != null) {
                try {
                    lock.acquire(holdSeconds.coerceIn(1, 60) * 1000L)
                } catch (e: SecurityException) {
                    AppLogger(ctx).warn(TAG, "Screen wake lock denied: ${e.message}")
                }
            }
            if (keyguard.isDeviceLocked) return WakeTrampolineActivity.lockedResult(ctx)
            if (power.isInteractive && !keyguard.isKeyguardLocked) return ActionResult(detail = ctx.getString(R.string.core_screen_already_on), detailText = historyTextOf(ctx, R.string.core_screen_already_on))
            val outcome = WakeTrampolineActivity.run(ctx, holdSeconds)
            return if (power.isInteractive && !keyguard.isKeyguardLocked)
                ActionResult(detail = ctx.getString(R.string.core_screen_already_on), detailText = historyTextOf(ctx, R.string.core_screen_already_on)) else outcome
        } finally {
            if (lock?.isHeld == true) lock.release()
        }
    }

    private suspend fun launchApp(ctx: Context, action: Action, holdSeconds: Int): ActionResult {
        if (action.packageName.isBlank()) return ActionResult(StepStatus.FAILED, ctx.getString(R.string.core_launch_no_package), detailText = historyTextOf(ctx, R.string.core_launch_no_package))
        val keyguard = ctx.getSystemService(android.app.KeyguardManager::class.java)
        if (keyguard.isDeviceLocked) return WakeTrampolineActivity.lockedResult(ctx)
        val explicit = action.activityName.takeIf { it.isNotBlank() }?.let {
            val className = if (it.startsWith(".")) action.packageName + it else it
            Intent(Intent.ACTION_MAIN).setClassName(action.packageName, className)
        }
        val target = explicit?.takeIf { it.resolveActivity(ctx.packageManager) != null }
            ?: ctx.packageManager.getLaunchIntentForPackage(action.packageName)
            ?: return ActionResult(StepStatus.FAILED, ctx.getString(R.string.core_launch_component_not_found, action.packageName), detailText = historyTextOf(ctx, R.string.core_launch_component_not_found, action.packageName))
        return WakeTrampolineActivity.run(ctx, holdSeconds, target.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    }

    @Suppress("DEPRECATION")
    private fun toggleWifi(ctx: Context, on: Boolean): ActionResult {
        val wifi = ctx.applicationContext.getSystemService(WifiManager::class.java)
        if (wifi.isWifiEnabled == on) return ActionResult(detail = ctx.getString(R.string.core_wifi_already_target), detailText = historyTextOf(ctx, R.string.core_wifi_already_target))
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q)
            return ActionResult(StepStatus.RESTRICTED, ctx.getString(R.string.core_wifi_restricted_android10), detailText = historyTextOf(ctx, R.string.core_wifi_restricted_android10))
        return if (wifi.setWifiEnabled(on)) ActionResult(detail = ctx.getString(R.string.core_wifi_request_accepted), detailText = historyTextOf(ctx, R.string.core_wifi_request_accepted))
            else ActionResult(StepStatus.RESTRICTED, ctx.getString(R.string.core_wifi_request_denied), detailText = historyTextOf(ctx, R.string.core_wifi_request_denied))
    }

    @Suppress("DEPRECATION")
    private fun toggleBluetooth(ctx: Context, on: Boolean): ActionResult {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S &&
            ctx.checkSelfPermission(Manifest.permission.BLUETOOTH_CONNECT) != PackageManager.PERMISSION_GRANTED)
            return ActionResult(StepStatus.RESTRICTED, ctx.getString(R.string.core_bluetooth_permission_missing), detailText = historyTextOf(ctx, R.string.core_bluetooth_permission_missing))
        val adapter = ctx.getSystemService(BluetoothManager::class.java)?.adapter
            ?: return ActionResult(StepStatus.FAILED, ctx.getString(R.string.core_bluetooth_no_adapter), detailText = historyTextOf(ctx, R.string.core_bluetooth_no_adapter))
        if (adapter.isEnabled == on) return ActionResult(detail = ctx.getString(R.string.core_bluetooth_already_target), detailText = historyTextOf(ctx, R.string.core_bluetooth_already_target))
        val accepted = if (on) adapter.enable() else adapter.disable()
        return if (accepted) ActionResult(detail = ctx.getString(R.string.core_bluetooth_request_accepted), detailText = historyTextOf(ctx, R.string.core_bluetooth_request_accepted))
            else ActionResult(StepStatus.RESTRICTED, ctx.getString(R.string.core_bluetooth_request_denied), detailText = historyTextOf(ctx, R.string.core_bluetooth_request_denied))
    }

    private suspend fun openUrl(ctx: Context, action: Action): ActionResult {
        val url = action.url.trim()
        if (url.isBlank()) return ActionResult(StepStatus.FAILED, ctx.getString(R.string.core_url_missing), detailText = historyTextOf(ctx, R.string.core_url_missing))
        return try {
            val intent = Intent(Intent.ACTION_VIEW, Uri.parse(url)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            val outcome = WakeTrampolineActivity.run(ctx, 10, intent)
            if (outcome.status == StepStatus.SUCCESS) ActionResult(detail = ctx.getString(R.string.core_url_opened), detailText = historyTextOf(ctx, R.string.core_url_opened)) else outcome
        } catch (e: Exception) {
            ActionResult(StepStatus.FAILED, e.message ?: e.javaClass.simpleName)
        }
    }

    private suspend fun httpRequest(ctx: Context, action: Action, vars: MutableMap<String,String>): ActionResult {
        val url = action.url.trim()
        if (url.isBlank()) return ActionResult(StepStatus.FAILED, ctx.getString(R.string.core_url_missing), detailText = historyTextOf(ctx, R.string.core_url_missing))
        val scheme = runCatching { Uri.parse(url).scheme?.lowercase() }.getOrNull()
        if (scheme != "http" && scheme != "https")
            return ActionResult(StepStatus.RESTRICTED, ctx.getString(R.string.core_url_scheme_unsupported), detailText = historyTextOf(ctx, R.string.core_url_scheme_unsupported))
        return withContext(Dispatchers.IO) {
            try {
                val method = action.httpMethod.ifBlank { "GET" }.uppercase()
                val conn = (URL(url).openConnection() as HttpURLConnection).apply {
                    requestMethod = method
                    connectTimeout = 10_000
                    readTimeout = 10_000
                    action.httpHeaders.lineSequence().forEach { line ->
                        val trimmed = line.trim()
                        if (trimmed.isNotEmpty()) {
                            val idx = trimmed.indexOf(':')
                            if (idx > 0) setRequestProperty(
                                trimmed.substring(0, idx).trim(),
                                trimmed.substring(idx + 1).trim(),
                            )
                        }
                    }
                    if (method == "POST" && action.httpBody.isNotEmpty()) {
                        doOutput = true
                        outputStream.use { it.write(action.httpBody.toByteArray()) }
                    }
                }
                val code = conn.responseCode
                val stream = if (code in 200..399) conn.inputStream else conn.errorStream
                val body = stream?.bufferedReader()?.use { it.readText() } ?: ""
                conn.disconnect()
                val snippet = body.replace("\n", " ").take(512)
                if (action.varName.isNotBlank()) vars[action.varName] = snippet
                ActionResult(detail = "HTTP $code $snippet".trim())
            } catch (e: Exception) {
                ActionResult(StepStatus.FAILED, e.message ?: e.javaClass.simpleName)
            }
        }
    }

    private fun setDnd(ctx: Context, action: Action): ActionResult {
        val notifications = ctx.getSystemService(NotificationManager::class.java)
        if (!notifications.isNotificationPolicyAccessGranted)
            return ActionResult(StepStatus.RESTRICTED, ctx.getString(R.string.core_dnd_access_denied), detailText = historyTextOf(ctx, R.string.core_dnd_access_denied))
        notifications.setInterruptionFilter(
            if (action.turnOn) NotificationManager.INTERRUPTION_FILTER_PRIORITY
            else NotificationManager.INTERRUPTION_FILTER_ALL
        )
        return ActionResult(detail = if (action.turnOn) ctx.getString(R.string.core_dnd_enabled) else ctx.getString(R.string.core_dnd_disabled), detailText = if (action.turnOn) historyTextOf(ctx, R.string.core_dnd_enabled) else historyTextOf(ctx, R.string.core_dnd_disabled))
    }

    private fun mediaControl(ctx: Context, action: Action): ActionResult {
        val keyCode = when (action.mediaCommand.uppercase()) {
            "PLAY", "PAUSE", "PLAY_PAUSE" -> KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE
            "NEXT" -> KeyEvent.KEYCODE_MEDIA_NEXT
            "PREVIOUS" -> KeyEvent.KEYCODE_MEDIA_PREVIOUS
            else -> KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE
        }
        val audio = ctx.getSystemService(AudioManager::class.java)
        audio.dispatchMediaKeyEvent(KeyEvent(KeyEvent.ACTION_DOWN, keyCode))
        audio.dispatchMediaKeyEvent(KeyEvent(KeyEvent.ACTION_UP, keyCode))
        return ActionResult(detail = ctx.getString(R.string.core_media_key_sent), detailText = historyTextOf(ctx, R.string.core_media_key_sent))
    }

    private fun dialSms(ctx: Context, action: Action): ActionResult {
        val number = action.phoneNumber.trim()
        if (number.isBlank()) return ActionResult(StepStatus.FAILED, ctx.getString(R.string.core_phone_missing), detailText = historyTextOf(ctx, R.string.core_phone_missing))
        val sms = action.smsText
        return try {
            val intent = if (sms.isNotBlank())
                Intent(Intent.ACTION_SENDTO, Uri.parse("smsto:$number")).putExtra("sms_body", sms)
            else Intent(Intent.ACTION_DIAL, Uri.parse("tel:$number"))
            intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            ctx.startActivity(intent)
            ActionResult(detail = if (sms.isNotBlank()) ctx.getString(R.string.core_sms_opened) else ctx.getString(R.string.core_dial_opened), detailText = if (sms.isNotBlank()) historyTextOf(ctx, R.string.core_sms_opened) else historyTextOf(ctx, R.string.core_dial_opened))
        } catch (e: Exception) {
            ActionResult(StepStatus.FAILED, e.message ?: e.javaClass.simpleName)
        }
    }

    private fun notify(ctx: Context, message: String, runNotification: Boolean = false, sound: Boolean = true, taskId: Long? = null) {
        val lctx = AppLocale.wrap(ctx)
        val notifications = lctx.getSystemService(NotificationManager::class.java)
        val channelId = if (runNotification) "autopilot_run" else "autopilot_task"
        val channel = NotificationChannel(
            channelId,
            lctx.getString(if (runNotification) R.string.core_notify_channel_run else R.string.core_notify_channel_task),
            if (sound) NotificationManager.IMPORTANCE_DEFAULT else NotificationManager.IMPORTANCE_LOW,
        )
        if (!sound) channel.setSound(null, null)
        notifications.createNotificationChannel(channel)
        val contentIntent = PendingIntent.getActivity(
            lctx, taskId?.toInt() ?: 0,
            Intent(lctx, MainActivity::class.java)
                .putExtra(MainActivity.EXTRA_OPEN_HISTORY_TASK_ID, taskId ?: 0L)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
            PendingIntent.FLAG_IMMUTABLE,
        )
        notifications.notify(System.currentTimeMillis().toInt(), Notification.Builder(lctx, channelId)
            .setSmallIcon(android.R.drawable.ic_dialog_info)
            .setContentTitle("AutoPilot").setContentText(message)
            .setContentIntent(contentIntent).setAutoCancel(true).build())
    }
}
