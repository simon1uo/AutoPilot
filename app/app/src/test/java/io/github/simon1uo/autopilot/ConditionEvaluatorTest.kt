package io.github.simon1uo.autopilot

import io.github.simon1uo.autopilot.engine.ConditionInputs
import io.github.simon1uo.autopilot.engine.evaluate
import io.github.simon1uo.autopilot.model.Condition
import io.github.simon1uo.autopilot.model.ConditionType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ConditionEvaluatorTest {

    private fun cond(type: ConditionType, value: Int = 0, enabled: Boolean = true) =
        Condition(type = type, enabled = enabled, value = value)

    // ---- CHARGING ----
    @Test
    fun chargingPassesWhenCharging() {
        assertTrue(evaluate(ConditionInputs(charging = true), listOf(cond(ConditionType.CHARGING))).passed)
    }

    @Test
    fun chargingFailsWhenNotCharging() {
        assertFalse(evaluate(ConditionInputs(charging = false), listOf(cond(ConditionType.CHARGING))).passed)
    }

    // ---- BATTERY_ABOVE ----
    @Test
    fun batteryAbovePassesAtBoundary() {
        val r = evaluate(ConditionInputs(batteryPercent = 50), listOf(cond(ConditionType.BATTERY_ABOVE, 50)))
        assertTrue(r.passed)
    }

    @Test
    fun batteryAboveFailsBelowBoundary() {
        val r = evaluate(ConditionInputs(batteryPercent = 49), listOf(cond(ConditionType.BATTERY_ABOVE, 50)))
        assertFalse(r.passed)
    }

    // ---- BATTERY_BELOW ----
    @Test
    fun batteryBelowPassesAtAndBelowBoundary() {
        assertTrue(evaluate(ConditionInputs(batteryPercent = 20), listOf(cond(ConditionType.BATTERY_BELOW, 20))).passed)
        assertTrue(evaluate(ConditionInputs(batteryPercent = 10), listOf(cond(ConditionType.BATTERY_BELOW, 20))).passed)
    }

    @Test
    fun batteryBelowFailsAboveBoundary() {
        assertFalse(evaluate(ConditionInputs(batteryPercent = 21), listOf(cond(ConditionType.BATTERY_BELOW, 20))).passed)
    }

    // ---- WiFi ----
    @Test
    fun wifiConnectedPassesOnlyWhenConnected() {
        assertTrue(evaluate(ConditionInputs(wifiConnected = true), listOf(cond(ConditionType.WIFI_CONNECTED))).passed)
        assertFalse(evaluate(ConditionInputs(wifiConnected = false), listOf(cond(ConditionType.WIFI_CONNECTED))).passed)
    }

    @Test
    fun wifiDisconnectedPassesOnlyWhenDisconnected() {
        assertTrue(evaluate(ConditionInputs(wifiConnected = false), listOf(cond(ConditionType.WIFI_DISCONNECTED))).passed)
        assertFalse(evaluate(ConditionInputs(wifiConnected = true), listOf(cond(ConditionType.WIFI_DISCONNECTED))).passed)
    }

    // ---- Bluetooth ----
    @Test
    fun bluetoothConnectedRespectsState() {
        assertTrue(evaluate(ConditionInputs(bluetoothConnected = true), listOf(cond(ConditionType.BLUETOOTH_CONNECTED))).passed)
        assertFalse(evaluate(ConditionInputs(bluetoothConnected = false), listOf(cond(ConditionType.BLUETOOTH_CONNECTED))).passed)
    }

    // ---- Screen ----
    @Test
    fun screenOnOffRespectState() {
        assertTrue(evaluate(ConditionInputs(screenOn = true), listOf(cond(ConditionType.SCREEN_ON))).passed)
        assertFalse(evaluate(ConditionInputs(screenOn = false), listOf(cond(ConditionType.SCREEN_ON))).passed)
        assertTrue(evaluate(ConditionInputs(screenOn = false), listOf(cond(ConditionType.SCREEN_OFF))).passed)
        assertFalse(evaluate(ConditionInputs(screenOn = true), listOf(cond(ConditionType.SCREEN_OFF))).passed)
    }

    // ---- enabled=false ignored ----
    @Test
    fun disabledConditionsAreIgnored() {
        val conditions = listOf(cond(ConditionType.CHARGING, enabled = false))
        val r = evaluate(ConditionInputs(charging = false), conditions)
        assertTrue(r.passed)
        assertNull(r.failedReason)
    }

    // ---- all satisfied ----
    @Test
    fun allConditionsSatisfiedPasses() {
        val conditions = listOf(
            cond(ConditionType.CHARGING),
            cond(ConditionType.BATTERY_ABOVE, 30),
            cond(ConditionType.WIFI_CONNECTED),
            cond(ConditionType.SCREEN_ON),
        )
        val inputs = ConditionInputs(charging = true, batteryPercent = 80, wifiConnected = true, screenOn = true)
        val r = evaluate(inputs, conditions)
        assertTrue(r.passed)
        assertNull(r.failedReason)
    }

    // ---- empty conditions ----
    @Test
    fun noConditionsPasses() {
        assertTrue(evaluate(ConditionInputs(), emptyList()).passed)
    }

    // ---- failure reason ----
    @Test
    fun failedReasonMentionsUnsatisfied() {
        val fail = evaluate(ConditionInputs(batteryPercent = 50), listOf(cond(ConditionType.BATTERY_BELOW, 20)))
        assertFalse(fail.passed)
        assertTrue(fail.failedReason!!.contains("条件未满足"))
    }

    // ---- structured failure info (for localized history) ----
    @Test
    fun failureCarriesStructuredConditionInfo() {
        val fail = evaluate(ConditionInputs(batteryPercent = 50), listOf(cond(ConditionType.BATTERY_BELOW, 20)))
        assertEquals(ConditionType.BATTERY_BELOW, fail.failedType)
        assertEquals(20, fail.failedValue)
        assertFalse(fail.failedUnreadable)
    }

    @Test
    fun unreadableStateIsMarkedStructured() {
        val fail = evaluate(ConditionInputs(charging = null), listOf(cond(ConditionType.CHARGING)))
        assertFalse(fail.passed)
        assertEquals(ConditionType.CHARGING, fail.failedType)
        assertTrue(fail.failedUnreadable)
    }
}
