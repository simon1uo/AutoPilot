package io.github.simon1uo.autopilot.data

import android.annotation.SuppressLint
import android.content.Context
import io.github.simon1uo.autopilot.R
import io.github.simon1uo.autopilot.model.ConditionType
import io.github.simon1uo.autopilot.model.HistoryEntry
import io.github.simon1uo.autopilot.model.HistoryText
import io.github.simon1uo.autopilot.model.StepLogEntry

/** 把资源 id 变成结构化历史文案（资源名 + 参数），供写入历史记录。 */
fun historyTextOf(ctx: Context, resId: Int, vararg args: Any?): HistoryText =
    HistoryText(
        key = ctx.resources.getResourceEntryName(resId),
        args = args.map { it?.toString() ?: "" },
    )

/**
 * 按当前语言渲染结构化历史文案。
 * - 普通 key 是 strings 资源名（如 "core_success"）
 * - 特殊 key "condition_unmet"：args = [ConditionType.name, value, "1"/"0"(unreadable)]
 */
@SuppressLint("DiscouragedApi")
fun renderHistoryText(ctx: Context, text: HistoryText?): String {
    if (text == null || text.key.isBlank()) return ""
    if (text.key == "condition_unmet") return renderConditionUnmet(ctx, text.args)
    val res = ctx.resources
    val id = res.getIdentifier(text.key, "string", ctx.packageName)
    if (id == 0) return text.args.joinToString(" ")
    val template = res.getString(id)
    if (text.args.isEmpty()) return template
    val args = text.args.map { it.toIntOrNull() ?: it }.toTypedArray()
    return try {
        String.format(template, *args)
    } catch (e: Exception) {
        template
    }
}

private fun renderConditionUnmet(ctx: Context, args: List<String>): String {
    val type = runCatching { ConditionType.valueOf(args.getOrElse(0) { "" }) }.getOrNull() ?: return ""
    val value = args.getOrElse(1) { "" }
    val unreadable = args.getOrElse(2) { "0" } == "1"
    val desc = when {
        unreadable && type == ConditionType.CHARGING -> ctx.getString(R.string.core_unreadable_charging)
        unreadable -> ctx.getString(R.string.core_unreadable_battery)
        value.isNotBlank() -> "${ctx.getString(conditionLabelRes(type))} $value"
        else -> ctx.getString(conditionLabelRes(type))
    }
    return ctx.getString(R.string.core_condition_unmet, desc)
}

private fun conditionLabelRes(type: ConditionType): Int = when (type) {
    ConditionType.CHARGING -> R.string.condition_charging
    ConditionType.BATTERY_ABOVE -> R.string.condition_battery_above
    ConditionType.BATTERY_BELOW -> R.string.condition_battery_below
    ConditionType.WIFI_CONNECTED -> R.string.condition_wifi_connected
    ConditionType.WIFI_DISCONNECTED -> R.string.condition_wifi_disconnected
    ConditionType.BLUETOOTH_CONNECTED -> R.string.condition_bluetooth_connected
    ConditionType.SCREEN_ON -> R.string.condition_screen_on
    ConditionType.SCREEN_OFF -> R.string.condition_screen_off
}

/** 历史摘要：优先按当前语言渲染结构化文案；旧数据先尝试还原结构，最后回退到已存字符串。 */
fun HistoryEntry.displayMessage(ctx: Context): String =
    renderHistoryText(ctx, messageText)
        .ifBlank { renderHistoryText(ctx, LegacyHistoryText.message(message)) }
        .ifBlank { message }

/** 步骤详情：优先按当前语言渲染结构化文案；旧数据先尝试还原结构，最后回退到已存字符串。 */
fun StepLogEntry.displayDetail(ctx: Context): String =
    renderHistoryText(ctx, detailText)
        .ifBlank { renderHistoryText(ctx, LegacyHistoryText.detail(detail)) }
        .ifBlank { detail }
