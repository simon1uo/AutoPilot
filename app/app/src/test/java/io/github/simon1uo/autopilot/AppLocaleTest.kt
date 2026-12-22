package io.github.simon1uo.autopilot

import io.github.simon1uo.autopilot.data.AppLocale
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.util.Locale

class AppLocaleTest {
    @Test
    fun mapsSupportedModesToLocales() {
        assertEquals(Locale.SIMPLIFIED_CHINESE, AppLocale.localeFor(AppLocale.ZH))
        assertEquals(Locale.ENGLISH, AppLocale.localeFor(AppLocale.EN))
        assertNull(AppLocale.localeFor(AppLocale.SYSTEM))
        assertNull(AppLocale.localeFor("unknown"))
    }

    @Test
    fun allModesContainThreeOptions() {
        assertEquals(listOf(AppLocale.SYSTEM, AppLocale.ZH, AppLocale.EN), AppLocale.all)
    }
}
