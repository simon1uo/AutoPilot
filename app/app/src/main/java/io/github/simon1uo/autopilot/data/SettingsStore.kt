package io.github.simon1uo.autopilot.data

import android.content.Context

/**
 * 应用设置，SharedPreferences 轻量持久化。
 * 附带一次性的 Reactive 通知，可选。
 */
class SettingsStore(ctx: Context) {
    private val sp = ctx.applicationContext.getSharedPreferences("autopilot_settings", Context.MODE_PRIVATE)

    var autoStartOnBoot: Boolean
        get() = sp.getBoolean("auto_start_on_boot", true)
        set(v) = sp.edit().putBoolean("auto_start_on_boot", v).apply()

    /** 事件触发监听：存在事件任务时以前台服务监听系统事件。 */
    var eventMonitorEnabled: Boolean
        get() = sp.getBoolean("event_monitor_enabled", true)
        set(v) = sp.edit().putBoolean("event_monitor_enabled", v).apply()

    /** 应用内语言：system / zh / en —— 见 AppLocale */
    var languageMode: String
        get() = sp.getString("language_mode", "system") ?: "system"
        set(v) = sp.edit().putString("language_mode", v).apply()

    var newTaskEnabledByDefault: Boolean
        get() = sp.getBoolean("new_task_enabled", true)
        set(v) = sp.edit().putBoolean("new_task_enabled", v).apply()

    /** 主题：dark / amoled / light / system —— 见 ThemeMode */
    var themeMode: String
        get() = sp.getString("theme_mode", "dark") ?: "dark"
        set(v) = sp.edit().putString("theme_mode", v).apply()

    var httpAutoStart: Boolean
        get() = sp.getBoolean("http_auto_start", true)
        set(v) = sp.edit().putBoolean("http_auto_start", v).apply()

    var httpPort: Int
        get() = sp.getInt("http_port", 8080)
        set(v) = sp.edit().putInt("http_port", v.coerceIn(1024, 65535)).apply()

    /** HTTP 访问令牌；空字符串 = 不校验（默认）。 */
    var httpToken: String
        get() = sp.getString("http_token", "") ?: ""
        set(v) = sp.edit().putString("http_token", v.trim()).apply()

    var notifyOnTaskRun: Boolean
        get() = sp.getBoolean("notify_on_task_run", true)
        set(v) = sp.edit().putBoolean("notify_on_task_run", v).apply()

    var notifySound: Boolean
        get() = sp.getBoolean("notify_sound", true)
        set(v) = sp.edit().putBoolean("notify_sound", v).apply()

    var autoCheckUpdate: Boolean
        get() = sp.getBoolean("auto_check_update", true)
        set(v) = sp.edit().putBoolean("auto_check_update", v).apply()

    var lastCheckedUpdateVersion: String
        get() = sp.getString("last_checked_update", "") ?: ""
        set(v) = sp.edit().putString("last_checked_update", v).apply()

    /** 自动备份（本机）：默认开启。 */
    var autoBackup: Boolean
        get() = sp.getBoolean("auto_backup", true)
        set(v) = sp.edit().putBoolean("auto_backup", v).apply()

    /** 上次可靠性巡检通知时间（毫秒），0 表示从未通知。 */
    var lastInspectAt: Long
        get() = sp.getLong("last_inspect_at", 0L)
        set(v) = sp.edit().putLong("last_inspect_at", v).apply()

    /** 上次巡检发现需处理的项数。 */
    var lastInspectNeed: Int
        get() = sp.getInt("last_inspect_need", 0)
        set(v) = sp.edit().putInt("last_inspect_need", v).apply()

    /** 快捷设置磁贴要触发的任务 id；0 = 未设置。 */
    var tileTaskId: Long
        get() = sp.getLong("tile_task_id", 0L)
        set(v) = sp.edit().putLong("tile_task_id", v).apply()
}