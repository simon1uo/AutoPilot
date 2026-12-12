package io.github.simon1uo.autopilot.model

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/** 任务触发方式：定时 / 事件。 */
@Serializable
enum class TriggerType(val label: String) {
    @SerialName("time") TIME("时间触发"),
    @SerialName("event") EVENT("事件触发"),
}

/** 系统事件类型（用于事件触发任务）。 */
@Serializable
enum class EventType(val label: String) {
    @SerialName("boot") BOOT("开机完成"),
    @SerialName("power_connected") POWER_CONNECTED("接通电源"),
    @SerialName("power_disconnected") POWER_DISCONNECTED("断开电源"),
    @SerialName("battery_level") BATTERY_LEVEL("电量阈值"),
    @SerialName("wifi_connected") WIFI_CONNECTED("WiFi 连接"),
    @SerialName("wifi_disconnected") WIFI_DISCONNECTED("WiFi 断开"),
    @SerialName("screen_on") SCREEN_ON("屏幕点亮"),
    @SerialName("screen_off") SCREEN_OFF("屏幕熄灭"),
}
