package io.github.simon1uo.autopilot

import io.github.simon1uo.autopilot.data.BackupManager
import io.github.simon1uo.autopilot.data.TaskRepository
import io.github.simon1uo.autopilot.model.Task
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

/** 纯文件层测试，不依赖 Android Context（BackupManager(filesDir) 构造）。 */
class BackupManagerTest {
    @get:Rule val folder = TemporaryFolder()

    private fun sampleTasks() = listOf(
        Task(
            id = 1, name = "一次性任务", onceAt = 1_800_000_000_000L,
            intervalMinutes = 30, intervalAnchorMillis = 1_700_000_000_000L, order = 0,
        ),
        Task(id = 2, name = "禁用任务", enabled = false, order = 1),
    )

    @Test
    fun backupWritesFile() {
        val bm = BackupManager(folder.root)
        val file = bm.backup(sampleTasks())
        assertNotNull(file)
        assertTrue(file!!.exists())
        assertTrue(file.name.startsWith("tasks-"))
        assertTrue(file.name.endsWith(".json"))
    }

    @Test
    fun listBackupsReportsTimestampAndCount() {
        val bm = BackupManager(folder.root)
        val file = bm.backup(sampleTasks())!!
        val entries = bm.listBackups()
        assertEquals(1, entries.size)
        assertEquals(file, entries[0].file)
        assertEquals(2, entries[0].count)
        assertTrue(entries[0].timestamp > 0)
    }

    @Test
    fun restoreRoundTripsIncludingAdvancedFields() {
        val bm = BackupManager(folder.root)
        val original = sampleTasks()
        bm.backup(original)
        val restored = bm.restore(bm.listBackups().first().file)
        assertEquals(original, restored)
        assertEquals(1_800_000_000_000L, restored[0].onceAt)
        assertEquals(1_700_000_000_000L, restored[0].intervalAnchorMillis)
    }

    @Test
    fun pruneKeepsTenNewest() {
        val bm = BackupManager(folder.root)
        repeat(12) { bm.backup(sampleTasks()) }
        assertEquals(10, bm.listBackups().size)
    }

    @Test
    fun lastBackupTimeIsPresentAndMonotonic() {
        val bm = BackupManager(folder.root)
        assertNull(bm.lastBackupTime())
        bm.backup(sampleTasks())
        val first = bm.lastBackupTime()
        assertNotNull(first)
        bm.backup(sampleTasks())
        val second = bm.lastBackupTime()!!
        assertTrue(second >= first!!)
    }

    @Test
    fun onSavedCallbackFiresAfterSave() {
        val repo = TaskRepository(folder.root)
        val tasks = sampleTasks()
        var received: List<Task>? = null
        TaskRepository.onSaved = { received = it }
        try {
            repo.save(tasks)
            assertEquals(tasks, received)
        } finally {
            TaskRepository.onSaved = null
        }
    }
}
