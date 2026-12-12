package io.github.simon1uo.autopilot

import io.github.simon1uo.autopilot.engine.Template
import org.junit.Assert.assertEquals
import org.junit.Test
import java.time.LocalDateTime
import java.time.ZoneId

class TemplateTest {
    private val zone = ZoneId.of("Asia/Shanghai")

    private fun vars(
        battery: Int? = 66,
        charging: Boolean? = true,
        taskName: String = "晨间任务",
    ) = Template.Vars(
        timeMillis = LocalDateTime.of(2026, 12, 7, 9, 5, 30).atZone(zone).toInstant().toEpochMilli(),
        batteryPercent = battery,
        charging = charging,
        taskName = taskName,
        zone = zone,
    )

    @Test
    fun rendersTimeDateAndWeekday() {
        val v = vars()
        assertEquals("09:05", Template.render("{time}", v))
        assertEquals("2026-12-07", Template.render("{date}", v))
        assertEquals("周一", Template.render("{weekday}", v))
    }

    @Test
    fun rendersBatteryAndChargingWithNullFallback() {
        assertEquals("66%", Template.render("{battery}", vars(battery = 66)))
        assertEquals("?", Template.render("{battery}", vars(battery = null)))
        assertEquals("充电中", Template.render("{charging}", vars(charging = true)))
        assertEquals("未充电", Template.render("{charging}", vars(charging = false)))
        assertEquals("未知", Template.render("{charging}", vars(charging = null)))
    }

    @Test
    fun rendersTaskName() {
        assertEquals("晨间任务", Template.render("{task}", vars(taskName = "晨间任务")))
    }

    @Test
    fun tokensAreCaseInsensitive() {
        val v = vars()
        assertEquals("09:05", Template.render("{TIME}", v))
        assertEquals("2026-12-07", Template.render("{Date}", v))
        assertEquals("周一", Template.render("{WeekDay}", v))
        assertEquals("66%", Template.render("{BATTERY}", v))
        assertEquals("晨间任务", Template.render("{TaSk}", v))
    }

    @Test
    fun unknownTokensAreKeptVerbatim() {
        val v = vars()
        assertEquals("{unknown}", Template.render("{unknown}", v))
        assertEquals("前{foo}后", Template.render("前{foo}后", v))
        assertEquals("{}", Template.render("{}", v))
    }

    @Test
    fun emptyStringStaysEmpty() {
        assertEquals("", Template.render("", vars()))
    }

    @Test
    fun replacesMultipleTokensInOneString() {
        val v = vars()
        assertEquals(
            "2026-12-07 09:05 周一 电量66% 充电中 任务晨间任务",
            Template.render("{date} {time} {weekday} 电量{battery} {charging} 任务{task}", v),
        )
    }
}
