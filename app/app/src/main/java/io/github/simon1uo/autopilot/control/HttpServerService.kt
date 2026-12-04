package io.github.simon1uo.autopilot.control

import android.app.*
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.IBinder
import fi.iki.elonen.NanoHTTPD
import io.github.simon1uo.autopilot.data.TaskRepository
import io.github.simon1uo.autopilot.data.SettingsStore
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import io.github.simon1uo.autopilot.engine.TaskRunnerService
import io.github.simon1uo.autopilot.data.AppLogger
import io.github.simon1uo.autopilot.data.HistoryRepository
import io.github.simon1uo.autopilot.engine.Scheduler
import io.github.simon1uo.autopilot.model.Task
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import org.json.JSONObject

/**
 * 内嵌 HTTP 控制服务（NanoHTTPD）。默认 0.0.0.0:8080。
 * GET  /api/tasks            -> 列出任务(JSON)
 * POST /api/tasks            -> 新建任务(JSON body)
 * DELETE /api/tasks/{id}     -> 删除
 * POST /api/tasks/{id}/trigger -> 立即触发
 * POST /api/tasks/{id}/toggle  -> 启停
 * GET  /api/history?limit=50
 * GET  /api/logs?lines=200
 * GET  /api/health
 */
class HttpServerService : Service() {
    data class State(val port: Int? = null, val error: String? = null)

    companion object {
        const val TAG = "AutoPilot/HTTP"
        const val PORT = 8080
        const val EXTRA_STOP = "stop"
        private val _state = MutableStateFlow(State())
        val state = _state.asStateFlow()
        fun start(ctx: Context) {
            val i = Intent(ctx, HttpServerService::class.java).putExtra(EXTRA_STOP, false)
            // 需在 App 前台时调用（Android 12+ 后台启动 FGS 会被系统拒绝）。
            try {
                checkNotNull(ctx.startForegroundService(i))
            } catch (e: Exception) {
                AppLogger(ctx).error(TAG, "Start failed: ${e.message}")
                _state.value = State(port = _state.value.port, error = "无法启动前台服务")
            }
        }
        fun stop(ctx: Context) { ctx.stopService(Intent(ctx, HttpServerService::class.java)) }
        private val json = Json { prettyPrint = true; ignoreUnknownKeys = true; encodeDefaults = true; coerceInputValues = true }
    }

    private var server: Server? = null
    private var activePort: Int = PORT

    override fun onBind(intent: Intent?): IBinder? = null

    private fun bind(port: Int) {
        activePort = port
        val logger = AppLogger(this)
        try {
            startForegroundCompat()
            if (server != null && _state.value.port == port) return
            server?.stop()
            server = Server(applicationContext, port)
            checkNotNull(server).start(NanoHTTPD.SOCKET_READ_TIMEOUT, false)
            _state.value = State(port = port)
            logger.info(TAG, "HTTP server started on port $port")
        } catch (e: Exception) {
            logger.error(TAG, "HTTP server failed on port $port: ${e.message}")
            server?.stop()
            server = null
            _state.value = State(error = "无法监听端口 $port：${e.localizedMessage ?: "启动失败"}")
            stopSelf()
        }
    }

