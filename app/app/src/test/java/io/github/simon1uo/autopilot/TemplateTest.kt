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
        variables: Map<String, String> = emptyMap(),
    ) = Template.Vars(
        timeMillis = LocalDateTime.of(2026, 12, 7, 9, 5, 30).atZone(zone).toInstant().toEpochMilli(),
        batteryPercent = battery,
        charging = charging,
        taskName = taskName,
        zone = zone,
        variables = variables,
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
    fun rendersTaskVariable() {
        val v = vars(variables = mapOf("key" to "值"))
        assertEquals("值", Template.render("{var:key}", v))
        assertEquals("前值后", Template.render("前{var:key}后", v))
    }

    @Test
    fun missingVariableTokenIsKeptVerbatim() {
        val v = vars(variables = mapOf("other" to "x"))
        assertEquals("{var:key}", Template.render("{var:key}", v))
    }

    @Test
    fun variablePrefixIsCaseInsensitiveButKeyPreservesCase() {
        val v = vars(variables = mapOf("Key" to "大小写值"))
        assertEquals("大小写值", Template.render("{VAR:Key}", v))
        assertEquals("大小写值", Template.render("{Var:Key}", v))
        // key 大小写敏感：小写 key 不存在时原样保留
        assertEquals("{var:key}", Template.render("{var:key}", v))
    }

    @Test
    fun unknownTokensAreKeptVerbatim() {
        val v = vars()
        assertEquals("{unknown}", Template.render("{unknown}", v))
        assertEquals("前{foo}后", Template.render("前{foo}后", v))
        assertEquals("{}", Template.render("{}", v))
    }

    @Test
    fun localizedLabelsOverrideDefaultChinese() {
        val v = vars(charging = true).copy(
            labels = Template.Labels(
                weekdays = listOf("Mon", "Tue", "Wed", "Thu", "Fri", "Sat", "Sun"),
                charging = "Charging",
                notCharging = "Not charging",
                unknown = "Unknown",
            ),
        )
        assertEquals("Mon", Template.render("{weekday}", v))
        assertEquals("Charging", Template.render("{charging}", v))
        assertEquals("Unknown", Template.render("{charging}", v.copy(charging = null)))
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
