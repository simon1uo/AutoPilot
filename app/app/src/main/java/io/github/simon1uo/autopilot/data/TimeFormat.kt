package io.github.simon1uo.autopilot.data

import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

/** Locale 感知的日期格式化基础工具。 */
object TimeFormat {
    fun format(
        epochMillis: Long,
        pattern: String,
        locale: Locale = Locale.getDefault(),
        zone: ZoneId = ZoneId.systemDefault(),
    ): String = DateTimeFormatter.ofPattern(pattern, locale)
        .withZone(zone)
        .format(Instant.ofEpochMilli(epochMillis))
}
