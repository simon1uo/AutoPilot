package io.github.simon1uo.autopilot.ui

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import io.github.simon1uo.autopilot.R
import io.github.simon1uo.autopilot.data.AppLocale
import io.github.simon1uo.autopilot.data.HistoryRepository
import io.github.simon1uo.autopilot.data.RuntimeStateRepository
import io.github.simon1uo.autopilot.data.TaskRepository
import io.github.simon1uo.autopilot.engine.Permissions
import io.github.simon1uo.autopilot.engine.Scheduler
import io.github.simon1uo.autopilot.engine.TaskRunnerService
import io.github.simon1uo.autopilot.model.HistoryEntry
import io.github.simon1uo.autopilot.model.Task
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

data class UiMessage(val text: String, val undo: List<Task> = emptyList())

class TaskViewModel(app: Application) : AndroidViewModel(app) {
    private val repo = TaskRepository(app)
    private val historyRepo = HistoryRepository(app)
    private val mutations = Mutex()
    private val historyRefresh = Mutex()
    private val _tasks = MutableStateFlow<List<Task>>(emptyList())
    val tasks = _tasks.asStateFlow()
    private val _history = MutableStateFlow<List<HistoryEntry>>(emptyList())
    val history = _history.asStateFlow()
    private val _latestHistoryByTask = MutableStateFlow<Map<Long, HistoryEntry>>(emptyMap())
    val latestHistoryByTask = _latestHistoryByTask.asStateFlow()
    private val _leaks = MutableStateFlow<Map<Long, RuntimeStateRepository.Leak>>(emptyMap())
    val leaks = _leaks.asStateFlow()
    val runningTaskId = TaskRunnerService.runningTaskId
    private val feedback = Channel<UiMessage>(Channel.UNLIMITED)
    val messages = feedback.receiveAsFlow()

    private fun s(id: Int, vararg a: Any): String {
        val ctx = AppLocale.wrap(getApplication())
        return if (a.isEmpty()) ctx.getString(id) else ctx.getString(id, *a)
    }

    init {
        reloadAll()
        viewModelScope.launch {
            HistoryRepository.changes.collect { refreshHistory() }
        }
    }

    fun message(text: String) {
        feedback.trySend(UiMessage(text))
    }

    fun reloadAll() = viewModelScope.launch {
        mutations.withLock { _tasks.value = withContext(Dispatchers.IO) { repo.load() } }
        refreshLeaks(_tasks.value)
        refreshHistory()
    }

    private suspend fun refreshLeaks(tasks: List<Task>) {
        val app = getApplication<Application>()
        runCatching {
            val states = withContext(Dispatchers.IO) { RuntimeStateRepository(app).load() }
            val readiness = Permissions.readUnattendedReadiness(app)
            _leaks.value = RuntimeStateRepository.detectLeaks(tasks, states, System.currentTimeMillis(), readiness)
                .associateBy { it.taskId }
        }
    }

    private suspend fun refreshHistory() = historyRefresh.withLock {
        val records = withContext(Dispatchers.IO) { historyRepo.load() }
        _history.value = records
        _latestHistoryByTask.value = records.asReversed().associateBy { it.taskId }
    }

    fun save(task: Task, isNew: Boolean, onSaved: () -> Unit, onFinished: () -> Unit) =
        mutate(onSuccess = onSaved, onFinished = onFinished) {
        val saved = repo.update { list ->
            if (isNew) task.copy(id = nextId(list), order = nextOrder(list)).also { list.add(it) }
            else {
                val index = list.indexOfFirst { it.id == task.id }
                check(index >= 0) { s(R.string.vm_task_deleted) }
                task.copy(order = list[index].order).also { list[index] = it }
            }
        }
        UiMessage(s(R.string.vm_task_saved) + schedulingNote(listOf(saved)))
    }

    fun toggle(task: Task) = setEnabledMany(setOf(task.id), !task.enabled)

    fun triggerNow(task: Task) {
        TaskRunnerService.enqueue(getApplication(), task.id)
        message(s(R.string.vm_queued, task.name))
    }

