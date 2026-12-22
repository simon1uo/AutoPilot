package io.github.simon1uo.autopilot.data

import io.github.simon1uo.autopilot.model.HistoryEntry

/**
 * Pure statistics and CSV helpers for [HistoryEntry] lists.
 * No Android dependencies, so it is directly unit-testable.
 */
object HistoryStats {
    data class Stats(
        val total: Int,
        val success: Int,
        val restricted: Int,
        val failed: Int,
        val avgDriftMs: Long?,
        val successRate: Double,
    )

    private const val CSV_HEADER =
        "timestamp,taskName,triggerSource,success,message,durationMs,driftMs,warningCount"

    fun summarize(entries: List<HistoryEntry>): Stats {
        val total = entries.size
        val success = entries.count { it.success }
        val restricted = entries.count { !it.success && it.warningCount > 0 }
        val failed = entries.count { !it.success && it.warningCount == 0 }
        val avgDriftMs = entries.mapNotNull { it.driftMs }
            .takeIf { it.isNotEmpty() }
            ?.average()
            ?.toLong()
        val successRate = if (total == 0) 0.0 else success.toDouble() / total
        return Stats(total, success, restricted, failed, avgDriftMs, successRate)
    }

    fun toCsv(entries: List<HistoryEntry>, messageOf: (HistoryEntry) -> String = { it.message }): String = buildString {
        append(CSV_HEADER)
        entries.forEach { entry ->
            append('\n')
            append(csvRow(entry, messageOf))
        }
    }

    private fun csvRow(entry: HistoryEntry, messageOf: (HistoryEntry) -> String): String = listOf(
        entry.timestamp.toString(),
        entry.taskName,
        entry.triggerSource,
        entry.success.toString(),
        messageOf(entry),
        entry.durationMs.toString(),
        entry.driftMs?.toString() ?: "",
        entry.warningCount.toString(),
    ).joinToString(",") { escape(it) }

    private fun escape(value: String): String =
        if (value.any { it == ',' || it == '"' || it == '\n' || it == '\r' }) {
            "\"" + value.replace("\"", "\"\"") + "\""
        } else {
            value
        }
}
