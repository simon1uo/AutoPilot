package io.github.simon1uo.autopilot.engine

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.Service
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.IBinder
import android.os.PowerManager
import io.github.simon1uo.autopilot.R
import io.github.simon1uo.autopilot.data.AppLocale
import io.github.simon1uo.autopilot.data.AppLogger
import io.github.simon1uo.autopilot.data.RuntimeStateRepository
import io.github.simon1uo.autopilot.data.TaskRepository
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class TaskRunnerService : Service() {
    private var latestStartId = 0

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        latestStartId = startId
        val request = intent?.let {
            Request(it.getLongExtra("taskId", -1), it.getStringExtra("source") ?: "MANUAL",
                it.getLongExtra("scheduledAt", -1).takeIf { time -> time >= 0 })
        }
        try {
            if (foreground !== this) {
                startForeground(NOTIFICATION_ID, notification("AutoPilot", AppLocale.wrap(this).getString(R.string.core_runner_waiting)))
                foreground = this
            }
        } catch (e: RuntimeException) {
            AppLogger(this).error(TAG, "Foreground promotion failed: ${e.message}")
            stopSelfResult(startId)
        }
        if (request != null) submit(applicationContext, request)
        else stopSelfResult(startId)
        return START_NOT_STICKY
    }

    override fun onDestroy() {
        if (foreground === this) foreground = null
        super.onDestroy()
    }

    override fun onTimeout(startId: Int, fgsType: Int) {
        AppLogger(this).warn(TAG, "Foreground execution budget exhausted")
        stopSelf()
    }

    private fun notification(title: String, message: String): Notification {
        val lctx = AppLocale.wrap(this)
        getSystemService(NotificationManager::class.java).createNotificationChannel(
            NotificationChannel(CHANNEL, lctx.getString(R.string.core_runner_channel), NotificationManager.IMPORTANCE_LOW)
        )
        return Notification.Builder(lctx, CHANNEL)
            .setSmallIcon(android.R.drawable.ic_dialog_info)
            .setContentTitle(title)
            .setContentText(message)
            .setOnlyAlertOnce(true)
            .setOngoing(true)
            .apply {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S)
                    setForegroundServiceBehavior(Notification.FOREGROUND_SERVICE_IMMEDIATE)
            }
            .build()
    }

    private fun progress(name: String, message: String) {
        runCatching {
            getSystemService(NotificationManager::class.java)
                .notify(NOTIFICATION_ID, notification(name, message))
        }.onFailure { AppLogger(this).warn(TAG, "Progress notification failed: ${it.message}") }
    }

    private data class Request(val taskId: Long, val source: String, val scheduledAt: Long?)

    companion object {
        private const val TAG = "TaskRunnerService"
        private const val CHANNEL = "autopilot_runner"
        private const val NOTIFICATION_ID = 1002
        private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
        private val _runningTaskId = MutableStateFlow<Long?>(null)
        val runningTaskId = _runningTaskId.asStateFlow()
        private val queue = Channel<Pair<Context, Request>>(Channel.UNLIMITED)

        // Accessed on Main. A service start and a coroutine fallback share the same consumer.
        private var foreground: TaskRunnerService? = null
        private var pending = 0

        init {
            scope.launch {
                for ((ctx, request) in queue) {
                    try {
                        runRequest(ctx, request)
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: Exception) {
                        AppLogger(ctx).error(TAG, "Execution failed taskId=${request.taskId}: ${e.message}")
                    } finally {
                        pending--
                        if (pending == 0) foreground?.let {
                            it.stopSelfResult(it.latestStartId)
                            foreground = null
                        }
                    }
                }
            }
        }

        fun enqueue(ctx: Context, taskId: Long, triggerSource: String = "MANUAL", scheduledAt: Long? = null) {
            val app = ctx.applicationContext
            val intent = Intent(app, TaskRunnerService::class.java)
                .putExtra("taskId", taskId)
                .putExtra("source", triggerSource)
            if (scheduledAt != null) intent.putExtra("scheduledAt", scheduledAt)
            try {
                app.startForegroundService(intent) ?: error("Task runner service unavailable")
            } catch (e: RuntimeException) {
                AppLogger(app).error(TAG, "Foreground start failed taskId=$taskId, using coroutine fallback: ${e.message}")
                scope.launch { submit(app, Request(taskId, triggerSource, scheduledAt)) }
            }
        }

        private fun submit(ctx: Context, request: Request) {
            pending++
            queue.trySend(ctx to request).getOrThrow()
            AppLogger(ctx).info(TAG, "Queued taskId=${request.taskId} source=${request.source}")
        }

        private suspend fun runRequest(ctx: Context, request: Request) {
            val logger = AppLogger(ctx)
            val power = ctx.getSystemService(PowerManager::class.java)
            val lock = power.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "autopilot:runner")
            try {
                lock.acquire(5 * 60_000L)
                val task = withContext(Dispatchers.IO) {
                    TaskRepository(ctx).load().firstOrNull { it.id == request.taskId }
                }
                if (task == null || (request.source == "SCHEDULED" && !task.enabled)) {
                    logger.warn(TAG, "Skipped unavailable taskId=${request.taskId}")
                    return
                }
                _runningTaskId.value = task.id
                val lctx = AppLocale.wrap(ctx)
                foreground?.progress(task.name, lctx.getString(R.string.core_runner_preparing))
                val entry = CoreActions.runTask(ctx, task, request.source, request.scheduledAt) { index, total, label ->
                    foreground?.progress(task.name, lctx.getString(R.string.core_runner_progress, index, total, label))
                }
                runCatching {
                    RuntimeStateRepository(ctx).recordOutcome(
                        task.id,
                        if (entry.success) "成功" else if (entry.warningCount > 0) "受限" else "失败",
                    )
                }
            } finally {
                _runningTaskId.value = null
                if (lock.isHeld) lock.release()
            }
        }
    }
}
