package io.github.simon1uo.autopilot.engine

import android.content.Context
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.time.LocalDate

/**
 * 中国法定节假日 / 调休日历。
 *
 * 数据来源：https://github.com/NateScarlet/holiday-cn （MIT），按年打包进 assets/holidays_cn/{year}.json。
 * 判定规则：命中覆盖数据则用覆盖值；否则默认周一~周五上班、周六日休息。
 * 覆盖数据里 isOffDay=true 表示法定节假日（不上班），isOffDay=false 表示调休上班（上班）。
 */
object HolidayCalendar {
    @Serializable private data class HolidayFile(val year: Int = 0, val days: List<HolidayDay> = emptyList())
    @Serializable private data class HolidayDay(val name: String = "", val date: String = "", val isOffDay: Boolean = false)

    private val json = Json { ignoreUnknownKeys = true }

    @Volatile private var loaded = false
    @Volatile private var override: Map<LocalDate, Boolean> = emptyMap()
    @Volatile private var coveredYears: Set<Int> = emptySet()

    /** 应用启动时调用，从 assets 预加载（幂等）。 */
    fun ensureLoaded(ctx: Context) {
        if (loaded) return
        synchronized(this) {
            if (loaded) return
            val map = HashMap<LocalDate, Boolean>()
            for (year in 2025..2027) {
                try {
                    ctx.assets.open("holidays_cn/$year.json").use { input ->
                        val file = json.decodeFromString(HolidayFile.serializer(), input.bufferedReader().readText())
                        for (d in file.days) {
                            val date = runCatching { LocalDate.parse(d.date) }.getOrNull() ?: continue
                            map[date] = !d.isOffDay // 节假日(isOffDay=true) -> 不上班(false)；调休上班 -> true
                        }
                    }
                } catch (_: Exception) {
                    // 某年文件缺失则跳过，最后由 fallback 兜底
                }
            }
            override = map
            coveredYears = map.keys.map { it.year }.toSet()
            loaded = true
        }
    }

    /** 指定日期是否上班：覆盖优先，否则周一~周五。 */
    fun isWorkday(date: LocalDate): Boolean =
        override[date] ?: (date.dayOfWeek.value in 1..5)

    /** 数据是否覆盖到指定年份。 */
    fun coversYear(year: Int): Boolean = year in coveredYears

    /** 覆盖年份的中文范围，如「2025–2027」；未加载时给默认文案。 */
    fun coverageText(): String {
        val years = coveredYears
        if (years.isEmpty()) return "2025–2027"
        val min = years.min(); val max = years.max()
        return if (min == max) "$min" else "$min–$max"
    }

    /** 供单元测试注入假数据。 */
    fun install(overrideMap: Map<LocalDate, Boolean>) {
        override = overrideMap
        coveredYears = overrideMap.keys.map { it.year }.toSet()
        loaded = true
    }

    /** 供单元测试清理。 */
    fun resetForTest() {
        loaded = false
        override = emptyMap()
        coveredYears = emptySet()
    }
}
