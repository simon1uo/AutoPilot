package io.github.simon1uo.autopilot

import io.github.simon1uo.autopilot.data.TaskRecipe
import io.github.simon1uo.autopilot.model.Action
import io.github.simon1uo.autopilot.model.Condition
import io.github.simon1uo.autopilot.model.ConditionType
import io.github.simon1uo.autopilot.model.EventType
import io.github.simon1uo.autopilot.model.Task
import io.github.simon1uo.autopilot.model.TriggerType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test

class TaskRecipeTest {
    @Test
    fun roundTripsFullTask() {
        val task = Task(
            id = 42, name = "发布配方", enabled = false,
            hour = 8, minute = 15, intervalMinutes = 30,
            actions = listOf(Action.wake(), Action.notify("hi"), Action.dnd(true), Action.volume(20)),
            order = 3, retryCount = 2, continueOnError = false, wakeHoldSeconds = 5,
            conditions = listOf(Condition(ConditionType.BATTERY_ABOVE, true, 50)),
            triggerType = TriggerType.EVENT, eventType = EventType.WIFI_CONNECTED, eventThreshold = 77,
            variables = mapOf("city" to "上海", "n" to "1"),
            tags = listOf("工作", "提醒"),
        )
        val text = TaskRecipe.encode(task)
        val decoded = TaskRecipe.decode(text)
        assertEquals(task, decoded)
    }

    @Test
    fun decodesSingleTaskObject() {
        val text = """{"id":7,"name":"单个任务","actions":[{"type":"wake_screen"}],"tags":["a"]}"""
        val task = TaskRecipe.decode(text)
        assertNotNull(task)
        assertEquals(7L, task!!.id)
        assertEquals("单个任务", task.name)
        assertEquals(listOf("a"), task.tags)
    }

    @Test
    fun decodesEnvelopeTakingFirstTask() {
        val text = """{"schemaVersion":1,"type":"recipe","app":"AutoPilot","tasks":[{"id":9,"name":"首个","actions":[]},{"id":10,"name":"第二个","actions":[]}]}"""
        val task = TaskRecipe.decode(text)
        assertEquals(9L, task!!.id)
    }

    @Test
    fun returnsNullForInvalidText() {
        assertNull(TaskRecipe.decode("not json at all"))
        assertNull(TaskRecipe.decode("{\"foo\":1}"))
    }
}
