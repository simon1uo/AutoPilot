package io.github.simon1uo.autopilot

import io.github.simon1uo.autopilot.data.HistoryRepository
import io.github.simon1uo.autopilot.model.ActionType
import io.github.simon1uo.autopilot.model.ExecutionEnvironment
import io.github.simon1uo.autopilot.model.HistoryEntry
import io.github.simon1uo.autopilot.model.StepLogEntry
import io.github.simon1uo.autopilot.model.StepStatus
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class HistoryRepositoryTest {
    @get:Rule val folder = TemporaryFolder()

    @Test
    fun readsLegacyHistoryAndUsesTimestampDefaults() {
        File(folder.root, "history.json").writeText(
            """[{"id":10,"taskId":1,"taskName":"起床","timestamp":20,"success":true,"message":"ok","stepLog":["唤醒屏幕: ok"]}]"""
        )
        val entry = HistoryRepository(folder.root).load().single()
        assertEquals("MANUAL", entry.triggerSource)
        assertEquals(20L, entry.startedAt)
        assertEquals(20L, entry.finishedAt)
        assertEquals(listOf("唤醒屏幕: ok"), entry.stepLog)
        assertTrue(entry.steps.isEmpty())
        assertNull(entry.environment)
    }

    @Test
    fun roundTripsStructuredHistory() {
        val entry = HistoryEntry(
            taskId = 1, taskName = "起床", timestamp = 1400, success = false,
            stepLog = listOf("RESTRICTED"), triggerSource = "SCHEDULED", scheduledAt = 1350,
            startedAt = 1400, finishedAt = 1450, durationMs = 50, driftMs = 50, warningCount = 1,
            environment = ExecutionEnvironment(false, true, true, true, 65, false, true, true, false, true),
            steps = listOf(StepLogEntry(0, ActionType.WAKE_SCREEN, "唤醒屏幕", "点亮屏幕", StepStatus.RESTRICTED, 50, 1, "强锁屏")),
        )
        HistoryRepository(folder.root).add(entry)
        assertEquals(entry, HistoryRepository(folder.root).load().single())
    }

    @Test
    fun retainingNewest200AlsoAppliesToBulkSaves() {
        val repo = HistoryRepository(folder.root)
        val prototype = HistoryEntry(taskId = 1, taskName = "起床", success = true)
        repo.save((219L downTo 0L).map { prototype.copy(id = it) })
        assertEquals((219L downTo 20L).toList(), repo.load().map { it.id })
        repo.add(prototype.copy(id = 220))
        assertEquals((220L downTo 21L).toList(), repo.load().map { it.id })
    }
}
