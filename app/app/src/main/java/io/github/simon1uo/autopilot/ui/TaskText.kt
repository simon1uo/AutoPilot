package io.github.simon1uo.autopilot.ui

import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import io.github.simon1uo.autopilot.R
import io.github.simon1uo.autopilot.model.Action
import io.github.simon1uo.autopilot.model.ActionType
import io.github.simon1uo.autopilot.model.Task
import io.github.simon1uo.autopilot.model.TriggerType

/** 调度文案（按资源本地化）。 */
@Composable
fun taskScheduleText(task: Task): String = when {
    task.onceAt > 0 -> stringResource(R.string.ux_once, formatTimestamp(task.onceAt, "MM-dd HH:mm"))
    task.triggerType == TriggerType.EVENT -> eventTypeLabel(task.eventType)
    task.intervalMinutes > 0 -> stringResource(R.string.ux_interval, task.intervalMinutes)
    task.randomWindow -> stringResource(
        R.string.ux_random,
        String.format("%02d:%02d", task.hour, task.minute),
        String.format("%02d:%02d", task.windowEndHour, task.windowEndMinute),
    )
    else -> stringResource(R.string.ux_fixed, String.format("%02d:%02d", task.hour, task.minute)) +
        " · " + taskPeriodText(task)
}

/** 星期周期文案（按资源本地化）。 */
@Composable
fun taskPeriodText(task: Task): String {
    if (task.isCnWorkday) return stringResource(R.string.ux_period_cn)
    if (task.isAlternating) return stringResource(R.string.ux_period_alt)
    val selected = (0..6).filter { task.daysOfWeek.getOrNull(it) == true }
    return when (selected) {
        (0..6).toList() -> stringResource(R.string.ux_period_daily)
        (0..4).toList() -> stringResource(R.string.ux_period_workday)
        listOf(5, 6) -> stringResource(R.string.ux_period_weekend)
        emptyList<Int>() -> stringResource(R.string.ux_period_none)
        else -> {
            val sep = stringResource(R.string.ux_day_sep)
            val days = selected.map { stringResource(dayRes(it)) }.joinToString(sep)
            stringResource(R.string.ux_period_weekdays, days)
        }
    }
}

/** 星期索引（0=周一）到本地化星期文案资源。 */
private fun dayRes(index: Int): Int = when (index) {
    0 -> R.string.ux_day_mon
    1 -> R.string.ux_day_tue
    2 -> R.string.ux_day_wed
    3 -> R.string.ux_day_thu
    4 -> R.string.ux_day_fri
    5 -> R.string.ux_day_sat
    else -> R.string.ux_day_sun
}

/** 动作摘要（按资源本地化）。 */
@Composable
fun actionSummaryText(action: Action): String = when (action.type) {
    ActionType.WAKE_SCREEN -> stringResource(R.string.ux_act_wake)
    ActionType.LAUNCH_APP -> {
        val target = action.appLabel.ifBlank {
            action.packageName.ifBlank { stringResource(R.string.ux_unknown_app) }
        }
        stringResource(R.string.ux_act_launch, target)
    }
    ActionType.WAIT -> stringResource(R.string.ux_act_wait, action.waitSeconds)
    ActionType.SET_VOLUME -> stringResource(R.string.ux_act_volume, action.volumePercent)
    ActionType.TOGGLE_WIFI ->
        stringResource(if (action.turnOn) R.string.ux_act_wifi_on else R.string.ux_act_wifi_off)
    ActionType.TOGGLE_BLUETOOTH ->
        stringResource(if (action.turnOn) R.string.ux_act_bt_on else R.string.ux_act_bt_off)
    ActionType.NOTIFY -> {
        val msg = action.message.ifBlank { stringResource(R.string.ux_empty) }
        stringResource(R.string.ux_act_notify, msg)
    }
    ActionType.BEEP_VIBRATE -> stringResource(R.string.ux_act_beep)
    ActionType.OPEN_URL -> {
        val url = action.url.ifBlank { stringResource(R.string.ux_not_configured) }
        stringResource(R.string.ux_act_open_url, url)
    }
    ActionType.HTTP_REQUEST -> {
        val url = action.url.ifBlank { stringResource(R.string.ux_not_configured) }
        stringResource(R.string.ux_act_http, action.httpMethod, url)
    }
    ActionType.DND ->
        stringResource(if (action.turnOn) R.string.ux_act_dnd_on else R.string.ux_act_dnd_off)
    ActionType.MEDIA_CONTROL -> stringResource(R.string.ux_act_media, action.mediaCommand)
    ActionType.DIAL_SMS ->
        if (action.smsText.isNotBlank()) stringResource(R.string.ux_act_sms, action.phoneNumber)
        else {
            val number = action.phoneNumber.ifBlank { stringResource(R.string.ux_not_configured) }
            stringResource(R.string.ux_act_dial, number)
        }
}
