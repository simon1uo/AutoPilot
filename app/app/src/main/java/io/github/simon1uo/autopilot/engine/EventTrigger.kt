package io.github.simon1uo.autopilot.engine

import io.github.simon1uo.autopilot.model.EventType
import io.github.simon1uo.autopilot.model.Task
import io.github.simon1uo.autopilot.model.TriggerType

/** 事件触发匹配的纯逻辑，无 Android 依赖，便于 JVM 单测。 */
object EventTrigger {
    /** 电量是否从阈值上方下穿到阈值或以下（含等于）。prev/curr 缺失一律不匹配。 */
    fun crossedDown(prevBattery: Int?, currBattery: Int?, threshold: Int): Boolean =
        prevBattery != null && currBattery != null && prevBattery > threshold && currBattery <= threshold

    fun matches(
        task: Task,
        eventType: EventType,
        prevBattery: Int? = null,
        currBattery: Int? = null,
    ): Boolean {
        if (!task.enabled) return false
        if (task.triggerType != TriggerType.EVENT) return false
        if (task.eventType != eventType) return false
        return when (eventType) {
            EventType.BATTERY_LEVEL -> crossedDown(prevBattery, currBattery, task.eventThreshold)
            else -> true
        }
    }

    fun matchingTasks(
        tasks: List<Task>,
        eventType: EventType,
        prevBattery: Int? = null,
        currBattery: Int? = null,
    ): List<Task> = tasks.filter { matches(it, eventType, prevBattery, currBattery) }
}
