package io.github.simon1uo.autopilot.model

import kotlinx.serialization.Serializable

/** 条件类型：进入任务执行前需逐项满足。 */
@Serializable
enum class ConditionType {
    CHARGING, BATTERY_ABOVE, BATTERY_BELOW,
    WIFI_CONNECTED, WIFI_DISCONNECTED,
    BLUETOOTH_CONNECTED, SCREEN_ON, SCREEN_OFF,
}

/** 单个前置条件；value 用于电量阈值等（0..100）。 */
@Serializable
data class Condition(
    val type: ConditionType,
    val enabled: Boolean = true,
    val value: Int = 0,
)

/** 条件类型的中文标签，用于界面与失败原因文案。 */
fun ConditionType.label(): String = when (this) {
    ConditionType.CHARGING -> "充电中"
    ConditionType.BATTERY_ABOVE -> "电量高于"
    ConditionType.BATTERY_BELOW -> "电量低于"
    ConditionType.WIFI_CONNECTED -> "WiFi 已连接"
    ConditionType.WIFI_DISCONNECTED -> "WiFi 未连接"
    ConditionType.BLUETOOTH_CONNECTED -> "蓝牙已连接"
    ConditionType.SCREEN_ON -> "屏幕点亮"
    ConditionType.SCREEN_OFF -> "屏幕熄灭"
}
