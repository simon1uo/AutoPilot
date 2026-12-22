package io.github.simon1uo.autopilot.engine

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.Service
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.os.BatteryManager
import android.os.IBinder
import io.github.simon1uo.autopilot.R
import io.github.simon1uo.autopilot.data.AppLocale
import io.github.simon1uo.autopilot.data.AppLogger
import io.github.simon1uo.autopilot.data.TaskRepository
import io.github.simon1uo.autopilot.model.EventType

/**
 * 事件触发前台监听服务：监听电池、Wi-Fi、屏幕事件并派发命中任务。
 * 仅当存在事件任务且设置开启时由界面/启动流程拉起。
 */
class EventMonitorService : Service() {
    private var lastBattery: Int? = null
    private var lastWifi: Boolean? = null
    private var batteryReceiver: BroadcastReceiver? = null
    private var screenReceiver: BroadcastReceiver? = null
    private var networkCallback: ConnectivityManager.NetworkCallback? = null

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        try {
            startForeground(NOTIFICATION_ID, buildNotification())
        } catch (e: Exception) {
            AppLogger(this).error(TAG, "Foreground start failed: ${e.message}")
        }
        registerBattery()
        registerNetwork()
        registerScreen()
        return START_STICKY
    }

    private fun buildNotification(): Notification {
        val lctx = AppLocale.wrap(this)
        val manager = getSystemService(NotificationManager::class.java)
        manager.createNotificationChannel(
            NotificationChannel(CHANNEL, lctx.getString(R.string.core_event_channel), NotificationManager.IMPORTANCE_LOW)
        )
        return Notification.Builder(lctx, CHANNEL)
            .setSmallIcon(android.R.drawable.ic_dialog_info)
            .setContentTitle(lctx.getString(R.string.core_event_notify_title))
            .setContentText(lctx.getString(R.string.core_event_notify_text))
            .setOnlyAlertOnce(true)
            .setOngoing(true)
            .build()
    }

    private fun registerBattery() {
        if (batteryReceiver != null) return
        val receiver = object : BroadcastReceiver() {
            override fun onReceive(c: Context, i: Intent) {
                runCatching {
                    val level = i.getIntExtra(BatteryManager.EXTRA_LEVEL, -1)
                    val scale = i.getIntExtra(BatteryManager.EXTRA_SCALE, -1)
                    if (level >= 0 && scale > 0) {
                        val percent = level * 100 / scale
                        val prev = lastBattery
                        if (prev == null || prev != percent) {
                            dispatch(EventType.BATTERY_LEVEL, "EVENT_BATTERY", prev, percent)
                        }
                        lastBattery = percent
                    }
                }.onFailure { AppLogger(this@EventMonitorService).error(TAG, "Battery event failed: ${it.message}") }
            }
        }
        batteryReceiver = receiver
        runCatching {
            registerReceiver(receiver, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
        }.onFailure { AppLogger(this).error(TAG, "Battery receiver register failed: ${it.message}") }
    }

    private fun registerNetwork() {
        val cm = getSystemService(ConnectivityManager::class.java) ?: return
        // 初始化基线：以当前活动网络是否为 Wi-Fi 作为起点，避免启动即误报。
        lastWifi = runCatching {
            cm.getNetworkCapabilities(cm.activeNetwork)?.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) == true
        }.getOrDefault(false)
        if (networkCallback != null) return
        val callback = object : ConnectivityManager.NetworkCallback() {
            override fun onAvailable(network: Network) {
                runCatching {
                    val wifi = cm.getNetworkCapabilities(network)
                        ?.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) == true
                    val prev = lastWifi
                    if (prev != wifi) {
                        dispatch(
                            if (wifi) EventType.WIFI_CONNECTED else EventType.WIFI_DISCONNECTED,
                            "EVENT_WIFI", null, null,
                        )
                    }
                    lastWifi = wifi
                }.onFailure { AppLogger(this@EventMonitorService).error(TAG, "Network available failed: ${it.message}") }
            }

            override fun onLost(network: Network) {
                runCatching {
                    if (lastWifi == true) {
                        dispatch(EventType.WIFI_DISCONNECTED, "EVENT_WIFI", null, null)
                    }
                    lastWifi = false
                }.onFailure { AppLogger(this@EventMonitorService).error(TAG, "Network lost failed: ${it.message}") }
            }
        }
        networkCallback = callback
        runCatching { cm.registerDefaultNetworkCallback(callback) }
            .onFailure {
                networkCallback = null
                AppLogger(this).error(TAG, "Network callback register failed: ${it.message}")
            }
    }

    private fun registerScreen() {
        if (screenReceiver != null) return
        val receiver = object : BroadcastReceiver() {
            override fun onReceive(c: Context, i: Intent) {
                runCatching {
                    when (i.action) {
                        Intent.ACTION_SCREEN_ON -> dispatch(EventType.SCREEN_ON, "EVENT_SCREEN", null, null)
                        Intent.ACTION_SCREEN_OFF -> dispatch(EventType.SCREEN_OFF, "EVENT_SCREEN", null, null)
                    }
                }.onFailure { AppLogger(this@EventMonitorService).error(TAG, "Screen event failed: ${it.message}") }
            }
        }
        screenReceiver = receiver
        runCatching {
            registerReceiver(
                receiver,
                IntentFilter().apply {
                    addAction(Intent.ACTION_SCREEN_ON)
                    addAction(Intent.ACTION_SCREEN_OFF)
                },
            )
        }.onFailure { AppLogger(this).error(TAG, "Screen receiver register failed: ${it.message}") }
    }

    private fun dispatch(type: EventType, source: String, prevBattery: Int?, currBattery: Int?) {
        runCatching {
            val tasks = TaskRepository(this).load()
            EventTrigger.matchingTasks(tasks, type, prevBattery, currBattery).forEach { task ->
                TaskRunnerService.enqueue(this, task.id, source)
            }
        }.onFailure { AppLogger(this).error(TAG, "Dispatch $type failed: ${it.message}") }
    }

    override fun onDestroy() {
        runCatching { batteryReceiver?.let { unregisterReceiver(it) } }
        batteryReceiver = null
        runCatching { screenReceiver?.let { unregisterReceiver(it) } }
        screenReceiver = null
        runCatching {
            networkCallback?.let { getSystemService(ConnectivityManager::class.java)?.unregisterNetworkCallback(it) }
        }
        networkCallback = null
        super.onDestroy()
    }

    companion object {
        private const val TAG = "EventMonitorService"
        private const val CHANNEL = "autopilot_event"
        private const val NOTIFICATION_ID = 1003

        fun start(ctx: Context) {
            runCatching {
                ctx.startForegroundService(Intent(ctx, EventMonitorService::class.java))
            }.onFailure { AppLogger(ctx).error(TAG, "Start failed: ${it.message}") }
        }

        fun stop(ctx: Context) {
            runCatching { ctx.stopService(Intent(ctx, EventMonitorService::class.java)) }
                .onFailure { AppLogger(ctx).error(TAG, "Stop failed: ${it.message}") }
        }
    }
}
