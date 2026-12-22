package io.github.simon1uo.autopilot.engine

import android.content.Context
import io.github.simon1uo.autopilot.R
import io.github.simon1uo.autopilot.model.Action
import io.github.simon1uo.autopilot.model.ActionType

/** 动作类型与摘要的本地化文本（非 Compose 场景，如通知、历史报告、试运行）。 */
fun actionLabelRes(type: ActionType): Int = when (type) {
    ActionType.WAKE_SCREEN -> R.string.action_wake_screen
    ActionType.LAUNCH_APP -> R.string.action_launch_app
    ActionType.WAIT -> R.string.action_wait
    ActionType.SET_VOLUME -> R.string.action_set_volume
    ActionType.TOGGLE_WIFI -> R.string.action_toggle_wifi
    ActionType.TOGGLE_BLUETOOTH -> R.string.action_toggle_bluetooth
    ActionType.NOTIFY -> R.string.action_notify
    ActionType.BEEP_VIBRATE -> R.string.action_beep_vibrate
    ActionType.OPEN_URL -> R.string.action_open_url
    ActionType.HTTP_REQUEST -> R.string.action_http_request
    ActionType.DND -> R.string.action_dnd
    ActionType.MEDIA_CONTROL -> R.string.action_media_control
    ActionType.DIAL_SMS -> R.string.action_dial_sms
}

fun localizedActionLabel(ctx: Context, type: ActionType): String = ctx.getString(actionLabelRes(type))

fun localizedActionSummary(ctx: Context, action: Action): String = when (action.type) {
    ActionType.WAKE_SCREEN -> ctx.getString(R.string.ux_act_wake)
    ActionType.LAUNCH_APP -> {
        val target = action.appLabel.ifBlank {
            action.packageName.ifBlank { ctx.getString(R.string.ux_unknown_app) }
        }
        ctx.getString(R.string.ux_act_launch, target)
    }
    ActionType.WAIT -> ctx.getString(R.string.ux_act_wait, action.waitSeconds)
    ActionType.SET_VOLUME -> ctx.getString(R.string.ux_act_volume, action.volumePercent)
    ActionType.TOGGLE_WIFI -> ctx.getString(if (action.turnOn) R.string.ux_act_wifi_on else R.string.ux_act_wifi_off)
    ActionType.TOGGLE_BLUETOOTH -> ctx.getString(if (action.turnOn) R.string.ux_act_bt_on else R.string.ux_act_bt_off)
    ActionType.NOTIFY -> ctx.getString(R.string.ux_act_notify, action.message.ifBlank { ctx.getString(R.string.ux_empty) })
    ActionType.BEEP_VIBRATE -> ctx.getString(R.string.ux_act_beep)
    ActionType.OPEN_URL -> ctx.getString(R.string.ux_act_open_url, action.url.ifBlank { ctx.getString(R.string.ux_not_configured) })
    ActionType.HTTP_REQUEST -> ctx.getString(R.string.ux_act_http, action.httpMethod, action.url.ifBlank { ctx.getString(R.string.ux_not_configured) })
    ActionType.DND -> ctx.getString(if (action.turnOn) R.string.ux_act_dnd_on else R.string.ux_act_dnd_off)
    ActionType.MEDIA_CONTROL -> ctx.getString(R.string.ux_act_media, action.mediaCommand)
    ActionType.DIAL_SMS -> if (action.smsText.isNotBlank()) ctx.getString(R.string.ux_act_sms, action.phoneNumber)
        else ctx.getString(R.string.ux_act_dial, action.phoneNumber.ifBlank { ctx.getString(R.string.ux_not_configured) })
}
