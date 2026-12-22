package io.github.simon1uo.autopilot.engine

import android.content.Context
import android.os.BatteryManager
import io.github.simon1uo.autopilot.R
import io.github.simon1uo.autopilot.data.AppLocale
import io.github.simon1uo.autopilot.model.Task
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

/**
 * 变量占位符（魔法文本）：纯字符串替换，不执行任何表达式。
 * 支持 token（大小写不敏感）：{time} {date} {weekday} {battery} {charging} {task}。
 * 未知 token 原样保留。
 */
object Template {
    data class Labels(
        val weekdays: List<String>,
        val charging: String,
        val notCharging: String,
        val unknown: String,
    )

    data class Vars(
        val timeMillis: Long,
        val batteryPercent: Int?,
        val charging: Boolean?,
        val taskName: String,
        val zone: ZoneId = ZoneId.systemDefault(),
        val variables: Map<String, String> = emptyMap(),
        val labels: Labels? = null,
    )

    private val timeFormatter = DateTimeFormatter.ofPattern("HH:mm")
    private val dateFormatter = DateTimeFormatter.ofPattern("yyyy-MM-dd")
    private val weekdayNames = arrayOf("周一", "周二", "周三", "周四", "周五", "周六", "周日")
    private val tokenRegex = Regex("\\{([^}]*)\\}")

    fun render(text: String, vars: Vars): String {
        if (text.isEmpty()) return text
        val zdt = Instant.ofEpochMilli(vars.timeMillis).atZone(vars.zone)
        return tokenRegex.replace(text) { match ->
            val group = match.groupValues[1]
            // {var:key}：大小写不敏感前缀 var:，key 原样保留大小写
            if (group.length >= 4 && group.regionMatches(0, "var:", 0, 4, ignoreCase = true)) {
                return@replace vars.variables[group.substring(4)] ?: match.value
            }
            when (group.lowercase(Locale.ROOT)) {
                "time" -> zdt.format(timeFormatter)
                "date" -> zdt.format(dateFormatter)
                "weekday" -> (vars.labels?.weekdays ?: weekdayNames.toList()).getOrElse(zdt.dayOfWeek.value - 1) { "" }
                "battery" -> vars.batteryPercent?.let { "$it%" } ?: "?"
                "charging" -> when (vars.charging) {
                    true -> vars.labels?.charging ?: "充电中"
                    false -> vars.labels?.notCharging ?: "未充电"
                    null -> vars.labels?.unknown ?: "未知"
                }
                "task" -> vars.taskName
                else -> match.value // 未知 token 原样保留
            }
        }
    }

    fun varsFrom(ctx: Context, task: Task): Vars {
        val lctx = AppLocale.wrap(ctx)
        val labels = Labels(
            weekdays = listOf(
                R.string.core_weekday_mon, R.string.core_weekday_tue, R.string.core_weekday_wed,
                R.string.core_weekday_thu, R.string.core_weekday_fri, R.string.core_weekday_sat,
                R.string.core_weekday_sun,
            ).map { lctx.getString(it) },
            charging = lctx.getString(R.string.core_tpl_charging),
            notCharging = lctx.getString(R.string.core_tpl_not_charging),
            unknown = lctx.getString(R.string.core_tpl_unknown),
        )
        val battery = ctx.getSystemService(BatteryManager::class.java)
        val percent = runCatching {
            battery?.getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY)
        }.getOrNull()?.takeIf { it in 0..100 }
        val charging = runCatching { battery?.isCharging }.getOrNull()
        return Vars(
            timeMillis = System.currentTimeMillis(),
            batteryPercent = percent,
            charging = charging,
            taskName = task.name,
            variables = task.variables,
            labels = labels,
        )
    }
}
