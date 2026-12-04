package io.github.simon1uo.autopilot.model

import kotlinx.serialization.Serializable

@Serializable
data class HistoryEntry(
    val id: Long = System.currentTimeMillis(),
    val taskId: Long,
    val taskName: String,
    val timestamp: Long = System.currentTimeMillis(),
    val success: Boolean,
    val message: String = "",
    val stepLog: List<String> = emptyList(),
    val triggerSource: String = "MANUAL",
    val scheduledAt: Long? = null,
    val startedAt: Long = timestamp,
    val finishedAt: Long = timestamp,
    val durationMs: Long = 0,
    val driftMs: Long? = null,
    val warningCount: Int = 0,
    val environment: ExecutionEnvironment? = null,
    val steps: List<StepLogEntry> = emptyList(),
)

@Serializable
data class ExecutionEnvironment(
    val screenOnBefore: Boolean,
    val screenOnAfter: Boolean,
    val keyguardLocked: Boolean,
    val deviceLocked: Boolean,
    val batteryPercent: Int?,
    val isCharging: Boolean,
    val isDozeMode: Boolean,
    val canScheduleExact: Boolean,
    val ignoringBatteryOpt: Boolean,
    val canDrawOverlays: Boolean,
)

@Serializable
data class StepLogEntry(
    val index: Int,
    val type: ActionType,
    val label: String,
    val summary: String,
    val status: StepStatus,
    val durationMs: Long,
    val attempts: Int,
    val detail: String = "",
)

@Serializable
enum class StepStatus { SUCCESS, FAILED, SKIPPED, RESTRICTED }
