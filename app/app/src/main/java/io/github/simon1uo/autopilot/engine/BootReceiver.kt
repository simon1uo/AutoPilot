package io.github.simon1uo.autopilot.engine

import android.app.AlarmManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import io.github.simon1uo.autopilot.data.AppLogger
import io.github.simon1uo.autopilot.data.SettingsStore
import io.github.simon1uo.autopilot.data.TaskRepository
import io.github.simon1uo.autopilot.model.EventType

class BootReceiver : BroadcastReceiver() {
    override fun onReceive(ctx: Context, intent: Intent) {
        val action = intent.action
        if (action !in setOf(Intent.ACTION_BOOT_COMPLETED, Intent.ACTION_MY_PACKAGE_REPLACED,
                Intent.ACTION_TIME_CHANGED, Intent.ACTION_TIMEZONE_CHANGED,
                AlarmManager.ACTION_SCHEDULE_EXACT_ALARM_PERMISSION_STATE_CHANGED)) return
        val logger = AppLogger(ctx)
        if (action == Intent.ACTION_BOOT_COMPLETED && !SettingsStore(ctx).autoStartOnBoot) {
            logger.info("BootReceiver", "Boot rescheduling disabled")
            return
        }
        try {
            logger.info("BootReceiver", "Restored ${Scheduler.scheduleAll(ctx)} alarms after $action")
        } catch (e: RuntimeException) {
            logger.error("BootReceiver", "Recovery failed after $action: ${e.message}")
        }
        if (action == Intent.ACTION_BOOT_COMPLETED || action == Intent.ACTION_MY_PACKAGE_REPLACED) {
            runCatching { RuleInspector.notifyIfNeeded(ctx) }
            runCatching {
                TaskRepository(ctx).load().let { EventTrigger.matchingTasks(it, EventType.BOOT) }
                    .forEach { TaskRunnerService.enqueue(ctx, it.id, "EVENT_BOOT") }
            }
        }
    }
}
