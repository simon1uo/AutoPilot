package io.github.simon1uo.autopilot.data

import android.content.Context
import io.github.simon1uo.autopilot.R
import io.github.simon1uo.autopilot.model.Action
import io.github.simon1uo.autopilot.model.Task
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.encodeToJsonElement
import kotlinx.serialization.json.put
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.boolean
import kotlinx.serialization.json.int
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** 极简 JSON 文件持久化，含 v1->v2 自动迁移。 */
class TaskRepository(private val filesDir: File, private val defaultTaskName: String = "新任务") {
    constructor(ctx: Context) : this(ctx.filesDir, AppLocale.wrap(ctx).getString(R.string.tl_new_task_default))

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
            runCatching { onSaved?.invoke(tasks) }
            Unit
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

    /**
     * 导出为带版本封装的 JSON（设计 3.5）：
     * 顶层 { schemaVersion: 1, exportedAt, app: "AutoPilot", tasks: [...] }。
     * 使用与保存相同的 json（encodeDefaults=true），任务字段完整可还原。
     */
    fun exportEnvelope(tasks: List<Task>): String {
        val root = buildJsonObject {
            put("schemaVersion", 1)
            put("exportedAt", SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ssXXX", Locale.US).format(Date()))
            put("app", "AutoPilot")
            put("tasks", JsonArray(tasks.map { json.encodeToJsonElement(Task.serializer(), it) }))
        }
        return json.encodeToString(JsonObject.serializer(), root)
    }

    companion object {
        private val lock = Any()

        /** v0.8.1：保存成功后的回调（由 Application 注入，转交 BackupManager 做本机备份）。 */
        @Volatile
        var onSaved: ((List<Task>) -> Unit)? = null
    }

    /**
     * 读取并迁移。v1 任务无 actions 字段，只有 wakeScreen/launchApp 两个布尔，
     * 自动转换为动作列表。
     */
    fun decodeTasks(text: String): List<Task> = parse(text, persistMigration = false)

    private fun parse(text: String, persistMigration: Boolean): MutableList<Task> {
        // 同时接受新封装对象（含 tasks 字段）与旧的纯数组。
        val rootEl = json.parseToJsonElement(text)
        val raw = if (rootEl is JsonObject) rootEl["tasks"]?.jsonArray ?: JsonArray(emptyList()) else rootEl.jsonArray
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
                val name = obj["name"]?.jsonPrimitive?.content ?: defaultTaskName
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