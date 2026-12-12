package io.github.simon1uo.autopilot.engine

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import io.github.simon1uo.autopilot.MainActivity
import io.github.simon1uo.autopilot.data.AppLogger
import io.github.simon1uo.autopilot.data.RuntimeStateRepository
import io.github.simon1uo.autopilot.data.TaskRepository
import io.github.simon1uo.autopilot.model.Task
import io.github.simon1uo.autopilot.model.TriggerType
import io.github.simon1uo.autopilot.model.WeekPeriod
import java.time.Instant
import java.time.LocalDate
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
            runCatching { RuntimeStateRepository(ctx).recordScheduled(task.id, next) }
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
        // 事件任务不排时间闹钟。
        if (task.triggerType == TriggerType.EVENT) return null
        // 受临时暂停影响：最早可触发时刻至少晚于 now 与 pausedUntil。
        val floor = maxOf(nowMillis, task.pausedUntil)
        // 一次性任务：仅在未来触发一次，过期/暂停/超出生效窗口即不再触发。
        if (task.onceAt > 0) {
            return if (task.onceAt > floor &&
                (task.activeFrom <= 0 || task.onceAt >= task.activeFrom) &&
                (task.activeUntil <= 0 || task.onceAt <= task.activeUntil)
            ) task.onceAt else null
        }
        // 间隔循环：绝对对齐到 anchor（无累计漂移），每次落在 anchor + n*interval 上。
        if (task.intervalMinutes > 0) {
            val intervalMs = task.intervalMinutes * 60_000L
            val anchor = if (task.intervalAnchorMillis > 0) task.intervalAnchorMillis else task.id
            val from = maxOf(floor, task.activeFrom)
            val candidate = if (from < anchor) anchor else {
                val k = Math.floorDiv(from - anchor, intervalMs) + 1
                anchor + k * intervalMs
            }
            return if (task.activeUntil > 0 && candidate > task.activeUntil) null else candidate
        }
        if (task.hour !in 0..23 || task.minute !in 0..59) return null
        if (task.randomWindow) {
            if (task.windowEndHour !in 0..23 || task.windowEndMinute !in 0..59) return null
            if (windowLengthMinutes(task) == 0) return null
        }
        val zone = ZoneId.systemDefault()
        val today = Instant.ofEpochMilli(nowMillis).atZone(zone).toLocalDate()
        // 从昨天起遍历，覆盖跨午夜区间；最多向后 8 天（大小周最长间隔一周）。
        for (offset in -1L..8L) {
            val date = today.plusDays(offset)
            if (!isAllowedDay(task, date)) continue
            val candidate = triggerInstantOn(task, date, zone)
            if (candidate <= nowMillis) continue
            if (task.activeFrom > 0 && candidate < task.activeFrom) continue
            if (task.pausedUntil > nowMillis && candidate <= task.pausedUntil) continue
            if (task.activeUntil > 0 && candidate > task.activeUntil) return null
            return candidate
        }
        return null
    }

    /** 指定日期若执行，其触发时刻（固定时刻，或随机窗口内的确定性时刻）。 */
    fun triggerInstantOn(task: Task, date: LocalDate, zone: ZoneId = ZoneId.systemDefault()): Long {
        val offsetMinutes = if (task.randomWindow) randomOffsetMinutes(task, date) else 0L
        return date.atTime(task.hour, task.minute)
            .plusMinutes(offsetMinutes)
            .atZone(zone).toInstant().toEpochMilli()
    }

    /** 随机窗口长度（分钟），支持跨午夜；0 表示开始=结束（无效）。 */
    fun windowLengthMinutes(task: Task): Int {
        val start = task.hour * 60 + task.minute
        val end = task.windowEndHour * 60 + task.windowEndMinute
        var span = end - start
        if (span < 0) span += 24 * 60
        return span
    }

    /** 该任务在指定日期是否排班。 */
    fun isAllowedDay(task: Task, date: LocalDate): Boolean = when (task.weekPeriod) {
        WeekPeriod.WEEKLY -> task.daysOfWeek.getOrNull(date.dayOfWeek.value - 1) == true
        WeekPeriod.ALTERNATING -> {
            val dow = date.dayOfWeek.value // 1=周一 .. 7=周日
            if (isBigWeek(task.bigWeekAnchorEpochDay, date.toEpochDay())) dow in 1..6 else dow in 1..5
        }
        WeekPeriod.CN_WORKDAY -> HolidayCalendar.isWorkday(date)
    }

    /** 以 anchor 所在周为「大周」，逐周交替；判断 date 所在周是否为大周。 */
    fun isBigWeek(anchorEpochDay: Long, dateEpochDay: Long): Boolean {
        val weeks = Math.floorDiv(mondayEpochDay(dateEpochDay) - mondayEpochDay(anchorEpochDay), 7L)
        return Math.floorMod(weeks, 2L) == 0L
    }

    private fun mondayEpochDay(epochDay: Long): Long =
        epochDay - Math.floorMod(epochDay + 3, 7L)

    /** 在窗口内确定性地取一个分钟偏移（[0, span]）。 */
    private fun randomOffsetMinutes(task: Task, date: LocalDate): Long {
        val span = windowLengthMinutes(task)
        if (span <= 0) return 0L
        val seed = mix64(task.id * 0x9E3779B97F4A7C15uL.toLong() + date.toEpochDay())
        return Math.floorMod(mix64(seed), (span + 1).toLong())
    }

    /** SplitMix64，保证跨进程/跨版本稳定。 */
    private fun mix64(value: Long): Long {
        var z = value
        z = (z xor (z ushr 30)) * -0x40a7b892e31b1a47L // 0xBF58476D1CE4E5B9
        z = (z xor (z ushr 27)) * -0x6b2fb644ecceee15L // 0x94D049BB133111EB
        return z xor (z ushr 31)
    }
}
