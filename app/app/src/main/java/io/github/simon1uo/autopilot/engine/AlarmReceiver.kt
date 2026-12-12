package io.github.simon1uo.autopilot.engine

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import io.github.simon1uo.autopilot.data.AppLogger
import io.github.simon1uo.autopilot.data.RuntimeStateRepository
import io.github.simon1uo.autopilot.data.TaskRepository

class AlarmReceiver : BroadcastReceiver() {
    override fun onReceive(ctx: Context, intent: Intent) {
        if (intent.action != ACTION_FIRE) return
        val id = intent.getLongExtra(EXTRA_TASK_ID, -1L)
        val scheduledAt = intent.getLongExtra(EXTRA_SCHEDULED_AT, -1L).takeIf { it >= 0 }
        val task = TaskRepository(ctx).load().firstOrNull { it.id == id && it.enabled }
        val logger = AppLogger(ctx)
        if (task == null) {
            logger.info("AlarmReceiver", "Ignored alarm taskId=$id")
            return
        }
        runCatching { RuntimeStateRepository(ctx).recordFired(id) }
        if (task.onceAt > 0) {
            // 一次性任务：取消残留闹钟（用 disabled 副本触发 cancel，不改仓储状态），立即入队执行；
            // 执行完成后由 CoreActions 将该任务 enabled 置 false 并保存，避免残留。
            // 注意：不能在此处先把 enabled 置 false 再入队 —— TaskRunnerService 会跳过
            // source=SCHEDULED 且 enabled=false 的任务，导致一次性动作永不执行。
            Scheduler.schedule(ctx, task.copy(enabled = false))
            logger.info("AlarmReceiver", "Received once taskId=$id scheduledAt=$scheduledAt")
            TaskRunnerService.enqueue(ctx, id, "SCHEDULED", scheduledAt)
            return
        }
        val next = Scheduler.schedule(ctx, task)
        logger.info("AlarmReceiver", "Received taskId=$id scheduledAt=$scheduledAt next=$next")
        TaskRunnerService.enqueue(ctx, id, "SCHEDULED", scheduledAt)
    }

    companion object {
        const val ACTION_FIRE = "io.github.simon1uo.autopilot.ALARM_FIRE"
        const val EXTRA_TASK_ID = "task_id"
        const val EXTRA_SCHEDULED_AT = "scheduled_at"
    }
}
