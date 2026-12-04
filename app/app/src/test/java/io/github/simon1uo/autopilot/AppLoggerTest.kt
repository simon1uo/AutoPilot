package io.github.simon1uo.autopilot

import io.github.simon1uo.autopilot.data.AppLogger
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.time.Instant

class AppLoggerTest {
    @get:Rule val folder = TemporaryFolder()

    @Test
    fun writesTimestampLevelTagAndEscapesMultilineMessages() {
        val logger = AppLogger(folder.root)
        logger.info("Scheduler", "scheduled")
        logger.warn("Runner", "line one\nline two")
        logger.error("Runner", "failed")

        val lines = File(folder.root, "logs/autopilot.log").readLines()
        lines.forEach { Instant.parse(it.substringBefore(' ')) }
        assertEquals("INFO [Scheduler] scheduled", lines[0].substringAfter(' '))
        assertEquals("WARN [Runner] line one\\nline two", lines[1].substringAfter(' '))
        assertEquals("ERROR [Runner] failed", lines[2].substringAfter(' '))
        assertEquals(lines.takeLast(2), logger.recentLines(2))
        assertEquals(emptyList<String>(), logger.recentLines(0))
    }

    @Test
    fun rotatesAtByteLimitAndReadsAcrossArchivedAndCurrentLogs() {
        val logger = AppLogger(folder.root, maxBytes = 100)
        repeat(8) { logger.info("T", "entry-$it ${"中".repeat(30)}") }

        val files = File(folder.root, "logs").listFiles()!!.toList()
        assertEquals(setOf("autopilot.log", "autopilot.log.1"), files.map { it.name }.toSet())
        assertTrue(files.all { it.length() <= 100 })
        val lines = logger.recentLines(4)
        assertEquals(2, lines.size)
        assertTrue(lines[0].contains("entry-6"))
        assertTrue(lines[1].contains("entry-7"))
        assertTrue(lines.all { '�' !in it })
        assertEquals(lines.joinToString("\n", postfix = "\n"), logger.exportDiagnosticReport())
    }
}
