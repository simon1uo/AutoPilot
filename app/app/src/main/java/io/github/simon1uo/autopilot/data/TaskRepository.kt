package io.github.simon1uo.autopilot.data

import android.content.Context
import io.github.simon1uo.autopilot.model.Action
import io.github.simon1uo.autopilot.model.Task
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.boolean
import kotlinx.serialization.json.int
import java.io.File

/** 极简 JSON 文件持久化，含 v1->v2 自动迁移。 */
class TaskRepository(private val filesDir: File) {
    constructor(ctx: Context) : this(ctx.filesDir)

    private val file = File(filesDir, "tasks.json")
    private val json = Json { prettyPrint = true; ignoreUnknownKeys = true; encodeDefaults = true; coerceInputValues = true }

    fun load(): MutableList<Task> = synchronized(lock) {
        try {
            val list = if (file.exists()) parse(file.readText(), persistMigration = true) else mutableListOf()
            list.sortedBy { it.order }.toMutableList()
        } catch (e: Exception) {
            AppLogger(filesDir).error("TaskRepository", "Read failed: ${e.message}")
            mutableListOf()
        }
    }

    fun save(tasks: List<Task>) = synchronized(lock) {
        try {
            file.replaceText(json.encodeToString(tasks))
        } catch (e: Exception) {
            AppLogger(filesDir).error("TaskRepository", "Write failed: ${e.message}")
            throw e
        }
    }

    fun <T> update(change: (MutableList<Task>) -> T): T = synchronized(lock) {
        val tasks = load()
        val result = change(tasks)
        save(tasks)
        result
    }

    companion object {
        private val lock = Any()
    }

    /**
     * 读取并迁移。v1 任务无 actions 字段，只有 wakeScreen/launchApp 两个布尔，
     * 自动转换为动作列表。
     */
    fun decodeTasks(text: String): List<Task> = parse(text, persistMigration = false)

    private fun parse(text: String, persistMigration: Boolean): MutableList<Task> {
        // 先尝试直接按 v2 解析
        val raw = json.parseToJsonElement(text).jsonArray
        val result = mutableListOf<Task>()
        var changed = false
        for (el in raw) {
            val obj = el.jsonObject
            if (obj.containsKey("actions")) {
                result.add(json.decodeFromJsonElement(Task.serializer(), obj))
            } else {
                // v1 -> v2 迁移
                changed = true
                val id = obj["id"]?.jsonPrimitive?.let { runCatching { it.toString().toLong() }.getOrNull() } ?: System.currentTimeMillis()
                val name = obj["name"]?.jsonPrimitive?.content ?: "新任务"
                val enabled = obj["enabled"]?.jsonPrimitive?.boolean ?: true
                val hour = obj["hour"]?.jsonPrimitive?.int ?: 7
                val minute = obj["minute"]?.jsonPrimitive?.int ?: 0
                val interval = obj["intervalMinutes"]?.jsonPrimitive?.let { runCatching { it.int }.getOrNull() } ?: 0
                val days = (obj["daysOfWeek"]?.jsonArray)?.map { it.jsonPrimitive.boolean } ?: List(7) { true }
                val pkg = obj["packageName"]?.jsonPrimitive?.content ?: ""
                val act = obj["activityName"]?.jsonPrimitive?.content ?: ""
                val label = obj["appLabel"]?.jsonPrimitive?.content ?: ""
                val wake = obj["wakeScreen"]?.jsonPrimitive?.boolean ?: true
                val launch = obj["launchApp"]?.jsonPrimitive?.boolean ?: true
                val acts = mutableListOf<Action>()
                if (wake) acts.add(Action.wake())
                if (launch && pkg.isNotBlank()) acts.add(Action.launch(pkg, act, label))
                if (acts.isEmpty()) acts.add(Action.wake())
                result.add(Task(id, name, enabled, hour, minute, days, interval, acts))
            }
        }
        // 为完全缺少 order 的旧列表保留原有顺序
        if (result.isNotEmpty() && raw.none { it.jsonObject.containsKey("order") }) {
            for ((i, t) in result.withIndex()) result[i] = t.copy(order = i)
            changed = true
        }
        if (changed && persistMigration) runCatching { save(result) }
        return result
    }
}