package io.github.simon1uo.autopilot.engine

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import io.github.simon1uo.autopilot.data.AppLogger
import io.github.simon1uo.autopilot.data.TaskRepository
import io.github.simon1uo.autopilot.model.EventType

/** 电源连接/断开广播：命中事件任务后入队执行。 */
class PowerReceiver : BroadcastReceiver() {
    override fun onReceive(ctx: Context, intent: Intent) {
        try {
            val type = when (intent.action) {
                Intent.ACTION_POWER_CONNECTED -> EventType.POWER_CONNECTED
                Intent.ACTION_POWER_DISCONNECTED -> EventType.POWER_DISCONNECTED
                else -> return
            }
            val tasks = TaskRepository(ctx).load()
            EventTrigger.matchingTasks(tasks, type).forEach { task ->
                TaskRunnerService.enqueue(ctx, task.id, "EVENT_POWER")
            }
            AppLogger(ctx).info(TAG, "Power event ${intent.action} handled")
        } catch (e: Exception) {
            AppLogger(ctx).error(TAG, "Power event failed: ${e.message}")
        }
    }

    companion object {
        private const val TAG = "PowerReceiver"
    }
}
