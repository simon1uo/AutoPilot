package io.github.simon1uo.autopilot.data

import android.content.Context
import java.io.File
import java.io.IOException
import java.time.Instant

class AppLogger(filesDir: File, private val maxBytes: Long = 1_048_576) {
    constructor(ctx: Context) : this(ctx.filesDir)

    init { require(maxBytes > 0) }

    private val directory = File(filesDir, "logs")
    private val current = File(directory, "autopilot.log")
    private val archive = File(directory, "autopilot.log.1")

    fun info(tag: String, message: String) = write("INFO", tag, message)
    fun warn(tag: String, message: String) = write("WARN", tag, message)
    fun error(tag: String, message: String) = write("ERROR", tag, message)

    private fun write(level: String, tag: String, message: String) = synchronized(lock) {
        val cleanMessage = message.replace("\r", "\\r").replace("\n", "\\n")
        val line = "${Instant.now()} $level [${tag.replace(Regex("[\\r\\n]"), " ")}] $cleanMessage"
        val encoded = line.take(maxBytes.coerceAtMost(Int.MAX_VALUE.toLong()).toInt()).toByteArray()
        val length = (maxBytes - 1).coerceIn(0, encoded.size.toLong()).toInt()
        var end = length
        while (end in 1 until encoded.size && encoded[end].toInt() and 0xC0 == 0x80) end--
        try {
            directory.mkdirs()
            if (current.length() + end + 1 > maxBytes && current.exists()) {
                if (!current.renameTo(archive)) throw IOException("Log rotation failed")
            }
            current.appendBytes(encoded.copyOf(end) + byteArrayOf(10))
        } catch (e: IOException) {
            System.err.println("AppLogger: ${e.message}")
        }
    }

    fun recentLines(lines: Int): List<String> = synchronized(lock) {
        logFiles().flatMap { it.readLines() }.takeLast(lines.coerceAtLeast(0))
    }

    fun exportDiagnosticReport(): String = synchronized(lock) {
        logFiles().joinToString("") { it.readText() }
    }

    private fun logFiles() = listOf(archive, current).filter { it.isFile }

    companion object {
        private val lock = Any()
    }
}
