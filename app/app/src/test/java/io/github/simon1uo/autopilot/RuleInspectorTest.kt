package io.github.simon1uo.autopilot

import io.github.simon1uo.autopilot.engine.RuleInspector
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class RuleInspectorTest {
    private val day = 24L * 60 * 60 * 1000

    @Test
    fun noNeedActionNeverNotifies() {
        assertFalse(RuleInspector.shouldNotify(0, 0L, 1_000L))
    }

    @Test
    fun firstTimeNotifiesWhenNeedAction() {
        assertTrue(RuleInspector.shouldNotify(2, 0L, 1_000L))
    }

    @Test
    fun withinIntervalDoesNotNotify() {
        val now = 10 * day
        assertFalse(RuleInspector.shouldNotify(1, now - (day - 1), now))
    }

    @Test
    fun afterIntervalNotifies() {
        val now = 10 * day
        assertTrue(RuleInspector.shouldNotify(1, now - day, now))
    }
}
