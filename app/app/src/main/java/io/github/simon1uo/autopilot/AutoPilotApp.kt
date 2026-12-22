package io.github.simon1uo.autopilot

import android.app.Application
import android.content.res.Configuration
import io.github.simon1uo.autopilot.data.AppLocale
import io.github.simon1uo.autopilot.data.AppLogger
import io.github.simon1uo.autopilot.data.BackupManager
import io.github.simon1uo.autopilot.data.SettingsStore
import io.github.simon1uo.autopilot.data.TaskRepository
import io.github.simon1uo.autopilot.engine.HolidayCalendar

class AutoPilotApp : Application() {
    override fun onCreate() {
        super.onCreate()
        instance = this
        AppLocale.init(this)
        HolidayCalendar.ensureLoaded(this)
        // v0.8.1 本机自动备份：先做每日首次备份，再挂保存回调（顺序不可颠倒）。
        runCatching {
            val settings = SettingsStore(this)
            if (settings.autoBackup) {
                val bm = BackupManager(this)
                if (bm.shouldAutoBackupDaily()) bm.backup(TaskRepository(this).load())
            }
        }
        TaskRepository.onSaved = { tasks ->
            runCatching {
                if (SettingsStore(instance).autoBackup) BackupManager(instance).backup(tasks)
            }
        }
        // v1.0.0 崩溃兜底：未捕获异常先落本地诊断日志，再交回系统默认处理（不上报、不外传）。
        val previousHandler = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { thread, throwable ->
            runCatching { AppLogger(this).error("Crash", "Uncaught in ${thread.name}: ${throwable.stackTraceToString()}") }
            previousHandler?.uncaughtException(thread, throwable)
        }
    }
    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        AppLocale.onSystemConfigurationChanged()
    }

    companion object {
        lateinit var instance: AutoPilotApp
            private set
        fun repo() = TaskRepository(instance)
    }
}
