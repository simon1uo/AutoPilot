package io.github.simon1uo.autopilot.data

import android.content.Context
import android.content.Intent
import io.github.simon1uo.autopilot.engine.Permissions
import io.github.simon1uo.autopilot.model.ActionType
import io.github.simon1uo.autopilot.model.Task
import java.io.File
import java.time.Instant
import java.time.ZoneId

/**
 * 本机自动备份与恢复体检（设计 3.7）。
 *
 * 备份复用 [TaskRepository.exportEnvelope] 的版本封装格式，写入 filesDir/backups，
 * 滚动保留最近 N 份；仅存本机，不外传。
 */
class BackupManager(private val filesDir: File) {
    constructor(ctx: Context) : this(ctx.filesDir)

    private val dir = File(filesDir, "backups")

    data class BackupEntry(val file: File, val timestamp: Long, val count: Int)

    /** 将当前任务快照写入一份新备份，成功后滚动清理旧备份。失败返回 null。 */
    fun backup(tasks: List<Task>): File? = runCatching {
        dir.mkdirs()
        // 文件名取毫秒时间戳；同一毫秒内的连续备份则顺延，保证不覆盖。
        var ts = System.currentTimeMillis()
        var file = File(dir, "tasks-$ts.json")
        while (file.exists()) {
            ts++
            file = File(dir, "tasks-$ts.json")
        }
        val payload = TaskRepository(filesDir).exportEnvelope(tasks)
        file.writeText(payload, Charsets.UTF_8)
        prune()
        file
    }.getOrNull()

    /** 列出全部备份，按时间倒序。count 以解码后的任务数为准，解码失败记 0。 */
    fun listBackups(): List<BackupEntry> {
        val files = dir.listFiles { f -> f.isFile && f.name.startsWith("tasks-") && f.name.endsWith(".json") }
            ?: return emptyList()
        return files.map { file ->
            val timestamp = file.nameWithoutExtension.removePrefix("tasks-").toLongOrNull()
                ?: file.lastModified()
            val count = runCatching {
                TaskRepository(filesDir).decodeTasks(file.readText(Charsets.UTF_8)).size
            }.getOrDefault(0)
            BackupEntry(file, timestamp, count)
        }.sortedByDescending { it.timestamp }
    }

    /** 最近一次备份时间；无备份返回 null。 */
    fun lastBackupTime(): Long? = listBackups().maxOfOrNull { it.timestamp }

    /** 还原一份备份为任务列表。 */
    fun restore(file: File): List<Task> =
        TaskRepository(filesDir).decodeTasks(file.readText(Charsets.UTF_8))

    /** 仅保留最新 keep 份，删除更旧的备份。 */
    fun prune(keep: Int = 10) {
        if (keep < 0) return
        val entries = listBackups()
        if (entries.size <= keep) return
        entries.drop(keep).forEach { runCatching { it.file.delete() } }
    }

    /** 上次备份不在同一本地日期（或从未备份）时需要每日自动备份。 */
    fun shouldAutoBackupDaily(nowMillis: Long = System.currentTimeMillis()): Boolean {
        val last = lastBackupTime() ?: return true
        val zone = ZoneId.systemDefault()
        val lastDate = Instant.ofEpochMilli(last).atZone(zone).toLocalDate()
        val nowDate = Instant.ofEpochMilli(nowMillis).atZone(zone).toLocalDate()
        return lastDate != nowDate
    }

    /**
     * 恢复前体检：目标 App 是否可能未安装 + 缺失的关键权限项。
     * 返回人类可读的问题列表，空列表表示未发现明显问题。
     */
    fun healthCheck(ctx: Context, tasks: List<Task>): List<String> {
        val issues = mutableListOf<String>()
        val pm = ctx.packageManager
        for (task in tasks) {
            for (action in task.actions) {
                if (action.type != ActionType.LAUNCH_APP) continue
                val pkg = action.packageName
                if (pkg.isBlank()) continue
                val installed = runCatching {
                    pm.getLaunchIntentForPackage(pkg) != null ||
                        pm.resolveActivity(
                            Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER).setPackage(pkg),
                            0,
                        ) != null
                }.getOrDefault(false)
                if (!installed) {
                    issues.add("任务「${task.name}」的目标 App「$pkg」可能未安装")
                }
            }
        }
        val readiness = Permissions.readUnattendedReadiness(ctx)
        if (!readiness.canScheduleExact) issues.add("精确闹钟未授权")
        if (!readiness.ignoringBatteryOpt) issues.add("电池优化白名单未开启")
        if (!readiness.canPostNotifications) issues.add("通知权限未开启")
        val now = System.currentTimeMillis()
        for (task in tasks) {
            if (task.onceAt > 0 && task.onceAt < now) {
                issues.add("${task.name} 是一次性任务且已过期")
            }
        }
        return issues
    }
}
