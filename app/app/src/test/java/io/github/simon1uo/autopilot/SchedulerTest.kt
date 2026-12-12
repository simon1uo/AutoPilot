package io.github.simon1uo.autopilot

import io.github.simon1uo.autopilot.engine.HolidayCalendar
import io.github.simon1uo.autopilot.engine.Scheduler
import io.github.simon1uo.autopilot.model.Task
import io.github.simon1uo.autopilot.model.WeekPeriod
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Instant
import java.time.LocalDate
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
    fun intervalAlignsToExplicitAnchor() {
        val anchor = time(7, 0, 0)
        val task = Task(hour = 7, minute = 0, intervalMinutes = 15, intervalAnchorMillis = anchor, daysOfWeek = List(7) { false })
        val intervalMs = 15 * 60_000L
        // 任意 now 偏移：结果都落在 anchor + n*interval 上，且严格大于 now（无累计漂移）。
        listOf(0L, 1L, 12_345L, 899_999L, 900_000L, 900_001L, 3_600_000L).forEach { offset ->
            val now = anchor + offset
            val got = Scheduler.computeNextTriggerMillis(task, now)!!
            assertEquals(0L, (got - anchor) % intervalMs)
            assertTrue("got=$got should be > now=$now", got > now)
        }
        // now 恰在锚点之前时返回锚点本身。
        assertEquals(anchor, Scheduler.computeNextTriggerMillis(task, anchor - 1))
    }

    @Test
    fun intervalAlignsToTaskIdAnchorByDefault() {
        val id = time(7, 0, 0)
        val task = Task(id = id, hour = 7, minute = 0, intervalMinutes = 30, daysOfWeek = List(7) { false })
        val intervalMs = 30 * 60_000L
        val now = id + 12_345L
        val got = Scheduler.computeNextTriggerMillis(task, now)!!
        assertEquals(0L, (got - id) % intervalMs)
        assertEquals(id + intervalMs, got)
    }

    @Test
    fun intervalStaysAlignedAcrossSuccessiveTriggers() {
        val anchor = time(7, 0, 0)
        val task = Task(hour = 7, minute = 0, intervalMinutes = 15, intervalAnchorMillis = anchor, daysOfWeek = List(7) { false })
        val intervalMs = 15 * 60_000L
        var now = anchor
        repeat(6) {
            val next = Scheduler.computeNextTriggerMillis(task, now)!!
            assertEquals(0L, (next - anchor) % intervalMs)
            assertTrue(next > now)
            // 模拟触发被延迟 3 秒，下一次仍精确对齐（不累计漂移）。
            now = next + 3_000L
        }
    }

    @Test
    fun onceInFutureReturnsOnceAt() {
        val now = time(7, 0, 0)
        val onceAt = now + 60_000L
        assertEquals(onceAt, Scheduler.computeNextTriggerMillis(Task(onceAt = onceAt), now))
    }

    @Test
    fun onceAtOrInPastReturnsNull() {
        val now = time(7, 0, 0)
        assertNull(Scheduler.computeNextTriggerMillis(Task(onceAt = now), now))
        assertNull(Scheduler.computeNextTriggerMillis(Task(onceAt = now - 1L), now))
    }

    @Test
    fun alternatingBigWeekIncludesSaturday() {
        // 2026-12-07 是周一，设该周为大周
        val anchor = LocalDate.of(2026, 12, 7).toEpochDay()
        val task = Task(hour = 7, minute = 30, weekPeriod = WeekPeriod.ALTERNATING, bigWeekAnchorEpochDay = anchor)
        // 大周周五 12-11 08:00 之后，应排到大周周六 12-12 07:30
        assertEquals(time(12, 7, 30), Scheduler.computeNextTriggerMillis(task, time(11, 8)))
    }

    @Test
    fun alternatingSmallWeekSkipsSaturday() {
        val anchor = LocalDate.of(2026, 12, 7).toEpochDay()
        val task = Task(hour = 7, minute = 30, weekPeriod = WeekPeriod.ALTERNATING, bigWeekAnchorEpochDay = anchor)
        // 小周（12-14 那周）周五 12-18 08:00 之后，跳过周六，排到下周一 12-21 07:30
        assertEquals(time(21, 7, 30), Scheduler.computeNextTriggerMillis(task, time(18, 8)))
    }

    @Test
    fun randomWindowIsDeterministicAndWithinRange() {
        val task = Task(hour = 8, minute = 10, randomWindow = true, windowEndHour = 8, windowEndMinute = 15)
        val now = LocalDate.of(2026, 12, 7).atTime(8, 0).atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()
        val a = Scheduler.computeNextTriggerMillis(task, now)!!
        val b = Scheduler.computeNextTriggerMillis(task, now)!!
        assertEquals(a, b)
        val zdt = Instant.ofEpochMilli(a).atZone(ZoneId.systemDefault())
        assertEquals(8, zdt.hour)
        assertTrue(zdt.minute in 10..15)
    }

    @Test
    fun randomWindowSupportsCrossMidnight() {
        val task = Task(hour = 23, minute = 50, randomWindow = true, windowEndHour = 0, windowEndMinute = 10)
        val now = LocalDate.of(2026, 12, 7).atTime(23, 0).atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()
        val a = Scheduler.computeNextTriggerMillis(task, now)!!
        val lower = LocalDate.of(2026, 12, 7).atTime(23, 50).atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()
        val upper = LocalDate.of(2026, 12, 8).atTime(0, 10).atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()
        assertTrue(a in lower..upper)
    }

    @After
    fun tearDown() = HolidayCalendar.resetForTest()

    @Test
    fun cnWorkdaySkipsHolidaysAndIncludesMakeupWorkday() {
        HolidayCalendar.install(mapOf(
            LocalDate.of(2026, 1, 1) to false, // 元旦
            LocalDate.of(2026, 1, 2) to false, // 元旦
            LocalDate.of(2026, 1, 4) to true,  // 调休上班（周日）
        ))
        val task = Task(hour = 9, minute = 0, weekPeriod = WeekPeriod.CN_WORKDAY)
        // 2025-12-31 12:00 之后：1/1、1/2 假，1/3 周六休，1/4 调休上班 -> 1/4 09:00
        val now = LocalDate.of(2025, 12, 31).atTime(12, 0).atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()
        val got = Scheduler.computeNextTriggerMillis(task, now)!!
        val zdt = Instant.ofEpochMilli(got).atZone(ZoneId.systemDefault())
        assertEquals(LocalDate.of(2026, 1, 4), zdt.toLocalDate())
        assertEquals(9, zdt.hour)
    }

    @Test
    fun cnWorkdayIncludesSaturdayMakeup() {
        HolidayCalendar.install(mapOf(LocalDate.of(2026, 2, 14) to true))
        val task = Task(hour = 9, minute = 0, weekPeriod = WeekPeriod.CN_WORKDAY)
        val now = LocalDate.of(2026, 2, 13).atTime(10, 0).atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()
        val got = Scheduler.computeNextTriggerMillis(task, now)!!
        assertEquals(LocalDate.of(2026, 2, 14), Instant.ofEpochMilli(got).atZone(ZoneId.systemDefault()).toLocalDate())
    }

    @Test
    fun cnWorkdayFallsBackToWeekdayWhenYearUncovered() {
        HolidayCalendar.install(mapOf(LocalDate.of(2026, 1, 1) to false)) // 仅覆盖 2026
        val task = Task(hour = 9, minute = 0, weekPeriod = WeekPeriod.CN_WORKDAY)
        // 2027-01-03 周日，超出覆盖 -> 按周一~五，下一工作日 2027-01-04（周一）
        val now = LocalDate.of(2027, 1, 3).atTime(12, 0).atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()
        val got = Scheduler.computeNextTriggerMillis(task, now)!!
        assertEquals(LocalDate.of(2027, 1, 4), Instant.ofEpochMilli(got).atZone(ZoneId.systemDefault()).toLocalDate())
    }

    @Test
    fun pausedFutureSkipsToNextDay() {
        // daily 7:30，now 当日 06:00，暂停到当日 10:00 -> 触发应为次日 7:30（晚于 pausedUntil）。
        val pausedUntil = time(7, 10, 0)
        val task = daily.copy(pausedUntil = pausedUntil)
        val got = Scheduler.computeNextTriggerMillis(task, time(7, 6, 0))!!
        assertEquals(time(8, 7, 30), got)
        assertTrue("got=$got should be > pausedUntil=$pausedUntil", got > pausedUntil)
    }

    @Test
    fun activeUntilInPastReturnsNull() {
        val task = daily.copy(activeUntil = time(6, 12, 0))
        assertNull(Scheduler.computeNextTriggerMillis(task, time(7, 6, 0)))
    }

    @Test
    fun activeFromInFutureDefersTrigger() {
        val activeFrom = time(9, 7, 30)
        val task = daily.copy(activeFrom = activeFrom)
        val got = Scheduler.computeNextTriggerMillis(task, time(7, 6, 0))!!
        assertEquals(activeFrom, got)
        assertTrue("got=$got should be >= activeFrom=$activeFrom", got >= activeFrom)
    }

    @Test
    fun onceWithinPauseReturnsNull() {
        // onceAt 落在暂停期内（onceAt < pausedUntil）-> 不再触发。
        val task = Task(onceAt = time(7, 9, 0), pausedUntil = time(7, 10, 0))
        assertNull(Scheduler.computeNextTriggerMillis(task, time(7, 6, 0)))
    }

    @Test
    fun intervalAfterPauseStaysAligned() {
        val anchor = time(7, 7, 0)
        val intervalMs = 15 * 60_000L
        val pausedUntil = time(7, 7, 20)
        val task = Task(hour = 7, minute = 0, intervalMinutes = 15, intervalAnchorMillis = anchor,
            daysOfWeek = List(7) { false }, pausedUntil = pausedUntil)
        val now = time(7, 7, 0)
        val got = Scheduler.computeNextTriggerMillis(task, now)!!
        // 仍落在 anchor + n*interval 上，且不早于 pausedUntil / now。
        assertEquals(0L, (got - anchor) % intervalMs)
        assertTrue("got=$got should be >= pausedUntil=$pausedUntil", got >= pausedUntil)
        assertTrue("got=$got should be > now=$now", got > now)
        assertEquals(anchor + 2 * intervalMs, got)
    }

    private fun time(day: Int, hour: Int, minute: Int = 0): Long =
        LocalDateTime.of(2026, 12, day, hour, minute).atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()
}
