package io.github.simon1uo.autopilot.engine

import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.os.BatteryManager
import android.os.PowerManager
import android.bluetooth.BluetoothManager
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

/** 条件求值结果；未通过时给出中文失败原因。 */
data class ConditionResult(val passed: Boolean, val failedReason: String? = null)

/**
 * 纯函数求值：只评估 enabled 的条件，遇到第一个不满足即返回失败。
 * 全部满足或没有（启用的）条件时通过。
 */
fun evaluate(inputs: ConditionInputs, conditions: List<Condition>): ConditionResult {
    for (c in conditions) {
        if (!c.enabled) continue
        val ok: Boolean
        val reason: String
        when (c.type) {
            ConditionType.CHARGING -> {
                ok = inputs.charging == true
                reason = if (inputs.charging == null) "无法读取充电状态" else c.type.label()
            }
            ConditionType.BATTERY_ABOVE -> {
                val b = inputs.batteryPercent
                ok = b != null && b >= c.value
                reason = if (b == null) "无法读取电量" else "${c.type.label()} ${c.value}"
            }
            ConditionType.BATTERY_BELOW -> {
                val b = inputs.batteryPercent
                ok = b != null && b <= c.value
                reason = if (b == null) "无法读取电量" else "${c.type.label()} ${c.value}"
            }
            ConditionType.WIFI_CONNECTED -> {
                ok = inputs.wifiConnected == true
                reason = c.type.label()
            }
            ConditionType.WIFI_DISCONNECTED -> {
                ok = inputs.wifiConnected == false
                reason = c.type.label()
            }
            ConditionType.BLUETOOTH_CONNECTED -> {
                ok = inputs.bluetoothConnected == true
                reason = c.type.label()
            }
            ConditionType.SCREEN_ON -> {
                ok = inputs.screenOn == true
                reason = c.type.label()
            }
            ConditionType.SCREEN_OFF -> {
                ok = inputs.screenOn == false
                reason = c.type.label()
            }
        }
        if (!ok) return ConditionResult(passed = false, failedReason = "条件未满足：$reason")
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
suspend fun evaluate(ctx: Context, conditions: List<Condition>): ConditionResult =
    evaluate(readInputs(ctx), conditions)
