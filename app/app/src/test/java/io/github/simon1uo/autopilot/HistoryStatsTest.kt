package io.github.simon1uo.autopilot

import io.github.simon1uo.autopilot.data.HistoryStats
import io.github.simon1uo.autopilot.model.HistoryEntry
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class HistoryStatsTest {
    private fun entry(
        success: Boolean,
        warningCount: Int = 0,
        driftMs: Long? = null,
        taskName: String = "任务",
        message: String = "",
        timestamp: Long = 0L,
        durationMs: Long = 0L,
    ) = HistoryEntry(
        taskId = 1,
        taskName = taskName,
        timestamp = timestamp,
        success = success,
        message = message,
        durationMs = durationMs,
        driftMs = driftMs,
        warningCount = warningCount,
    )

    @Test
    fun summarizeCountsSuccessRestrictedAndFailed() {
        val entries = listOf(
            entry(success = true),
            entry(success = true),
            entry(success = false, warningCount = 2),
            entry(success = false, warningCount = 1),
            entry(success = false, warningCount = 0),
        )
        val stats = HistoryStats.summarize(entries)
        assertEquals(5, stats.total)
        assertEquals(2, stats.success)
        assertEquals(2, stats.restricted)
        assertEquals(1, stats.failed)
        assertEquals(0.4, stats.successRate, 0.0001)
        assertNull(stats.avgDriftMs)
    }

    @Test
    fun summarizeAveragesDriftIgnoringNulls() {
        val entries = listOf(
            entry(success = true, driftMs = 1000L),
            entry(success = true, driftMs = 3000L),
            entry(success = false, driftMs = null),
        )
        val stats = HistoryStats.summarize(entries)
        assertEquals(2000L, stats.avgDriftMs)
        assertEquals(2.0 / 3.0, stats.successRate, 0.0001)
    }

    @Test
    fun summarizeEmptyListIsZeroWithNullDrift() {
        val stats = HistoryStats.summarize(emptyList())
        assertEquals(0, stats.total)
        assertEquals(0, stats.success)
        assertEquals(0, stats.restricted)
        assertEquals(0, stats.failed)
        assertEquals(0.0, stats.successRate, 0.0)
        assertNull(stats.avgDriftMs)
    }

    @Test
    fun csvHeaderIsCorrectAndEmptyListHasOnlyHeader() {
        val header = "timestamp,taskName,triggerSource,success,message,durationMs,driftMs,warningCount"
        assertEquals(header, HistoryStats.toCsv(emptyList()))
    }

    @Test
    fun csvEscapesCommasAndQuotes() {
        val entries = listOf(
            entry(
                success = true,
                taskName = "早起, 打卡",
                message = "他说\"好的\"",
                timestamp = 1400L,
                durationMs = 50L,
                driftMs = 5L,
                warningCount = 1,
            ),
        )
        val lines = HistoryStats.toCsv(entries).split("\n")
        assertEquals("timestamp,taskName,triggerSource,success,message,durationMs,driftMs,warningCount", lines[0])
        assertEquals("1400,\"早起, 打卡\",MANUAL,true,\"他说\"\"好的\"\"\",50,5,1", lines[1])
    }
}
