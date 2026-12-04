package io.github.simon1uo.autopilot.data

import android.content.Context
import io.github.simon1uo.autopilot.model.HistoryEntry
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.io.File

class HistoryRepository(private val filesDir: File) {
    constructor(ctx: Context) : this(ctx.filesDir)

    private val file = File(filesDir, "history.json")

    fun load(): MutableList<HistoryEntry> = synchronized(lock) {
        try {
            if (file.exists()) json.decodeFromString<List<HistoryEntry>>(file.readText()).toMutableList()
            else mutableListOf()
        } catch (e: Exception) {
            AppLogger(filesDir).error("HistoryRepository", "Read failed: ${e.message}")
            mutableListOf()
        }
    }

    fun add(entry: HistoryEntry) = synchronized(lock) { save(listOf(entry) + load()) }

    fun save(list: List<HistoryEntry>) = synchronized(lock) {
        try {
            file.replaceText(json.encodeToString(list.take(MAX_ENTRIES)))
            revision.value++
        } catch (e: Exception) {
            AppLogger(filesDir).error("HistoryRepository", "Write failed: ${e.message}")
            throw e
        }
    }

    fun clear() = save(emptyList())

    companion object {
        private val lock = Any()
        private val revision = MutableStateFlow(0L)
        val changes = revision.asStateFlow()
        private const val MAX_ENTRIES = 200
        private val json = Json { prettyPrint = true; ignoreUnknownKeys = true; encodeDefaults = true }
    }
}
