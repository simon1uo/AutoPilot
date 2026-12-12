package io.github.simon1uo.autopilot

import io.github.simon1uo.autopilot.data.TimeFormat
import org.junit.Assert.assertEquals
import org.junit.Test
import java.time.ZoneId
import java.util.Locale

class TimeFormatTest {
    private val epoch = 1_700_000_000_000L
    private val zone = ZoneId.of("Asia/Shanghai")

    @Test
    fun formatDate_withUsLocale() {
        assertEquals("2023-11-15", TimeFormat.format(epoch, "yyyy-MM-dd", Locale.US, zone))
    }

    @Test
    fun formatTime_withUsLocale() {
        assertEquals("06:13", TimeFormat.format(epoch, "HH:mm", Locale.US, zone))
    }

    @Test
    fun formatWeekday_withChinaLocale() {
        assertEquals("星期三", TimeFormat.format(epoch, "EEEE", Locale.CHINA, zone))
    }
}
