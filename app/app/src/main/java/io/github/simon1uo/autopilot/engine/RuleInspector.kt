package io.github.simon1uo.autopilot.engine

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import io.github.simon1uo.autopilot.MainActivity
import io.github.simon1uo.autopilot.R
import io.github.simon1uo.autopilot.data.AppLocale
import io.github.simon1uo.autopilot.data.AppLogger
import io.github.simon1uo.autopilot.data.SettingsStore

/**
 * 升级 / ROM 变更巡检 + 降级提示（v0.8.2）。
 *
 * 开机或应用更新后复查可靠性设置，若存在需处理项且距上次提醒已满阈值，
 * 发一条通知让用户回到可靠性自检页，避免系统升级后权限被重置却无人察觉。
 */
object RuleInspector {
    private const val TAG = "RuleInspector"
    private const val CHANNEL_ID = "autopilot_reliability"
    private const val NOTIFY_ID = 9901

    /** 复用 ReliabilityAdvisor 的检查清单。 */
    fun inspect(ctx: Context): List<ReliabilityAdvisor.CheckItem> = ReliabilityAdvisor.checklist(AppLocale.wrap(ctx))

    /** 纯函数：是否需要提醒。needActionCount>0 且从未提醒或距上次提醒已满 minIntervalMs。 */
    fun shouldNotify(
        needActionCount: Int,
        lastNotifyAt: Long,
        nowMillis: Long,
        minIntervalMs: Long = 24L * 60 * 60 * 1000,
    ): Boolean = needActionCount > 0 && (lastNotifyAt <= 0L || nowMillis - lastNotifyAt >= minIntervalMs)

    /** 巡检并在需要时发通知；整段 try/catch 记日志，绝不抛出。 */
    fun notifyIfNeeded(ctx: Context) {
        try {
            val need = inspect(ctx).count { it.status == ReliabilityAdvisor.Status.NEED_ACTION }
            val store = SettingsStore(ctx)
            val now = System.currentTimeMillis()
            if (shouldNotify(need, store.lastInspectAt, now)) {
                val lctx = AppLocale.wrap(ctx)
                val notifications = lctx.getSystemService(NotificationManager::class.java)
                notifications.createNotificationChannel(
                    NotificationChannel(CHANNEL_ID, lctx.getString(R.string.eng_inspector_channel_name), NotificationManager.IMPORTANCE_DEFAULT)
                )
                val contentIntent = PendingIntent.getActivity(
                    lctx, 0,
                    Intent(lctx, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
                    PendingIntent.FLAG_IMMUTABLE,
                )
                notifications.notify(NOTIFY_ID, Notification.Builder(lctx, CHANNEL_ID)
                    .setSmallIcon(android.R.drawable.ic_dialog_info)
                    .setContentTitle(lctx.getString(R.string.eng_inspector_notify_title))
                    .setContentText(lctx.getString(R.string.eng_inspector_notify_body, need))
                    .setContentIntent(contentIntent)
                    .setAutoCancel(true)
                    .build())
                store.lastInspectAt = now
                store.lastInspectNeed = need
            }
            AppLogger(ctx).info(TAG, "Rule inspect complete need=$need")
        } catch (e: Exception) {
            runCatching { AppLogger(ctx).error(TAG, "Rule inspect failed: ${e.message}") }
        }
    }
}
