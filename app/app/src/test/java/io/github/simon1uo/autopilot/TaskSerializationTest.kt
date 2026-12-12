package io.github.simon1uo.autopilot

import io.github.simon1uo.autopilot.model.Action
import io.github.simon1uo.autopilot.model.Condition
import io.github.simon1uo.autopilot.model.ConditionType
import io.github.simon1uo.autopilot.model.EventType
import io.github.simon1uo.autopilot.model.Task
import io.github.simon1uo.autopilot.model.TriggerType
import io.github.simon1uo.autopilot.model.WeekPeriod
import kotlinx.serialization.decodeFromString
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Test

class TaskSerializationTest {
    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true; coerceInputValues = true }

    @Test
    fun fullTaskRoundTripsThroughJson() {
        val task = Task(
            id = 123L, name = "全字段", enabled = true, hour = 8, minute = 30,
            daysOfWeek = listOf(true, true, true, true, true, false, false),
            intervalMinutes = 0,
            actions = listOf(Action.wake(), Action.openUrl("https://example.com"), Action.http("https://example.com", "POST", "a: b", "{}")),
            order = 2, retryCount = 2, continueOnError = false, wakeHoldSeconds = 15,
            weekPeriod = WeekPeriod.CN_WORKDAY, bigWeekAnchorEpochDay = 100L,
            randomWindow = true, windowEndHour = 9, windowEndMinute = 0,
            intervalAnchorMillis = 1000L, onceAt = 0L, pausedUntil = 0L, activeFrom = 0L, activeUntil = 0L,
            conditions = listOf(Condition(ConditionType.CHARGING), Condition(ConditionType.BATTERY_BELOW, value = 20)),
            triggerType = TriggerType.EVENT, eventType = EventType.BATTERY_LEVEL, eventThreshold = 15,
            variables = mapOf("k" to "v"), tags = listOf("a", "b"),
        )
        val text = json.encodeToString(task)
        val back = json.decodeFromString<Task>(text)
        assertEquals(task, back)
    }

    @Test
    fun minimalJsonUsesSafeDefaults() {
        val back = json.decodeFromString<Task>("""{"actions":[]}""")
        assertEquals(TriggerType.TIME, back.triggerType)
        assertEquals(emptyMap<String, String>(), back.variables)
        assertEquals(emptyList<String>(), back.tags)
        assertEquals(emptyList<Condition>(), back.conditions)
        assertEquals(0L, back.onceAt)
        assertEquals(0L, back.pausedUntil)
    }
}
