package io.github.simon1uo.autopilot

import android.app.Application
import io.github.simon1uo.autopilot.data.BackupManager
import io.github.simon1uo.autopilot.data.SettingsStore
import io.github.simon1uo.autopilot.data.TaskRepository
import io.github.simon1uo.autopilot.engine.HolidayCalendar

class AutoPilotApp : Application() {
    override fun onCreate() {
        super.onCreate()
        instance = this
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
    }
    companion object {
        lateinit var instance: AutoPilotApp
            private set
        fun repo() = TaskRepository(instance)
    }
}
