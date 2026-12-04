package io.github.simon1uo.autopilot

import io.github.simon1uo.autopilot.engine.Scheduler
import io.github.simon1uo.autopilot.model.Task
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.time.LocalDateTime
import java.time.ZoneId

class SchedulerTest {
    private val daily = Task(hour = 7, minute = 30)

    @Test
    fun dailyUsesNextFutureTime() {
        assertEquals(time(7, 7, 30), Scheduler.computeNextTriggerMillis(daily, time(7, 6)))
        assertEquals(time(8, 7, 30), Scheduler.computeNextTriggerMillis(daily, time(7, 7, 30)))
    }

    @Test
    fun selectedWeekdaySkipsOtherDays() {
        val wednesday = daily.copy(daysOfWeek = List(7) { it == 2 })
        assertEquals(time(9, 7, 30), Scheduler.computeNextTriggerMillis(wednesday, time(7, 6)))
    }

    @Test
    fun wrapsToNextWeekIncludingSameWeekday() {
        val monday = daily.copy(daysOfWeek = List(7) { it == 0 })
        assertEquals(time(14, 7, 30), Scheduler.computeNextTriggerMillis(monday, time(13, 20)))
        assertEquals(time(14, 7, 30), Scheduler.computeNextTriggerMillis(monday, time(7, 20)))
    }

    @Test
    fun noSelectedDayHasNoTrigger() {
        assertNull(Scheduler.computeNextTriggerMillis(daily.copy(daysOfWeek = List(7) { false }), time(7, 6)))
    }

    @Test
    fun intervalIsRelativeToGivenTime() {
        val now = time(7, 6) + 12_345
        val interval = daily.copy(intervalMinutes = 15, daysOfWeek = List(7) { false })
        assertEquals(now + 900_000, Scheduler.computeNextTriggerMillis(interval, now))
    }

    private fun time(day: Int, hour: Int, minute: Int = 0): Long =
        LocalDateTime.of(2026, 12, day, hour, minute).atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()
}
