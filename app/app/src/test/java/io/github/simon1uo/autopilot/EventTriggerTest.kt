package io.github.simon1uo.autopilot

import io.github.simon1uo.autopilot.engine.EventTrigger
import io.github.simon1uo.autopilot.model.EventType
import io.github.simon1uo.autopilot.model.Task
import io.github.simon1uo.autopilot.model.TriggerType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class EventTriggerTest {

    private fun eventTask(
        eventType: EventType = EventType.BOOT,
        enabled: Boolean = true,
        threshold: Int = 0,
    ) = Task(
        enabled = enabled,
        triggerType = TriggerType.EVENT,
        eventType = eventType,
        eventThreshold = threshold,
    )

    // ---- crossedDown 边界 ----

    @Test
    fun crossedDownPassesWhenPrevAboveAndCurrAtOrBelowThreshold() {
        assertTrue(EventTrigger.crossedDown(51, 50, 50)) // 恰好落到阈值（含等于）
        assertTrue(EventTrigger.crossedDown(80, 20, 50))
    }

    @Test
    fun crossedDownFailsWhenCurrStillAboveThreshold() {
        assertFalse(EventTrigger.crossedDown(80, 60, 50))
    }

    @Test
    fun crossedDownFailsWhenPrevAtThreshold() {
        // 只认「从上方下穿」，prev 等于阈值不算。
        assertFalse(EventTrigger.crossedDown(50, 20, 50))
    }

    @Test
    fun crossedDownFailsWhenEitherIsNull() {
        assertFalse(EventTrigger.crossedDown(null, 20, 50))
        assertFalse(EventTrigger.crossedDown(80, null, 50))
        assertFalse(EventTrigger.crossedDown(null, null, 50))
    }

    // ---- matches ----

    @Test
    fun matchesRequiresEnabledEventTriggerAndSameEventType() {
        assertTrue(EventTrigger.matches(eventTask(EventType.BOOT), EventType.BOOT))
        // 未启用
        assertFalse(EventTrigger.matches(eventTask(EventType.BOOT, enabled = false), EventType.BOOT))
        // 时间触发任务不参与事件匹配
        assertFalse(EventTrigger.matches(Task(triggerType = TriggerType.TIME), EventType.BOOT))
        // eventType 不一致
        assertFalse(EventTrigger.matches(eventTask(EventType.BOOT), EventType.SCREEN_ON))
        // eventType 为空
        assertFalse(EventTrigger.matches(Task(triggerType = TriggerType.EVENT), EventType.BOOT))
    }

    @Test
    fun batteryLevelUsesThresholdCrossing() {
        val task = eventTask(EventType.BATTERY_LEVEL, threshold = 20)
        assertTrue(EventTrigger.matches(task, EventType.BATTERY_LEVEL, prevBattery = 21, currBattery = 20))
        assertTrue(EventTrigger.matches(task, EventType.BATTERY_LEVEL, prevBattery = 90, currBattery = 10))
        assertFalse(EventTrigger.matches(task, EventType.BATTERY_LEVEL, prevBattery = 80, currBattery = 60))
        assertFalse(EventTrigger.matches(task, EventType.BATTERY_LEVEL, prevBattery = null, currBattery = 20))
    }

    @Test
    fun nonBatteryEventMatchesDirectlyRegardlessOfBattery() {
        val task = eventTask(EventType.WIFI_CONNECTED)
        assertTrue(EventTrigger.matches(task, EventType.WIFI_CONNECTED, prevBattery = null, currBattery = null))
        assertTrue(EventTrigger.matches(task, EventType.WIFI_CONNECTED, prevBattery = 100, currBattery = 1))
    }

    // ---- matchingTasks ----

    @Test
    fun matchingTasksFiltersCorrectly() {
        val boot = eventTask(EventType.BOOT)
        val bootDisabled = eventTask(EventType.BOOT, enabled = false)
        val screenOn = eventTask(EventType.SCREEN_ON)
        val timeTask = Task(triggerType = TriggerType.TIME)
        val battery = eventTask(EventType.BATTERY_LEVEL, threshold = 30)

        val tasks = listOf(boot, bootDisabled, screenOn, timeTask, battery)

        assertEquals(listOf(boot), EventTrigger.matchingTasks(tasks, EventType.BOOT))
        assertEquals(
            listOf(battery),
            EventTrigger.matchingTasks(tasks, EventType.BATTERY_LEVEL, prevBattery = 31, currBattery = 30),
        )
        assertTrue(
            EventTrigger.matchingTasks(tasks, EventType.BATTERY_LEVEL, prevBattery = 90, currBattery = 80).isEmpty(),
        )
        assertTrue(EventTrigger.matchingTasks(tasks, EventType.POWER_CONNECTED).isEmpty())
    }
}
