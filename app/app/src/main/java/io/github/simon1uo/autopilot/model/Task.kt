package io.github.simon1uo.autopilot.model

import kotlinx.serialization.Serializable

/** 调度周期：每周固定星期 / 大小周交替。 */
@Serializable
enum class WeekPeriod { WEEKLY, ALTERNATING, CN_WORKDAY }

/**
 * 一个自动化任务：定时规则 + 一串按顺序执行的动作。
 */
@Serializable
data class Task(
    val id: Long = System.currentTimeMillis(),
    val name: String = "新任务",
    val enabled: Boolean = true,
    /* 时间 (每天 HH:mm)；随机窗口模式下为窗口开始时间 */
    val hour: Int = 7,
    val minute: Int = 0,
    /* 星期几，下标 0=周一 .. 6=周日（仅 WEEKLY 周期使用） */
    val daysOfWeek: List<Boolean> = List(7) { true },
    /* 重复间隔（分钟），0 = 不启用间隔，仅每天固定时间 */
    val intervalMinutes: Int = 0,
    /* 动作序列（按顺序执行），默认给两个：亮屏 + 启动App */
    val actions: List<Action> = listOf(Action.wake(), Action.launch("", "", "")),
    /* 列表展示顺序（越小越靠前） */
    val order: Int = 0,
    val retryCount: Int = 1,
    val continueOnError: Boolean = true,
    val wakeHoldSeconds: Int = 10,
    /* 调度周期：每周 / 大小周 */
    val weekPeriod: WeekPeriod = WeekPeriod.WEEKLY,
    /* 大小周锚定：某一个大周内任意一天的 epochDay（仅 ALTERNATING 使用） */
    val bigWeekAnchorEpochDay: Long = 0L,
    /* 时间区间随机：开启后在 [hour:minute, windowEndHour:windowEndMinute] 内随机，支持跨午夜 */
    val randomWindow: Boolean = false,
    val windowEndHour: Int = 0,
    val windowEndMinute: Int = 0,
    /* 间隔循环锚点（epoch 毫秒）；0 表示用任务 id 作锚，避免累计漂移 */
    val intervalAnchorMillis: Long = 0L,
    /* 一次性触发时刻（epoch 毫秒）；0 表示非一次性 */
    val onceAt: Long = 0L,
    /* 临时暂停到该 epoch 毫秒；0=未暂停 */
    val pausedUntil: Long = 0L,
    /* 生效起始 epoch 毫秒；0=不限 */
    val activeFrom: Long = 0L,
    /* 生效截止 epoch 毫秒；0=不限 */
    val activeUntil: Long = 0L,
    /* 前置条件，全部满足才执行；旧 JSON 无该字段时默认空 */
    val conditions: List<Condition> = emptyList(),
    /* 触发方式：时间 / 事件（旧 JSON 无该字段时按时间触发） */
    val triggerType: TriggerType = TriggerType.TIME,
    /* 事件类型（仅事件触发使用） */
    val eventType: EventType? = null,
    /* 事件阈值（如电量百分比） */
    val eventThreshold: Int = 0,
    /* 任务级变量，模板中通过 {var:key} 引用；旧 JSON 无该字段时默认空 */
    val variables: Map<String, String> = emptyMap(),
    /* 标签，用于分类/筛选；旧 JSON 无该字段时默认空 */
    val tags: List<String> = emptyList(),
) {
    val hasAnyDay: Boolean get() = daysOfWeek.any { it }
    val isAlternating: Boolean get() = weekPeriod == WeekPeriod.ALTERNATING
    val isCnWorkday: Boolean get() = weekPeriod == WeekPeriod.CN_WORKDAY
    val timeText: String
        get() {
            if (triggerType == TriggerType.EVENT) return eventType?.label ?: "事件触发"
            return when {
                intervalMinutes > 0 -> "每 ${intervalMinutes} 分钟"
                randomWindow -> windowText()
                else -> String.format("%02d:%02d", hour, minute)
            }
        }

    /** 08:10–08:15 随机；跨午夜时结束显示「次日HH:mm」。 */
    fun windowText(): String {
        val starts = hour * 60 + minute
        val ends = windowEndHour * 60 + windowEndMinute
        val crossDay = ends <= starts
        val end = String.format("%02d:%02d", windowEndHour, windowEndMinute)
        return String.format("%02d:%02d–%s%s 随机", hour, minute, if (crossDay) "次日" else "", end)
    }
}
