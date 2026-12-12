package io.github.simon1uo.autopilot.data

import io.github.simon1uo.autopilot.model.Task
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.encodeToJsonElement
import kotlinx.serialization.json.put
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * 可分享的单任务配方（v0.10.0）。
 *
 * 编码格式为 {schemaVersion:1, type:"recipe", app:"AutoPilot", exportedAt, tasks:[task]}，
 * 与任务备份/导入共用 tasks 数组，因此既能单独分享给他人，也能被既有导入逻辑识别。
 */
object TaskRecipe {
    private val json = Json { prettyPrint = true; ignoreUnknownKeys = true; encodeDefaults = true; coerceInputValues = true }

    /** 单任务配方：{schemaVersion:1,type:"recipe",app:"AutoPilot",exportedAt,tasks:[task]}，与导入兼容（tasks 数组）。 */
    fun encode(task: Task): String {
        val root = buildJsonObject {
            put("schemaVersion", 1)
            put("type", "recipe")
            put("app", "AutoPilot")
            put("exportedAt", SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ssXXX", Locale.US).format(Date()))
            put("tasks", JsonArray(listOf(json.encodeToJsonElement(Task.serializer(), task))))
        }
        return json.encodeToString(JsonObject.serializer(), root)
    }

    /** 解析一个配方：支持含 tasks 数组的封装（取第一个），或单个 Task 对象（含 actions 字段）。失败返回 null。 */
    fun decode(text: String): Task? = runCatching {
        val el = json.parseToJsonElement(text)
        if (el !is JsonObject) return@runCatching null
        val tasks = el["tasks"]
        when {
            tasks is JsonArray && tasks.isNotEmpty() ->
                json.decodeFromJsonElement(Task.serializer(), tasks[0])
            el.containsKey("actions") ->
                json.decodeFromJsonElement(Task.serializer(), el)
            else -> null
        }
    }.getOrNull()
}
