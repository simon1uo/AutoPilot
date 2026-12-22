package io.github.simon1uo.autopilot.model

import kotlinx.serialization.Serializable

/**
 * 结构化历史文案：字符串资源名（如 "core_success"）+ 格式化参数。
 * 显示时按当前语言解析，因此切换语言后旧记录也会跟着变。
 * 旧记录没有该字段（null）时，回退使用已渲染的 message / detail 文本。
 */
@Serializable
data class HistoryText(
    val key: String = "",
    val args: List<String> = emptyList(),
)

@Serializable
data class HistoryEntry(
    val id: Long = System.currentTimeMillis(),
    val taskId: Long,
    val taskName: String,
    val timestamp: Long = System.currentTimeMillis(),
    val success: Boolean,
    val message: String = "",
    /** 结构化摘要（新记录写入，优先于 message） */
    val messageText: HistoryText? = null,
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
    /** 结构化步骤详情（新记录写入，优先于 detail） */
    val detailText: HistoryText? = null,
)

@Serializable
enum class StepStatus { SUCCESS, FAILED, SKIPPED, RESTRICTED }