    fun clone(task: Task) = mutate {
        val copy = repo.update { list ->
            task.copy(id = nextId(list), name = task.name + s(R.string.vm_copy_suffix), order = nextOrder(list)).also { list.add(it) }
        }
        UiMessage(s(R.string.vm_task_copied) + schedulingNote(listOf(copy)))
    }

    fun deleteMany(ids: Set<Long>) = mutate {
        val removed = repo.update { list ->
            list.filter { it.id in ids }.also { list.removeAll(it) }
        }
        val app = getApplication<Application>()
        removed.forEach { Scheduler.cancel(app, it) }
        UiMessage(s(R.string.vm_tasks_deleted, removed.size), removed)
    }

    fun restoreTasks(tasks: List<Task>) = mutate {
        val restored = repo.update { list ->
            tasks.map { task ->
                val item = if (list.any { it.id == task.id }) task.copy(id = nextId(list)) else task
                list.add(item)
                item
            }
        }
        UiMessage(s(R.string.vm_tasks_restored, restored.size) + schedulingNote(restored))
    }

    fun setEnabledMany(ids: Set<Long>, enabled: Boolean) = mutate {
        val updated = repo.update { list ->
            list.indices.filter { list[it].id in ids }.map { index ->
                list[index].copy(enabled = enabled).also { list[index] = it }
            }
        }
        val status = s(if (enabled) R.string.vm_enabled else R.string.vm_disabled)
        UiMessage(s(R.string.vm_status_count, status, updated.size) + schedulingNote(updated))
    }

    fun importTasks(imported: List<Task>, append: Boolean, onFinished: () -> Unit) = mutate(onFinished = onFinished) {
        val (previous, inserted) = repo.update { list ->
            val previous = if (append) emptyList() else list.toList()
            if (!append) list.clear()
            val inserted = imported.sortedBy { it.order }.map { task ->
                val id = if (append || list.any { it.id == task.id }) nextId(list) else task.id
                task.copy(id = id, order = nextOrder(list)).also { list.add(it) }
            }
            previous to inserted
        }
        val app = getApplication<Application>()
        previous.forEach { Scheduler.cancel(app, it) }
        UiMessage(s(R.string.vm_tasks_imported, inserted.size) + schedulingNote(inserted))
    }

    fun clearTasks() = mutate {
        repo.update {
            Scheduler.cancelAll(getApplication())
            it.clear()
        }
        UiMessage(s(R.string.vm_tasks_cleared))
    }

    fun clearHistory() = viewModelScope.launch {
        try {
            withContext(Dispatchers.IO) { historyRepo.clear() }
            message(s(R.string.vm_history_cleared))
        } catch (e: Exception) {
            if (e is CancellationException) throw e
            message(s(R.string.vm_history_clear_failed))
        }
    }

    private fun mutate(onSuccess: () -> Unit = {}, onFinished: () -> Unit = {}, operation: () -> UiMessage) = viewModelScope.launch {
        try {
            val result = mutations.withLock {
                val (message, snapshot) = withContext(Dispatchers.IO) { operation() to repo.load() }
                _tasks.value = snapshot
                message
            }
            refreshLeaks(_tasks.value)
            feedback.send(result)
            onSuccess()
        } catch (e: Exception) {
            if (e is CancellationException) throw e
            message(s(R.string.vm_operation_failed, e.localizedMessage ?: s(R.string.vm_retry)))
        } finally {
            onFinished()
        }
    }

    private fun schedulingNote(tasks: List<Task>): String {
        val app = getApplication<Application>()
        var unscheduled = 0
        tasks.forEach { if (Scheduler.schedule(app, it) == null && it.enabled) unscheduled++ }
        return if (unscheduled > 0) s(R.string.vm_unscheduled, unscheduled) else ""
    }

    private fun nextId(tasks: List<Task>): Long {
        var id = System.currentTimeMillis()
        while (tasks.any { it.id == id }) id++
        return id
    }

    private fun nextOrder(tasks: List<Task>) = (tasks.maxOfOrNull { it.order } ?: -1) + 1

    fun nextTimeText(task: Task): String {
        val time = Scheduler.nextTriggerMillis(task) ?: return s(R.string.vm_no_schedule)
        return SimpleDateFormat("MM-dd HH:mm", Locale.getDefault()).format(Date(time))
    }
}
