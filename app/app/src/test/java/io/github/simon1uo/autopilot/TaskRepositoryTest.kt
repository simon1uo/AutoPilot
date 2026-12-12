package io.github.simon1uo.autopilot

import io.github.simon1uo.autopilot.data.TaskRepository
import io.github.simon1uo.autopilot.model.ActionType
import io.github.simon1uo.autopilot.model.Task
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.util.concurrent.Callable
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit

class TaskRepositoryTest {
    @get:Rule val folder = TemporaryFolder()

    @Test
    fun migratesV1LaunchAndWakeSettingsAndPersistsActions() {
        val file = File(folder.root, "tasks.json")
        file.writeText("""[{"id":12,"name":"旧任务","wakeScreen":false,"launchApp":true,"packageName":"com.example"}]""")
        val task = TaskRepository(folder.root).load().single()
        assertEquals(12L, task.id)
        assertEquals("旧任务", task.name)
        assertEquals(ActionType.LAUNCH_APP, task.actions.single().type)
        assertEquals("com.example", task.actions.single().packageName)
        assertTrue(file.readText().contains("\"actions\""))
    }

    @Test
    fun suppliesReliabilityDefaultsForV2() {
        File(folder.root, "tasks.json").writeText("""[{"id":12,"actions":[]}]""")
        val task = TaskRepository(folder.root).load().single()
        assertEquals(1, task.retryCount)
        assertTrue(task.continueOnError)
        assertEquals(10, task.wakeHoldSeconds)
    }

    @Test
    fun decodingLegacyImportDoesNotModifySavedTasks() {
        val repo = TaskRepository(folder.root)
        val saved = Task(id = 100, name = "现有任务")
        repo.save(listOf(saved))

        val imported = repo.decodeTasks("""[{"id":12,"wakeScreen":true}]""").single()

        assertEquals(12L, imported.id)
        assertEquals(ActionType.WAKE_SCREEN, imported.actions.single().type)
        assertEquals(saved, repo.load().single())
    }

    @Test
    fun loadsByOrder() {
        val repo = TaskRepository(folder.root)
        repo.save(listOf(Task(id = 1, order = 10), Task(id = 2, order = 3)))
        assertEquals(listOf(2L, 1L), repo.load().map { it.id })
    }

    @Test
    fun readersSeeCompleteSnapshotsWhileOtherInstancesSave() {
        val pool = Executors.newFixedThreadPool(4)
        val first = List(8) { Task(id = it.toLong(), order = it) }
        val second = List(8) { Task(id = 100L + it, order = it) }
        TaskRepository(folder.root).save(first)
        try {
            val jobs = List(4) { worker ->
                Callable {
                    val repo = TaskRepository(folder.root)
                    repeat(20) {
                        if (worker == 0) repo.save(first)
                        if (worker == 1) repo.save(second)
                        val loaded = repo.load()
                        assertTrue(loaded == first || loaded == second)
                    }
                }
            }
            pool.invokeAll(jobs, 15, TimeUnit.SECONDS).forEach { it.get() }
        } finally {
            pool.shutdownNow()
        }
    }

    @Test
    fun concurrentUpdatesPreserveEveryTask() {
        val pool = Executors.newFixedThreadPool(4)
        try {
            val jobs = List(20) { id ->
                Callable { TaskRepository(folder.root).update { it.add(Task(id = id.toLong(), order = id)) } }
            }
            pool.invokeAll(jobs, 15, TimeUnit.SECONDS).forEach { it.get() }
            assertEquals((0L..19L).toList(), TaskRepository(folder.root).load().map { it.id })
        } finally {
            pool.shutdownNow()
        }
    }

    @Test
    fun exportEnvelopeRoundTripsThroughDecode() {
        val repo = TaskRepository(folder.root)
        val original = listOf(
            Task(
                id = 1, name = "一次性任务", onceAt = 1_800_000_000_000L,
                intervalMinutes = 30, intervalAnchorMillis = 1_700_000_000_000L, order = 0,
            ),
            Task(id = 2, name = "禁用任务", enabled = false, order = 1),
        )
        val decoded = repo.decodeTasks(repo.exportEnvelope(original))
        assertEquals(original, decoded)
    }

    @Test
    fun decodeTasksAcceptsEnvelopeObject() {
        val repo = TaskRepository(folder.root)
        val text = """{"schemaVersion":1,"exportedAt":"2026-12-12T00:00:00Z","app":"AutoPilot","tasks":[{"id":7,"name":"封装任务","actions":[]}]}"""
        val task = repo.decodeTasks(text).single()
        assertEquals(7L, task.id)
        assertEquals("封装任务", task.name)
    }

    @Test
    fun decodeTasksAcceptsLegacyPlainArray() {
        val repo = TaskRepository(folder.root)
        val tasks = repo.decodeTasks("""[{"id":3,"name":"旧数组","actions":[]}]""")
        assertEquals(1, tasks.size)
        assertEquals(3L, tasks.single().id)
    }
}
