package io.github.simon1uo.autopilot.model

import io.github.simon1uo.autopilot.engine.Scheduler
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.jsonObject

/**
 * PUT / PATCH 请求体的合并与校验（无 Android 依赖，便于在 src/test 直接测）。
 *
 * 语义对齐 App 内编辑：id 固定来自路径、order 始终服务端所有；校验规则见 v0.7.0 设计 3.3。
 */
object TaskMutator {
    private val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
        coerceInputValues = true
    }

    /** PUT：全量替换，保留 id/order；body 显式 id 与路径冲突则抛 IllegalArgumentException。 */
    fun full(existing: Task, body: Task, bodyHasId: Boolean, pathId: Long): Task {
        require(!bodyHasId || body.id == pathId) { "body id 与路径 id 不一致" }
        return body.copy(id = pathId, order = existing.order)
    }

    /** PATCH：只覆盖 patch 中出现的键（浅合并）；id/order 始终沿用 existing。 */
    fun patch(existing: Task, patch: JsonObject, pathId: Long): Task {
        (patch["id"] as? JsonPrimitive)?.let {
            require(it.content.toLongOrNull() == pathId) { "body id 与路径 id 不一致" }
        }
        val base = json.encodeToJsonElement(Task.serializer(), existing).jsonObject
        val overlay = patch.filterKeys { it != "id" && it != "order" }
        val merged = JsonObject(base + overlay)
        return json.decodeFromJsonElement(Task.serializer(), merged)
    }

    /** 校验合并后的任务；null 表示合法，否则返回中文原因。 */
    fun validate(task: Task): String? {
        if (task.name.isBlank()) return "任务名不能为空"
        if (task.hour !in 0..23 || task.minute !in 0..59) return "时间无效"
        if (task.intervalMinutes < 0) return "重复间隔不能为负"
        if (task.weekPeriod == WeekPeriod.WEEKLY && task.daysOfWeek.none { it }) {
            return "周期为每周时至少选择一天"
        }
        if (task.randomWindow &&
            (task.windowEndHour !in 0..23 ||
                task.windowEndMinute !in 0..59 ||
                Scheduler.windowLengthMinutes(task) == 0)
        ) {
            return "随机区间无效（开始不能等于结束）"
        }
        if (task.actions.any { it.type == ActionType.LAUNCH_APP && it.packageName.isBlank() }) {
            return "启动 App 动作缺少包名"
        }
        return null
    }
}