    private fun startForegroundCompat() {
        val channelId = "autopilot_http"
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val nm = getSystemService(NotificationManager::class.java)
            if (nm.getNotificationChannel(channelId) == null) {
                nm.createNotificationChannel(NotificationChannel(channelId, "AutoPilot HTTP", NotificationManager.IMPORTANCE_LOW))
            }
            val n = Notification.Builder(this, channelId)
                .setContentTitle("AutoPilot HTTP 服务运行中")
                .setContentText("端口 $activePort")
                .setSmallIcon(android.R.drawable.ic_dialog_info)
                .build()
            startForeground(1001, n)
        }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.getBooleanExtra(EXTRA_STOP, false) == true) { stopSelf(); return START_NOT_STICKY }
        bind(SettingsStore(this).httpPort)
        return if (server == null) START_NOT_STICKY else START_STICKY
    }

    override fun onTimeout(startId: Int, fgsType: Int) {
        _state.value = State(error = "HTTP 服务运行时间已达到系统上限")
        AppLogger(this).warn(TAG, "HTTP foreground service time budget exhausted")
        stopSelf()
    }

    override fun onDestroy() {
        server?.stop()
        server = null
        _state.value = _state.value.copy(port = null)
        AppLogger(this).info(TAG, "HTTP service stopped")
        super.onDestroy()
    }

    class Server(private val ctx: Context, port: Int) : NanoHTTPD(port) {
        private val repo get() = TaskRepository(ctx)

        override fun serve(session: IHTTPSession): Response {
            val uri = session.uri.trimEnd('/')
            val method = session.method
            val logger = AppLogger(ctx)
            logger.info(TAG, "$method $uri")
            return try {
                when {
                    uri == "/api/health" -> json(200, """{"ok":true,"app":"AutoPilot"}""")
                    uri == "/api/history" && method == Method.GET -> {
                        val limit = session.parameters["limit"]?.firstOrNull()?.toIntOrNull() ?: 50
                        json(200, json.encodeToString(HistoryRepository(ctx).load().take(limit.coerceIn(0, 200))))
                    }
                    uri == "/api/logs" && method == Method.GET -> {
                        val lines = session.parameters["lines"]?.firstOrNull()?.toIntOrNull() ?: 200
                        json(200, json.encodeToString(logger.recentLines(lines)))
                    }
                    uri == "/api/tasks" && method == Method.GET -> {
                        json(200, json.encodeToString(kotlinx.serialization.builtins.ListSerializer(Task.serializer()), repo.load()))
                    }
                    uri == "/api/tasks" && method == Method.POST -> {
                        val body = readBody(session)
                        val t = json.decodeFromString<Task>(body)
                        repo.update { it.add(t) }
                        if (t.enabled) Scheduler.schedule(ctx, t)
                        json(201, json.encodeToString<Task>(t))
                    }
                    uri.matches(Regex("/api/tasks/\\d+/trigger")) && method == Method.POST -> {
                        val id = uri.split("/")[3].toLong()
                        val t = repo.load().firstOrNull { it.id == id }
                        if (t != null) { TaskRunnerService.enqueue(ctx, id, "HTTP_API"); json(200, """{"status":"triggered"}""") }
                        else json(404, """{"error":"not found"}""")
                    }
                    uri.matches(Regex("/api/tasks/\\d+/toggle")) && method == Method.POST -> {
                        val id = uri.split("/")[3].toLong()
                        val updated = repo.update { list ->
                            val index = list.indexOfFirst { it.id == id }
                            list.getOrNull(index)?.copy(enabled = !list[index].enabled)?.also { list[index] = it }
                        }
                        if (updated != null) {
                            Scheduler.schedule(ctx, updated)
                            json(200, json.encodeToString(updated))
                        } else json(404, """{"error":"not found"}""")
                    }
                    uri.matches(Regex("/api/tasks/\\d+")) && method == Method.DELETE -> {
                        val id = uri.split("/").last().toLong()
                        val removed = repo.update { list -> list.filter { it.id == id }.also { list.removeAll(it) } }
                        removed.forEach { Scheduler.cancel(ctx, it) }
                        json(200, """{"status":"deleted"}""")
                    }
                    else -> json(404, """{"error":"unknown endpoint"}""")
                }
            } catch (e: Exception) {
                logger.error(TAG, "$method $uri failed: ${e.message}")
                json(500, """{"error":"${e.message?.replace("\"","'")}"}""")
            }
        }

        private fun readBody(session: IHTTPSession): String {
            // 直接读取原始输入流并按 UTF-8 解码，避免 NanoHTTPD 按 ISO-8859-1 处理导致中文乱码。
            return try {
                val len = session.headers["content-length"]?.toIntOrNull() ?: 0
                if (len <= 0) return "{}"
                val buf = ByteArray(len)
                var off = 0
                val ins = session.inputStream
                while (off < len) {
                    val n = ins.read(buf, off, len - off)
                    if (n <= 0) break
                    off += n
                }
                String(buf, 0, off, Charsets.UTF_8)
            } catch (_: Exception) { "{}" }
        }

        private fun json(code: Int, body: String): Response {
            val bytes = body.toByteArray(Charsets.UTF_8)
            val resp = newFixedLengthResponse(
                Response.Status.lookup(code) ?: Response.Status.OK,
                "application/json; charset=utf-8",
                bytes.inputStream(),
                bytes.size.toLong()
            )
            return resp
        }
    }
}