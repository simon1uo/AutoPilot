package io.github.simon1uo.autopilot.engine

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import io.github.simon1uo.autopilot.MainActivity
import io.github.simon1uo.autopilot.data.AppLogger
import io.github.simon1uo.autopilot.data.TaskRepository
import io.github.simon1uo.autopilot.model.Task
import java.time.Instant
import java.time.ZoneId

object Scheduler {
    private const val TAG = "Scheduler"

    private fun manager(ctx: Context) = ctx.getSystemService(AlarmManager::class.java)

    private fun fireIntent(ctx: Context, task: Task) = Intent(ctx, AlarmReceiver::class.java).apply {
        action = AlarmReceiver.ACTION_FIRE
        putExtra(AlarmReceiver.EXTRA_TASK_ID, task.id)
    }

    fun canScheduleExact(ctx: Context): Boolean =
        Build.VERSION.SDK_INT < Build.VERSION_CODES.S || manager(ctx).canScheduleExactAlarms()

    fun schedule(ctx: Context, task: Task): Long? {
        val next = if (task.enabled) nextTriggerMillis(task) else null
        if (next == null) {
            cancel(ctx, task)
            return null
        }
        val logger = AppLogger(ctx)
        return try {
            val alarm = manager(ctx)
            cancelLegacy(ctx, task)
            val intent = fireIntent(ctx, task).apply {
                data = Uri.parse("autopilot://alarm/${task.id}")
                putExtra(AlarmReceiver.EXTRA_SCHEDULED_AT, next)
            }
            val operation = PendingIntent.getBroadcast(ctx, 0, intent,
                PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
            val exact = if (canScheduleExact(ctx)) {
                val showIntent = PendingIntent.getActivity(ctx, 0, Intent(ctx, MainActivity::class.java),
                    PendingIntent.FLAG_IMMUTABLE)
                try {
                    alarm.setAlarmClock(AlarmManager.AlarmClockInfo(next, showIntent), operation)
                    true
                } catch (e: SecurityException) {
                    logger.warn(TAG, "Exact alarm denied taskId=${task.id}: ${e.message}")
                    false
                }
            } else false
            if (!exact) alarm.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, next, operation)
            logger.info(TAG, "Scheduled taskId=${task.id} scheduledAt=$next exact=$exact")
            next
        } catch (e: RuntimeException) {
            logger.error(TAG, "Schedule failed taskId=${task.id}: ${e.message}")
            null
        }
    }

    private fun cancelLegacy(ctx: Context, task: Task) {
        PendingIntent.getBroadcast(ctx, task.id.toInt(), fireIntent(ctx, task),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_NO_CREATE)?.let {
            manager(ctx).cancel(it)
            it.cancel()
        }
    }

    fun cancel(ctx: Context, task: Task) {
        try {
            cancelLegacy(ctx, task)
            val intent = fireIntent(ctx, task).setData(Uri.parse("autopilot://alarm/${task.id}"))
            PendingIntent.getBroadcast(ctx, 0, intent,
                PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_NO_CREATE)?.let {
                manager(ctx).cancel(it)
                it.cancel()
                AppLogger(ctx).info(TAG, "Cancelled taskId=${task.id}")
            }
        } catch (e: RuntimeException) {
            AppLogger(ctx).error(TAG, "Cancel failed taskId=${task.id}: ${e.message}")
        }
    }

    fun scheduleAll(ctx: Context): Int = TaskRepository(ctx).load().count { schedule(ctx, it) != null }

    fun cancelAll(ctx: Context) = TaskRepository(ctx).load().forEach { cancel(ctx, it) }

    fun nextTriggerMillis(task: Task): Long? = computeNextTriggerMillis(task, System.currentTimeMillis())

    fun computeNextTriggerMillis(task: Task, nowMillis: Long): Long? {
        if (task.intervalMinutes > 0) return nowMillis + task.intervalMinutes * 60_000L
        if (task.hour !in 0..23 || task.minute !in 0..59) return null
        val zone = ZoneId.systemDefault()
        val today = Instant.ofEpochMilli(nowMillis).atZone(zone).toLocalDate()
        for (offset in 0L..7L) {
            val date = today.plusDays(offset)
            if (task.daysOfWeek.getOrNull(date.dayOfWeek.value - 1) != true) continue
            val localTime = date.atTime(task.hour, task.minute)
            val candidate = localTime.atZone(zone).toInstant().toEpochMilli()
            if (candidate > nowMillis) return candidate
        }
        return null
    }
}
