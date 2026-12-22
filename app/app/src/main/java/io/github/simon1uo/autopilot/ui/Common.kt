package io.github.simon1uo.autopilot.ui

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import io.github.simon1uo.autopilot.model.HistoryEntry
import io.github.simon1uo.autopilot.model.StepStatus
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import io.github.simon1uo.autopilot.ui.theme.*

/** 极简区块标题 */
@Composable
fun SectionLabel(text: String, modifier: Modifier = Modifier) {
    Text(
        text = text.uppercase(),
        style = MaterialTheme.typography.labelSmall,
        color = LocalAutoColors.current.textTertiary,
        fontWeight = FontWeight.SemiBold,
        letterSpacing = androidx.compose.ui.unit.TextUnit.Unspecified,
        modifier = modifier.padding(horizontal = 4.dp, vertical = 8.dp),
    )
}

/** 细线分割 */
@Composable
fun Hairline(modifier: Modifier = Modifier) {
    Box(modifier.fillMaxWidth().height(1.dp).background(LocalAutoColors.current.hairline))
}

/** 荧光绿圆角主按钮 */
@Composable
fun NeonButton(text: String, onClick: () -> Unit, modifier: Modifier = Modifier, enabled: Boolean = true) {
    Button(
        onClick = onClick,
        enabled = enabled,
        modifier = modifier.height(52.dp),
        shape = RoundedCornerShape(16.dp),
        colors = ButtonDefaults.buttonColors(
            containerColor = LocalAutoColors.current.accent,
            contentColor = LocalAutoColors.current.onAccent,
            disabledContainerColor = LocalAutoColors.current.cardHigh,
            disabledContentColor = LocalAutoColors.current.textTertiary,
        ),
    ) {
        Text(text, fontWeight = FontWeight.Bold, style = MaterialTheme.typography.titleSmall)
    }
}

/** 小圆角标签 */
@Composable
fun Pill(
    text: String,
    modifier: Modifier = Modifier,
    bg: androidx.compose.ui.graphics.Color? = null,
    fg: androidx.compose.ui.graphics.Color? = null,
) {
    val c = LocalAutoColors.current
    Box(
        modifier.clip(RoundedCornerShape(50)).background(bg ?: c.cardHigh).padding(horizontal = 10.dp, vertical = 4.dp),
        contentAlignment = Alignment.Center,
    ) {
        // 允许换行但禁止被压成一字一行：父布局已保证标签独占一行宽度
        Text(
            text,
            style = MaterialTheme.typography.labelSmall,
            color = fg ?: c.textSecondary,
            maxLines = 2,
            softWrap = true,
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun Segments(labels: List<String>, selected: Int, onSelect: (Int) -> Unit) {
    val c = LocalAutoColors.current
    SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
        labels.forEachIndexed { index, label ->
            SegmentedButton(
                selected = selected == index,
                onClick = { onSelect(index) },
                shape = SegmentedButtonDefaults.itemShape(index, labels.size),
                colors = SegmentedButtonDefaults.colors(
                    activeContainerColor = c.accent, activeContentColor = c.onAccent,
                    activeBorderColor = c.accent, inactiveContainerColor = c.bg,
                    inactiveContentColor = c.textPrimary, inactiveBorderColor = c.hairline,
                ),
                icon = {},
            ) {
                // 单行：英文标签较长时不允许换行撑高分段控件
                Text(label, style = MaterialTheme.typography.labelMedium, maxLines = 1, softWrap = false)
            }
        }
    }
}

internal fun HistoryEntry.resultStatus(): StepStatus = when {
    steps.any { it.status == StepStatus.FAILED } -> StepStatus.FAILED
    steps.any { it.status == StepStatus.RESTRICTED } || warningCount > 0 -> StepStatus.RESTRICTED
    success -> StepStatus.SUCCESS
    else -> StepStatus.FAILED
}

@Composable
internal fun statusColor(status: StepStatus): Color {
    val colors = LocalAutoColors.current
    return when (status) {
        StepStatus.SUCCESS -> colors.accent
        StepStatus.RESTRICTED -> if (colors.isDark) Color(0xFFFFC470) else Color(0xFF875000)
        StepStatus.FAILED -> colors.danger
        StepStatus.SKIPPED -> colors.textSecondary
    }
}

internal fun formatTimestamp(timestamp: Long, pattern: String = "MM-dd HH:mm:ss") =
    SimpleDateFormat(pattern, Locale.getDefault()).format(Date(timestamp))

internal fun copyText(ctx: Context, label: String, text: String) {
    ctx.getSystemService(ClipboardManager::class.java).setPrimaryClip(ClipData.newPlainText(label, text))
}
