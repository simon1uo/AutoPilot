package io.github.simon1uo.autopilot.engine

import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.os.BatteryManager
import android.os.PowerManager
import android.bluetooth.BluetoothManager
import io.github.simon1uo.autopilot.R
import io.github.simon1uo.autopilot.data.AppLocale
import io.github.simon1uo.autopilot.model.Condition
import io.github.simon1uo.autopilot.model.ConditionType
import io.github.simon1uo.autopilot.model.label

/** 条件求值所需的设备状态快照；null 表示该状态不可读取。 */
data class ConditionInputs(
    val charging: Boolean? = null,
    val batteryPercent: Int? = null,
    val wifiConnected: Boolean? = null,
    val bluetoothConnected: Boolean? = null,
    val screenOn: Boolean? = null,
)

/** 条件求值结果；未通过时给出中文失败原因，并附带结构化失败信息（供历史记录按当前语言重渲染）。 */
data class ConditionResult(
    val passed: Boolean,
    val failedReason: String? = null,
    val failedType: ConditionType? = null,
    val failedValue: Int = 0,
    val failedUnreadable: Boolean = false,
)

/**
 * 纯函数求值：只评估 enabled 的条件，遇到第一个不满足即返回失败。
 * 全部满足或没有（启用的）条件时通过。
 */
fun evaluate(
    inputs: ConditionInputs,
    conditions: List<Condition>,
    labelOf: (ConditionType) -> String = { it.label() },
    unmetFormat: String = "条件未满足：%1\$s",
    unreadableCharging: String = "无法读取充电状态",
    unreadableBattery: String = "无法读取电量",
): ConditionResult {
    for (c in conditions) {
        if (!c.enabled) continue
        val ok: Boolean
        var reason: String
        var unreadable = false
        when (c.type) {
            ConditionType.CHARGING -> {
                ok = inputs.charging == true
                if (inputs.charging == null) { unreadable = true; reason = unreadableCharging } else reason = labelOf(c.type)
            }
            ConditionType.BATTERY_ABOVE -> {
                val b = inputs.batteryPercent
                ok = b != null && b >= c.value
                if (b == null) { unreadable = true; reason = unreadableBattery } else reason = "${labelOf(c.type)} ${c.value}"
            }
            ConditionType.BATTERY_BELOW -> {
                val b = inputs.batteryPercent
                ok = b != null && b <= c.value
                if (b == null) { unreadable = true; reason = unreadableBattery } else reason = "${labelOf(c.type)} ${c.value}"
            }
            ConditionType.WIFI_CONNECTED -> {
                ok = inputs.wifiConnected == true
                reason = labelOf(c.type)
            }
            ConditionType.WIFI_DISCONNECTED -> {
                ok = inputs.wifiConnected == false
                reason = labelOf(c.type)
            }
            ConditionType.BLUETOOTH_CONNECTED -> {
                ok = inputs.bluetoothConnected == true
                reason = labelOf(c.type)
            }
            ConditionType.SCREEN_ON -> {
                ok = inputs.screenOn == true
                reason = labelOf(c.type)
            }
            ConditionType.SCREEN_OFF -> {
                ok = inputs.screenOn == false
                reason = labelOf(c.type)
            }
        }
        if (!ok) return ConditionResult(
            passed = false,
            failedReason = String.format(unmetFormat, reason),
            failedType = c.type,
            failedValue = c.value,
            failedUnreadable = unreadable,
        )
    }
    return ConditionResult(passed = true)
}

/** 读取设备当前状态；任何异常均兜底为 null/false，不抛出。 */
fun readInputs(ctx: Context): ConditionInputs {
    val charging = runCatching {
        val bm = ctx.getSystemService(Context.BATTERY_SERVICE) as BatteryManager
        bm.isCharging
    }.getOrNull()

    val batteryPercent = runCatching {
        val bm = ctx.getSystemService(Context.BATTERY_SERVICE) as BatteryManager
        bm.getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY).takeIf { it in 0..100 }
    }.getOrNull()

    val wifiConnected = runCatching {
        val cm = ctx.getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
        val caps = cm.getNetworkCapabilities(cm.activeNetwork)
        caps?.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) == true
    }.getOrNull()

    val bluetoothConnected = runCatching {
        val bm = ctx.getSystemService(Context.BLUETOOTH_SERVICE) as? BluetoothManager
        bm?.adapter?.isEnabled
    }.getOrNull()

    val screenOn = runCatching {
        (ctx.getSystemService(Context.POWER_SERVICE) as PowerManager).isInteractive
    }.getOrNull()

    return ConditionInputs(
        charging = charging,
        batteryPercent = batteryPercent,
        wifiConnected = wifiConnected,
        bluetoothConnected = bluetoothConnected,
        screenOn = screenOn,
    )
}

/** 读取真实设备状态并求值。 */
suspend fun evaluate(ctx: Context, conditions: List<Condition>): ConditionResult {
    val labelOf: (ConditionType) -> String = { t ->
        ctx.getString(
            when (t) {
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
    }
    val lctx = AppLocale.wrap(ctx)
    return evaluate(
        readInputs(lctx), conditions, labelOf, lctx.getString(R.string.core_condition_unmet),
        unreadableCharging = lctx.getString(R.string.core_unreadable_charging),
        unreadableBattery = lctx.getString(R.string.core_unreadable_battery),
    )
}
