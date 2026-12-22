package io.github.simon1uo.autopilot.data

import io.github.simon1uo.autopilot.model.HistoryText

/**
 * 旧版历史记录里存的是记录当时语言渲染好的文本（没有结构化字段）。
 * 这里按已知文案形状把它最佳努力还原成 HistoryText，让旧记录也能跟随当前语言。
 * 还原不了时返回 null，调用方回退显示原文。
 */
object LegacyHistoryText {
    private val successZh = Regex("^执行成功（(\\d+) 步）$")
    private val failZh = Regex("^(\\d+) 步失败，(\\d+) 步受系统限制$")
    private val successEn = Regex("^Success \\((\\d+) steps\\)$")
    private val failEn = Regex("^(\\d+) steps failed, (\\d+) restricted by the system$")

    private val details: Map<String, HistoryText> = mapOf(
        "屏幕已点亮" to HistoryText("core_screen_already_on"),
        "Screen already on" to HistoryText("core_screen_already_on"),
        "启动请求已提交给系统" to HistoryText("core_wake_launch_submitted"),
        "Launch request submitted to the system" to HistoryText("core_wake_launch_submitted"),
        "唤醒跳板未进入前台，系统可能限制了后台启动" to HistoryText("core_wake_not_foreground_overlay"),
        "唤醒跳板未进入前台，缺少悬浮窗权限或系统限制了后台启动" to HistoryText("core_wake_not_foreground"),
        "系统已关闭应用通知" to HistoryText("core_notifications_disabled"),
        "此步骤已停用" to HistoryText("core_step_disabled"),
        "前一步执行失败，任务已中止" to HistoryText("core_aborted_previous_step"),
    )

    fun message(text: String): HistoryText? {
        if (text.isBlank()) return null
        successZh.find(text)?.let { return HistoryText("core_success", listOf(it.groupValues[1])) }
        failZh.find(text)?.let { return HistoryText("core_summary_fail", listOf(it.groupValues[1], it.groupValues[2])) }
        successEn.find(text)?.let { return HistoryText("core_success", listOf(it.groupValues[1])) }
        failEn.find(text)?.let { return HistoryText("core_summary_fail", listOf(it.groupValues[1], it.groupValues[2])) }
        return details[text]
    }

    fun detail(text: String): HistoryText? = details[text]
}
