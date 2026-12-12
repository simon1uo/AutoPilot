package io.github.simon1uo.autopilot

import io.github.simon1uo.autopilot.model.Action
import io.github.simon1uo.autopilot.model.Task
import io.github.simon1uo.autopilot.model.TaskMutator
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Test

class TaskMutatorTest {
    private val json = Json { ignoreUnknownKeys = true }

    private fun obj(text: String): JsonObject = json.parseToJsonElement(text).jsonObject

    private val existing = Task(
        id = 7,
        name = "起床",
        enabled = true,
        hour = 7,
        minute = 30,
        intervalMinutes = 0,
        daysOfWeek = listOf(true, true, true, true, true, false, false),
        actions = listOf(Action.wake(), Action.launch("com.android.chrome")),
        order = 5,
        retryCount = 3,
        continueOnError = false,
        wakeHoldSeconds = 20,
    )

    // ---- PUT ----

    @Test
    fun putKeepsExistingIdAndOrder() {
        val body = existing.copy(id = 999, name = "早班", order = 0)

        val result = TaskMutator.full(existing, body, bodyHasId = false, pathId = 100)

        assertEquals(100L, result.id)
        assertEquals(5, result.order)
        assertEquals("早班", result.name)
    }

    @Test
    fun putAcceptsMatchingBodyIdAndUsesPathId() {
        val body = existing.copy(id = 100, name = "早班", order = 0)

        val result = TaskMutator.full(existing, body, bodyHasId = true, pathId = 100)

        assertEquals(100L, result.id)
        assertEquals(5, result.order)
    }

    @Test
    fun putRejectsMismatchedBodyId() {
        val body = existing.copy(id = 999, name = "早班", order = 0)

        val thrown = assertThrows(IllegalArgumentException::class.java) {
            TaskMutator.full(existing, body, bodyHasId = true, pathId = 100)
        }
        assertEquals("body id 与路径 id 不一致", thrown.message)
    }

    // ---- PATCH ----

    @Test
    fun patchOnlyChangesProvidedKeys() {
        val result = TaskMutator.patch(existing, obj("""{"name":"新名字"}"""), pathId = 7)

        assertEquals(existing.copy(name = "新名字"), result)
    }

    @Test
    fun patchIgnoresOrderAndKeepsId() {
        val result = TaskMutator.patch(existing, obj("""{"order":99,"id":7}"""), pathId = 7)

        assertEquals(existing.order, result.order)
        assertEquals(7L, result.id)
    }

    @Test
    fun patchRejectsMismatchedBodyId() {
        val thrown = assertThrows(IllegalArgumentException::class.java) {
            TaskMutator.patch(existing, obj("""{"id":999,"name":"X"}"""), pathId = 7)
        }
        assertEquals("body id 与路径 id 不一致", thrown.message)
    }

    @Test
    fun patchRejectsNonNumericBodyId() {
        assertThrows(IllegalArgumentException::class.java) {
            TaskMutator.patch(existing, obj("""{"id":"abc"}"""), pathId = 7)
        }
    }

    // ---- validate ----

    @Test
    fun validateRejectsBlankName() {
        val task = existing.copy(name = "   ")
        assertEquals("任务名不能为空", TaskMutator.validate(task))
    }

    @Test
    fun validateRejectsInvalidHour() {
        assertEquals("时间无效", TaskMutator.validate(existing.copy(hour = 24)))
        assertEquals("时间无效", TaskMutator.validate(existing.copy(minute = 60)))
    }

    @Test
    fun validateRejectsNegativeInterval() {
        assertEquals("重复间隔不能为负", TaskMutator.validate(existing.copy(intervalMinutes = -1)))
    }

    @Test
    fun validateRejectsWeeklyWithNoSelectedDay() {
        val task = existing.copy(daysOfWeek = List(7) { false })
        assertEquals("周期为每周时至少选择一天", TaskMutator.validate(task))
    }

    @Test
    fun validateRejectsEmptyRandomWindow() {
        val task = existing.copy(randomWindow = true, windowEndHour = 7, windowEndMinute = 30)
        assertEquals("随机区间无效（开始不能等于结束）", TaskMutator.validate(task))
    }

    @Test
    fun validateRejectsLaunchAppWithoutPackage() {
        val task = existing.copy(actions = listOf(Action.wake(), Action.launch("", "", "")))
        assertEquals("启动 App 动作缺少包名", TaskMutator.validate(task))
    }

    @Test
    fun validateAcceptsLegalTask() {
        assertNull(TaskMutator.validate(existing))
    }
}
