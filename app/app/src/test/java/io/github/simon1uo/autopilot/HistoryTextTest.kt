package io.github.simon1uo.autopilot

import io.github.simon1uo.autopilot.data.LegacyHistoryText
import io.github.simon1uo.autopilot.model.ActionType
import io.github.simon1uo.autopilot.model.HistoryEntry
import io.github.simon1uo.autopilot.model.HistoryText
import io.github.simon1uo.autopilot.model.StepLogEntry
import io.github.simon1uo.autopilot.model.StepStatus
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class HistoryTextTest {
    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }

    @Test
    fun structuredMessageAndDetailRoundTripThroughJson() {
        val entry = HistoryEntry(
            taskId = 1, taskName = "t", success = true,
            messageText = HistoryText("core_success", listOf("2")),
            steps = listOf(
                StepLogEntry(
                    0, ActionType.WAKE_SCREEN, "唤醒屏幕", "点亮屏幕", StepStatus.SUCCESS, 10, 1, "",
                    HistoryText("core_screen_already_on"),
                )
            ),
        )
        assertEquals(entry, json.decodeFromString<HistoryEntry>(json.encodeToString(entry)))
    }

    @Test
    fun legacyEntryWithoutStructuredTextStillDecodes() {
        val e = json.decodeFromString<HistoryEntry>("""{"taskId":1,"taskName":"t","success":true,"message":"ok"}""")
        assertNull(e.messageText)
        assertEquals("ok", e.message)
    }

    @Test
    fun legacyChineseSuccessMessageReconstructsToStructuredText() {
        assertEquals(HistoryText("core_success", listOf("2")), LegacyHistoryText.message("执行成功（2 步）"))
    }

    @Test
    fun legacyChineseFailureMessageReconstructsToStructuredText() {
        assertEquals(
            HistoryText("core_summary_fail", listOf("0", "1")),
            LegacyHistoryText.message("0 步失败，1 步受系统限制"),
        )
    }

    @Test
    fun legacyEnglishMessagesAlsoReconstruct() {
        assertEquals(HistoryText("core_success", listOf("1")), LegacyHistoryText.message("Success (1 steps)"))
        assertEquals(
            HistoryText("core_summary_fail", listOf("2", "1")),
            LegacyHistoryText.message("2 steps failed, 1 restricted by the system"),
        )
    }

    @Test
    fun legacyDetailReconstructsAndUnknownFallsBackToNull() {
        assertEquals(HistoryText("core_screen_already_on"), LegacyHistoryText.detail("屏幕已点亮"))
        assertNull(LegacyHistoryText.detail("some unknown text"))
    }
}
