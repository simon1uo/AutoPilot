package io.github.simon1uo.autopilot.control

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.util.Log
import io.github.simon1uo.autopilot.R
import io.github.simon1uo.autopilot.data.AppLocale
import io.github.simon1uo.autopilot.data.TaskRepository
import io.github.simon1uo.autopilot.engine.TaskRunnerService
import io.github.simon1uo.autopilot.data.AppLogger
import io.github.simon1uo.autopilot.engine.Scheduler
import io.github.simon1uo.autopilot.model.Action
import io.github.simon1uo.autopilot.model.Task
import io.github.simon1uo.autopilot.model.WeekPeriod
import java.time.LocalDate

/**
 * ADB 直通控制。示例：
 *   adb shell am broadcast -a io.github.simon1uo.autopilot.CONTROL \
 *     -n io.github.simon1uo.autopilot/.control.ControlReceiver --es cmd list
 *   adb ... --es cmd trigger --el id 123
 *   adb ... --es cmd create --es name "起床" --ei hour 7 --ei minute 0 \\
 *       --es pkg com.android.chrome
 */
class ControlReceiver : BroadcastReceiver() {
    companion object { const val TAG = "AutoPilot/Ctl"; const val ACTION = "io.github.simon1uo.autopilot.CONTROL" }

    override fun onReceive(ctx: Context, intent: Intent) {
        if (intent.action != ACTION) return
        val logger = AppLogger(ctx)
        val cmd = intent.getStringExtra("cmd") ?: "list"
        val repo = TaskRepository(ctx)
        val list = repo.load()
        logger.info(TAG, "Control cmd=$cmd tasks=${list.size}")
        try {
            when (cmd) {
                "list" -> list.forEach { t -> Log.i(TAG, "  [${t.id}] ${t.name} en=${t.enabled} ${t.timeText} actions=${t.actions.size}") }
                "trigger" -> {
                    val id = intent.getLongExtra("id", -1L)
                    if (list.any { it.id == id }) TaskRunnerService.enqueue(ctx, id, "ADB_CONTROL")
                    else logger.warn(TAG, "Task not found id=$id")
                }
                "create" -> {
                    val pkg = intent.getStringExtra("pkg") ?: ""
                    val label = intent.getStringExtra("label") ?: pkg
                    val acts = mutableListOf<Action>(Action.wake())
                    if (pkg.isNotBlank()) acts.add(Action.launch(pkg, intent.getStringExtra("activity") ?: "", label))
                    val t = Task(
                        name = intent.getStringExtra("name") ?: AppLocale.wrap(ctx).getString(R.string.core_default_adb_task),
                        hour = intent.getIntExtra("hour", 7),
                        minute = intent.getIntExtra("minute", 0),
                        intervalMinutes = intent.getIntExtra("interval", 0),
                        weekPeriod = when (intent.getStringExtra("weekPeriod")?.lowercase()) {
                            "alternating" -> WeekPeriod.ALTERNATING
                            "cn_workday", "cnworkday", "cn" -> WeekPeriod.CN_WORKDAY
                            else -> WeekPeriod.WEEKLY
                        },
                        bigWeekAnchorEpochDay = intent.getLongExtra("anchorEpochDay", LocalDate.now().toEpochDay()),
                        randomWindow = intent.getBooleanExtra("random", false),
                        windowEndHour = intent.getIntExtra("endHour", 0),
                        windowEndMinute = intent.getIntExtra("endMinute", 0),
                        actions = acts,
                    )
                    repo.update { it.add(t) }
                    Scheduler.schedule(ctx, t)
                    logger.info(TAG, "Created task ${t.id}")
                }
                "http-start" -> { HttpServerService.start(ctx); logger.info(TAG, "HTTP start requested") }
                "http-stop" -> { HttpServerService.stop(ctx); logger.info(TAG, "HTTP stop requested") }
                "delete" -> {
                    val id = intent.getLongExtra("id", -1L)
                    val removed = repo.update { tasks -> tasks.filter { it.id == id }.also { tasks.removeAll(it) } }
                    removed.forEach { Scheduler.cancel(ctx, it) }
                    logger.info(TAG, "Deleted taskId=$id count=${removed.size}")
                }
            }
        } catch (e: Exception) {
            logger.error(TAG, "Control cmd=$cmd failed: ${e.message}")
        }
    }
}
