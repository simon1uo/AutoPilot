package io.github.simon1uo.autopilot

import io.github.simon1uo.autopilot.data.RuntimeStateRepository
import io.github.simon1uo.autopilot.data.TaskRuntime
import io.github.simon1uo.autopilot.engine.UnattendedReadiness
import io.github.simon1uo.autopilot.model.Task
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class RuntimeStateRepositoryTest {
    @get:Rule val folder = TemporaryFolder()

    @Test
    fun recordMethodsRoundTripThroughDisk() {
        val repo = RuntimeStateRepository(folder.root)
        repo.recordScheduled(taskId = 1L, scheduledFor = 10_000L, scheduledAt = 5_000L)
        repo.recordFired(taskId = 1L, firedAt = 9_500L)
        repo.recordOutcome(taskId = 1L, outcome = "成功")

        // 新实例重新读取，验证确实落盘可还原。
        val loaded = RuntimeStateRepository(folder.root).load().getValue(1L)
        assertEquals(10_000L, loaded.lastScheduledFor)
        assertEquals(5_000L, loaded.lastScheduledAt)
        assertEquals(9_500L, loaded.lastFiredAt)
        assertEquals("成功", loaded.lastOutcome)
    }

    @Test
    fun removeAndPruneDropStaleEntries() {
        val repo = RuntimeStateRepository(folder.root)
        repo.recordScheduled(1L, 100L)
        repo.recordScheduled(2L, 200L)
        repo.recordScheduled(3L, 300L)

        repo.remove(2L)
        assertFalse(repo.load().containsKey(2L))

        repo.prune(setOf(1L, 3L))
        assertEquals(setOf(1L, 3L), repo.load().keys)
    }

    @Test
    fun detectLeaksFlagsOverdueNeverFiredTask() {
        val now = 10_000_000L
        val state = TaskRuntime(lastScheduledFor = 1_000L, lastFiredAt = 0L)
        val leaks = RuntimeStateRepository.detectLeaks(
            tasks = listOf(Task(id = 1L, enabled = true)),
            states = mapOf(1L to state),
            nowMillis = now,
            readiness = ready(),
            toleranceMillis = 120_000L,
        )
        assertEquals(1, leaks.size)
        assertEquals(1L, leaks.single().taskId)
        assertEquals(1_000L, leaks.single().scheduledFor)
        assertTrue(leaks.single().reasons.isNotEmpty())
    }

    @Test
    fun detectLeaksReturnsEmptyWhenAlreadyFired() {
        val state = TaskRuntime(lastScheduledFor = 1_000L, lastFiredAt = 1_000L)
        val leaks = RuntimeStateRepository.detectLeaks(
            tasks = listOf(Task(id = 1L, enabled = true)),
            states = mapOf(1L to state),
            nowMillis = 10_000_000L,
            readiness = ready(),
        )
        assertTrue(leaks.isEmpty())
    }

    @Test
    fun detectLeaksReturnsEmptyWhenScheduledInFuture() {
        val state = TaskRuntime(lastScheduledFor = 9_990_000L, lastFiredAt = 0L)
        val leaks = RuntimeStateRepository.detectLeaks(
            tasks = listOf(Task(id = 1L, enabled = true)),
            states = mapOf(1L to state),
            nowMillis = 10_000_000L,
            readiness = ready(),
        )
        assertTrue(leaks.isEmpty())
    }

    @Test
    fun detectLeaksIgnoresDisabledTask() {
        val state = TaskRuntime(lastScheduledFor = 1_000L, lastFiredAt = 0L)
        val leaks = RuntimeStateRepository.detectLeaks(
            tasks = listOf(Task(id = 1L, enabled = false)),
            states = mapOf(1L to state),
            nowMillis = 10_000_000L,
            readiness = ready(),
        )
        assertTrue(leaks.isEmpty())
    }

    @Test
    fun detectLeaksSortedByScheduledFor() {
        val states = mapOf(
            2L to TaskRuntime(lastScheduledFor = 2_000L, lastFiredAt = 0L),
            1L to TaskRuntime(lastScheduledFor = 1_000L, lastFiredAt = 0L),
        )
        val leaks = RuntimeStateRepository.detectLeaks(
            tasks = listOf(Task(id = 2L, enabled = true), Task(id = 1L, enabled = true)),
            states = states,
            nowMillis = 10_000_000L,
            readiness = ready(),
        )
        assertEquals(listOf(1L, 2L), leaks.map { it.taskId })
    }

    @Test
    fun reasonsIncludeExactAlarmWhenUnauthorized() {
        val leaks = RuntimeStateRepository.detectLeaks(
            tasks = listOf(Task(id = 1L, enabled = true)),
            states = mapOf(1L to TaskRuntime(lastScheduledFor = 1_000L, lastFiredAt = 0L)),
            nowMillis = 10_000_000L,
            readiness = ready(canScheduleExact = false),
        )
        assertTrue(leaks.single().reasons.contains(RuntimeStateRepository.LeakReason.EXACT_ALARM))
    }

    @Test
    fun reasonsAlwaysIncludeOemHintEvenWhenReady() {
        val leaks = RuntimeStateRepository.detectLeaks(
            tasks = listOf(Task(id = 1L, enabled = true)),
            states = mapOf(1L to TaskRuntime(lastScheduledFor = 1_000L, lastFiredAt = 0L)),
            nowMillis = 10_000_000L,
            readiness = ready(canScheduleExact = true),
        )
        val reasons = leaks.single().reasons
        assertTrue(reasons.contains(RuntimeStateRepository.LeakReason.OEM_RESTRICTION))
        assertFalse(reasons.contains(RuntimeStateRepository.LeakReason.EXACT_ALARM))
    }

    private fun ready(
        canScheduleExact: Boolean = true,
        ignoringBatteryOpt: Boolean = true,
        isDozeMode: Boolean = false,
        isDeviceLocked: Boolean = false,
    ) = UnattendedReadiness(
        canScheduleExact = canScheduleExact,
        canPostNotifications = true,
        ignoringBatteryOpt = ignoringBatteryOpt,
        canDrawOverlays = true,
        isKeyguardLocked = isDeviceLocked,
        isDeviceLocked = isDeviceLocked,
        isDozeMode = isDozeMode,
    )
}
