package io.github.simon1uo.autopilot.data

import android.content.Context
import io.github.simon1uo.autopilot.engine.UnattendedReadiness
import io.github.simon1uo.autopilot.model.Task
import kotlinx.serialization.Serializable
import kotlinx.serialization.decodeFromString
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.io.File

/**
 * 单个任务的运行时观测（设计 3.6「上次为何没跑」诊断）。
 *
 * - lastScheduledFor：最近一次成功排程的「计划触发时刻」。
 * - lastScheduledAt：最近一次成功排程的「实际排程时刻」。
 * - lastFiredAt：最近一次 AlarmReceiver 收到触发的时刻。
 * - lastOutcome：最近一次执行结果（成功/受限/失败）。
 */
@Serializable
data class TaskRuntime(
    val lastScheduledFor: Long = 0L,
    val lastScheduledAt: Long = 0L,
    val lastFiredAt: Long = 0L,
    val lastOutcome: String = "",
)

/**
 * 运行时状态持久化（runtime.json，与 tasks.json 分离，不进备份）。
 * 全部为 best-effort 观测，读写失败只会降级为空结果，不影响主流程。
 */
class RuntimeStateRepository(private val filesDir: File) {
    constructor(ctx: Context) : this(ctx.filesDir)

    private val file = File(filesDir, "runtime.json")
    private val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
        prettyPrint = true
    }
    private val lock = Any()

    enum class LeakReason { EXACT_ALARM, BATTERY_OPT, DOZE, DEVICE_LOCKED, OEM_RESTRICTION }

    /** 一次疑似漏跑：计划时刻 + 可能原因（由界面按当前语言渲染）。 */
    data class Leak(val taskId: Long, val scheduledFor: Long, val reasons: List<LeakReason>)

    fun load(): Map<Long, TaskRuntime> = synchronized(lock) {
        try {
            if (!file.exists()) return emptyMap()
            json.decodeFromString<Map<Long, TaskRuntime>>(file.readText())
        } catch (e: Exception) {
            AppLogger(filesDir).error("RuntimeStateRepository", "Read failed: ${e.message}")
            emptyMap()
        }
    }

    fun save(map: Map<Long, TaskRuntime>) = synchronized(lock) {
        try {
            file.replaceText(json.encodeToString(map))
        } catch (e: Exception) {
            AppLogger(filesDir).error("RuntimeStateRepository", "Write failed: ${e.message}")
        }
    }

    fun recordScheduled(taskId: Long, scheduledFor: Long, scheduledAt: Long = System.currentTimeMillis()) =
        mutate(taskId) { it.copy(lastScheduledFor = scheduledFor, lastScheduledAt = scheduledAt) }

    fun recordFired(taskId: Long, firedAt: Long = System.currentTimeMillis()) =
        mutate(taskId) { it.copy(lastFiredAt = firedAt) }

    fun recordOutcome(taskId: Long, outcome: String) =
        mutate(taskId) { it.copy(lastOutcome = outcome) }

    fun remove(taskId: Long) {
        val states = load().toMutableMap()
        if (states.remove(taskId) != null) save(states)
    }

    fun prune(validIds: Set<Long>) {
        val states = load()
        val kept = states.filterKeys { it in validIds }
        if (kept.size != states.size) save(kept)
    }

    private fun mutate(taskId: Long, change: (TaskRuntime) -> TaskRuntime) {
        val states = load().toMutableMap()
        states[taskId] = change(states[taskId] ?: TaskRuntime())
        save(states)
    }

    companion object {
        /**
         * 纯函数检测疑似漏跑：对每个启用且有观测记录的任务，若已超过计划时刻 + 容差，
         * 却从未在计划时刻之后触发过，则判为漏跑，并附当前权限/Doze/锁屏快照给出的可能原因。
         * 按计划时刻升序返回。
         */
        fun detectLeaks(
            tasks: List<Task>,
            states: Map<Long, TaskRuntime>,
            nowMillis: Long,
            readiness: UnattendedReadiness,
            toleranceMillis: Long = 120_000L,
        ): List<Leak> = tasks.mapNotNull { task ->
            val state = states[task.id] ?: return@mapNotNull null
            if (!task.enabled) return@mapNotNull null
            if (state.lastScheduledFor <= 0L) return@mapNotNull null
            if (nowMillis <= state.lastScheduledFor + toleranceMillis) return@mapNotNull null
            if (state.lastFiredAt >= state.lastScheduledFor) return@mapNotNull null
            val reasons = mutableListOf<LeakReason>()
            if (!readiness.canScheduleExact) reasons.add(LeakReason.EXACT_ALARM)
            if (!readiness.ignoringBatteryOpt) reasons.add(LeakReason.BATTERY_OPT)
            if (readiness.isDozeMode) reasons.add(LeakReason.DOZE)
            if (readiness.isDeviceLocked) reasons.add(LeakReason.DEVICE_LOCKED)
            reasons.add(LeakReason.OEM_RESTRICTION)
            Leak(task.id, state.lastScheduledFor, reasons)
        }.sortedBy { it.scheduledFor }
    }
}
