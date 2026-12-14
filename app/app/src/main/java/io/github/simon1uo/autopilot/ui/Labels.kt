package io.github.simon1uo.autopilot.ui

import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import io.github.simon1uo.autopilot.R
import io.github.simon1uo.autopilot.model.ActionType
import io.github.simon1uo.autopilot.model.ConditionType
import io.github.simon1uo.autopilot.model.EventType
import io.github.simon1uo.autopilot.model.StepStatus
import io.github.simon1uo.autopilot.model.TriggerType

/** 枚举标签的 Compose 解析（按资源本地化）。 */
@Composable
fun actionLabel(type: ActionType): String = stringResource(
    when (type) {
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
)

@Composable
fun triggerTypeLabel(type: TriggerType): String = stringResource(
    when (type) {
        TriggerType.TIME -> R.string.trigger_time
        TriggerType.EVENT -> R.string.trigger_event
    }
)

@Composable
fun eventTypeLabel(type: EventType?): String = stringResource(
    when (type) {
        EventType.BOOT -> R.string.event_boot
        EventType.POWER_CONNECTED -> R.string.event_power_connected
        EventType.POWER_DISCONNECTED -> R.string.event_power_disconnected
        EventType.BATTERY_LEVEL -> R.string.event_battery_level
        EventType.WIFI_CONNECTED -> R.string.event_wifi_connected
        EventType.WIFI_DISCONNECTED -> R.string.event_wifi_disconnected
        EventType.SCREEN_ON -> R.string.event_screen_on
        EventType.SCREEN_OFF -> R.string.event_screen_off
        null -> R.string.trigger_event
    }
)

@Composable
fun conditionTypeLabel(type: ConditionType): String = stringResource(
    when (type) {
        ConditionType.CHARGING -> R.string.condition_charging
        ConditionType.BATTERY_ABOVE -> R.string.condition_battery_above
        ConditionType.BATTERY_BELOW -> R.string.condition_battery_below
        ConditionType.WIFI_CONNECTED -> R.string.condition_wifi_connected
        ConditionType.WIFI_DISCONNECTED -> R.string.condition_wifi_disconnected
        ConditionType.BLUETOOTH_CONNECTED -> R.string.condition_bluetooth_connected
        ConditionType.SCREEN_ON -> R.string.condition_screen_on
        ConditionType.SCREEN_OFF -> R.string.condition_screen_off
    }
)

fun stepStatusRes(status: StepStatus): Int = when (status) {
    StepStatus.SUCCESS -> R.string.status_success
    StepStatus.RESTRICTED -> R.string.status_restricted
    StepStatus.FAILED -> R.string.status_failed
    StepStatus.SKIPPED -> R.string.status_skipped
}

@Composable
fun stepStatusLabel(status: StepStatus): String = stringResource(stepStatusRes(status))
