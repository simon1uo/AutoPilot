package io.github.simon1uo.autopilot.engine

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import io.github.simon1uo.autopilot.data.AppLogger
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
