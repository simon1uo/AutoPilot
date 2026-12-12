package io.github.simon1uo.autopilot.ui

import android.content.Context
import android.content.Intent
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.simon1uo.autopilot.BuildConfig
import io.github.simon1uo.autopilot.data.AppLogger
import io.github.simon1uo.autopilot.data.HistoryStats
import io.github.simon1uo.autopilot.engine.Permissions
import io.github.simon1uo.autopilot.model.HistoryEntry
import io.github.simon1uo.autopilot.model.StepStatus
import io.github.simon1uo.autopilot.ui.theme.LocalAutoColors
import java.text.SimpleDateFormat
import java.util.Locale
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Suppress("ProduceStateDoesNotAssignValue")
@Composable
fun HistoryScreen(vm: TaskViewModel, initialFilterTaskId: Long?, filterRequest: Int, onClearTaskFilter: () -> Unit) {
    val ctx = LocalContext.current
    val colors = LocalAutoColors.current
    val entries by vm.history.collectAsStateWithLifecycle()
    var lastRequest by rememberSaveable { mutableIntStateOf(0) }
    var pane by rememberSaveable { mutableIntStateOf(0) }
    var resultFilter by rememberSaveable { mutableIntStateOf(0) }
    var logFilter by rememberSaveable { mutableIntStateOf(0) }
    var query by rememberSaveable { mutableStateOf("") }
    var expanded by rememberSaveable { mutableStateOf<String?>(null) }
    var clear by remember { mutableStateOf(false) }
    var export by remember { mutableStateOf(false) }
    var logRevision by remember { mutableIntStateOf(0) }
    val scope = rememberCoroutineScope()
    val logger = remember(ctx) { AppLogger(ctx) }
    val csvLauncher = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("text/csv")) { uri ->
        if (uri != null) {
            scope.launch {
                try {
                    val csv = HistoryStats.toCsv(entries)
                    withContext(Dispatchers.IO) {
                        ctx.contentResolver.openOutputStream(uri)?.use { out ->
                            out.write(csv.toByteArray(Charsets.UTF_8))
                        } ?: error("无法写入所选文件")
                    }
                    vm.message("已导出执行记录 CSV")
                } catch (e: Exception) {
                    if (e is kotlinx.coroutines.CancellationException) throw e
                    vm.message("导出 CSV 失败：${e.localizedMessage ?: "无法写入"}")
                }
            }
        }
    }
    val recordsState = androidx.compose.foundation.lazy.rememberLazyListState()
    val logsState = androidx.compose.foundation.lazy.rememberLazyListState()
    val logLines by produceState<List<String>?>(null, pane, logRevision) {
        if (pane == 1) {
            value = withContext(Dispatchers.IO) {
                runCatching { logger.recentLines(300) }.getOrElse { listOf("读取诊断日志失败") }
            }
        }
    }

    LaunchedEffect(filterRequest) {
        if (initialFilterTaskId != null && filterRequest != lastRequest) {
            pane = 0
            query = ""
            resultFilter = 0
            recordsState.scrollToItem(0)
        }
        lastRequest = filterRequest
    }

    Column(Modifier.fillMaxSize().background(colors.bg).imePadding()) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically) {
            Text("日志", Modifier.weight(1f), style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
            if (pane == 0 && entries.isNotEmpty()) {
                TextButton(onClick = { csvLauncher.launch(csvFileName()) }) { Text("导出 CSV") }
                TextButton(onClick = { clear = true }) { Text("清空记录", color = colors.danger) }
            }
            if (pane == 1) {
                IconButton(onClick = { logRevision++ }) { Icon(Icons.Outlined.Refresh, "刷新诊断日志") }
            }
        }
        Column(Modifier.fillMaxWidth().padding(horizontal = 20.dp)) {
            Segments(listOf("执行记录", "诊断日志"), pane) { pane = it }
            if (pane == 0) {
                Spacer(Modifier.height(8.dp))
                CompactSearchField(query, { query = it }, Modifier.fillMaxWidth(), placeholder = "搜索执行记录")
                Segments(listOf("全部", "成功", "受限与失败"), resultFilter) { resultFilter = it }
                if (initialFilterTaskId != null) {
                    TextButton(onClick = onClearTaskFilter) {
                        Text("当前任务 · 清除筛选")
                    }
                }
            } else {
                Segments(listOf("全部", "警告与错误", "仅错误"), logFilter) { logFilter = it }
                TextButton(onClick = { export = true }) { Text("导出诊断报告") }
            }
        }

        if (pane == 0) {
            val filtered = entries.filter { entry ->
                val matchesTask = initialFilterTaskId == null || entry.taskId == initialFilterTaskId
                val matchesQuery = entry.taskName.contains(query.trim(), true) || entry.message.contains(query.trim(), true)
                val matchesResult = when (resultFilter) {
                    1 -> entry.success
                    2 -> !entry.success
                    else -> true
                }
                matchesTask && matchesQuery && matchesResult
            }
            HistoryStatsSummary(
                HistoryStats.summarize(entries),
                Modifier.fillMaxWidth().padding(horizontal = 16.dp).padding(top = 8.dp),
            )
            if (filtered.isEmpty()) LogEmptyState(if (entries.isEmpty()) "执行任务后，结果会显示在这里" else "没有匹配的执行记录")
            else LazyColumn(
                Modifier.weight(1f).fillMaxWidth(), state = recordsState, contentPadding = PaddingValues(16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                items(filtered.size) { index ->
                    val entry = filtered[index]
                    val key = "${entry.id}:${entry.taskId}:${entry.startedAt}:$index"
                    HistoryCard(entry, expanded == key, { expanded = if (expanded == key) null else key }) {
                        copyText(ctx, "AutoPilot 执行报告", entry.report())
                        vm.message("已复制执行报告")
                    }
                }
            }
        } else {
            val filtered = logLines.orEmpty().filter { line ->
                val level = line.substringAfter(' ', "").substringBefore(' ')
                when (logFilter) {
                    1 -> level == "WARN" || level == "ERROR"
                    2 -> level == "ERROR"
                    else -> true
                }
            }
            when {
                logLines == null -> LinearProgressIndicator(Modifier.fillMaxWidth())
                filtered.isEmpty() -> LogEmptyState("没有匹配的诊断日志")
                else -> SelectionContainer {
                    LazyColumn(
                        Modifier.fillMaxSize(), state = logsState, contentPadding = PaddingValues(16.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        items(filtered) { line ->
                            Text(line, color = when (line.substringAfter(' ', "").substringBefore(' ')) {
                                "WARN" -> statusColor(StepStatus.RESTRICTED)
                                "ERROR" -> colors.danger
                                else -> colors.textSecondary
                            }, style = MaterialTheme.typography.bodySmall, fontFamily = FontFamily.Monospace)
                        }
                    }
                }
            }
        }
    }

    if (clear) AlertDialog(
        onDismissRequest = { clear = false },
        title = { Text("清空全部执行记录？") },
        text = { Text("清空后无法恢复。") },
        confirmButton = { TextButton(onClick = { clear = false; vm.clearHistory() }) { Text("清空", color = colors.danger) } },
        dismissButton = { TextButton(onClick = { clear = false }) { Text("取消") } },
    )
    if (export) AlertDialog(
        onDismissRequest = { export = false },
        title = { Text("导出诊断报告") },
        text = { Text("报告包含当前权限、设备状态和应用保存的诊断日志。") },
        confirmButton = {
            TextButton(onClick = { export = false; scope.launch { exportDiagnostics(ctx, vm, share = true) } }) { Text("分享") }
        },
        dismissButton = {
            TextButton(onClick = { export = false; scope.launch { exportDiagnostics(ctx, vm, share = false) } }) { Text("复制") }
        },
    )
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun HistoryStatsSummary(stats: HistoryStats.Stats, modifier: Modifier = Modifier) {
    val c = LocalAutoColors.current
    Column(
        modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(c.card).padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(20.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            StatValue("总数", stats.total.toString(), c.textPrimary)
            StatValue("成功", stats.success.toString(), statusColor(StepStatus.SUCCESS))
            StatValue("受限", stats.restricted.toString(), statusColor(StepStatus.RESTRICTED))
            StatValue("失败", stats.failed.toString(), c.danger)
            StatValue("成功率", formatPercent(stats.successRate), c.textPrimary)
            StatValue("平均漂移", stats.avgDriftMs?.let { "$it ms" } ?: "-", c.textSecondary)
        }
    }
}

@Composable
private fun StatValue(label: String, value: String, valueColor: Color) {
    val c = LocalAutoColors.current
    Column {
        Text(label, color = c.textSecondary, style = MaterialTheme.typography.labelSmall)
        Text(value, color = valueColor, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
    }
}

private fun formatPercent(rate: Double): String = String.format(Locale.US, "%.1f%%", rate * 100)

private fun csvFileName(): String =
    "autopilot-history-${SimpleDateFormat("yyyyMMdd", Locale.US).format(System.currentTimeMillis())}.csv"

@Composable
private fun LogEmptyState(text: String) {
    Box(Modifier.fillMaxWidth().padding(28.dp), contentAlignment = Alignment.Center) {
        Text(text, color = LocalAutoColors.current.textSecondary, style = MaterialTheme.typography.bodyMedium)
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun HistoryCard(entry: HistoryEntry, expanded: Boolean, toggle: () -> Unit, copy: () -> Unit) {
    val c = LocalAutoColors.current
    val result = entry.resultStatus()
    Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(c.card).padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(entry.taskName, Modifier.weight(1f), color = c.textPrimary, fontWeight = FontWeight.SemiBold)
            Pill(result.displayName(), fg = statusColor(result))
        }
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Pill(entry.sourceLabel())
            Text(formatTimestamp(entry.startedAt), color = c.textSecondary, style = MaterialTheme.typography.bodySmall)
            Text("${entry.durationMs} ms", color = c.textSecondary, style = MaterialTheme.typography.bodySmall)
            entry.driftMs?.let { Text("漂移 ${if (it > 0) "+" else ""}$it ms", color = c.textSecondary,
                style = MaterialTheme.typography.bodySmall) }
        }
        if (entry.message.isNotBlank()) Text(entry.message, color = c.textSecondary, style = MaterialTheme.typography.bodySmall)
        TextButton(onClick = toggle) { Text(if (expanded) "收起明细" else "查看明细") }
        if (expanded) {
            Hairline()
            entry.environment?.let {
                SectionLabel("环境快照")
                Text(entry.environmentLines().joinToString("\n"), color = c.textSecondary, style = MaterialTheme.typography.bodySmall)
            }
            SectionLabel("步骤时间线")
            entry.steps.forEach { step ->
                Row(Modifier.fillMaxWidth().padding(vertical = 3.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text((step.index + 1).toString().padStart(2, '0'),
                        color = c.textSecondary, style = MaterialTheme.typography.labelMedium)
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text(step.summary, color = c.textPrimary, style = MaterialTheme.typography.bodyMedium)
                        Text("${step.status.displayName()} · ${step.durationMs} ms · 重试 ${(step.attempts - 1).coerceAtLeast(0)} 次",
                            color = statusColor(step.status), style = MaterialTheme.typography.bodySmall)
                        if (step.detail.isNotBlank()) Text(step.detail, color = c.textSecondary, style = MaterialTheme.typography.bodySmall)
                    }
                }
            }
            if (entry.steps.isEmpty()) entry.stepLog.forEach { Text(it, color = c.textSecondary) }
            if (entry.steps.isEmpty() && entry.stepLog.isEmpty()) Text("无步骤明细", color = c.textSecondary)
            TextButton(onClick = copy) { Text("复制此条报告") }
        }
    }
}

private fun HistoryEntry.sourceLabel() = when (triggerSource) {
    "SCHEDULED" -> "定时"
    "HTTP_API" -> "HTTP"
    "ADB_CONTROL" -> "ADB"
    else -> "手动"
}

private fun HistoryEntry.environmentLines(): List<String> = environment?.let { env ->
    listOf(
        "屏幕 ${if (env.screenOnBefore) "亮" else "灭"} → ${if (env.screenOnAfter) "亮" else "灭"} · " +
            if (env.deviceLocked) "强锁屏" else if (env.keyguardLocked) "滑动锁屏" else "未锁屏",
        "电量 ${env.batteryPercent?.let { "$it%" } ?: "未知"} · ${if (env.isCharging) "充电中" else "未充电"} · Doze ${if (env.isDozeMode) "开启" else "关闭"}",
        "精确闹钟 ${permissionText(env.canScheduleExact)} · 电池白名单 ${permissionText(env.ignoringBatteryOpt)} · 悬浮窗 ${permissionText(env.canDrawOverlays)}",
    )
}.orEmpty()

private fun HistoryEntry.report(): String = buildString {
    appendLine("AutoPilot · $taskName")
    appendLine("${formatTimestamp(startedAt)} · ${sourceLabel()} · ${resultStatus().displayName()} · $durationMs ms")
    scheduledAt?.let { appendLine("计划触发 ${formatTimestamp(it)}") }
    driftMs?.let { appendLine("调度漂移 $it ms") }
    if (message.isNotBlank()) appendLine(message)
    environmentLines().forEach { appendLine(it) }
    if (steps.isEmpty()) stepLog.forEach { appendLine(it) }
    else steps.forEach {
        appendLine("${it.index + 1}. ${it.summary} · ${it.status.displayName()} · ${it.durationMs} ms · 尝试 ${it.attempts} 次")
        if (it.detail.isNotBlank()) appendLine(it.detail)
    }
}

private fun permissionText(granted: Boolean) = if (granted) "已授权" else "未授权"

internal suspend fun exportDiagnostics(ctx: Context, vm: TaskViewModel, share: Boolean) {
    val state = Permissions.readUnattendedReadiness(ctx)
    try {
        val report = withContext(Dispatchers.IO) {
            buildString {
                appendLine("AutoPilot ${BuildConfig.VERSION_NAME} · 诊断报告")
                appendLine("${Build.MANUFACTURER} ${Build.MODEL} · Android ${Build.VERSION.RELEASE}")
                appendLine(formatTimestamp(System.currentTimeMillis()))
                appendLine("精确闹钟 ${permissionText(state.canScheduleExact)} · 电池白名单 ${permissionText(state.ignoringBatteryOpt)}")
                appendLine("悬浮窗 ${permissionText(state.canDrawOverlays)} · 通知 ${permissionText(state.canPostNotifications)}")
                appendLine("强锁屏 ${state.isDeviceLocked} · 锁屏 ${state.isKeyguardLocked} · Doze ${state.isDozeMode}")
                appendLine()
                append(AppLogger(ctx).exportDiagnosticReport())
            }
        }
        if (share || report.length > 200_000) {
            val name = if (share) "autopilot-diagnostics-share.txt" else "autopilot-diagnostics-copy.txt"
            val file = withContext(Dispatchers.IO) {
                val directory = java.io.File(ctx.cacheDir, "diagnostics").apply { mkdirs() }
                java.io.File(directory, name).apply { writeText(report) }
            }
            val uri = androidx.core.content.FileProvider.getUriForFile(ctx, "${ctx.packageName}.fileprovider", file)
            val clip = android.content.ClipData.newUri(ctx.contentResolver, "AutoPilot 诊断报告", uri)
            if (share) {
                val intent = Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_STREAM, uri)
                    .apply { clipData = clip; addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION) }
                ctx.startActivity(Intent.createChooser(intent, "分享诊断报告"))
            } else {
                ctx.getSystemService(android.content.ClipboardManager::class.java).setPrimaryClip(clip)
                vm.message("完整报告已作为文本文件复制")
            }
        } else {
            copyText(ctx, "AutoPilot 诊断报告", report)
            vm.message("已复制诊断报告")
        }
    } catch (e: Exception) {
        if (e is kotlinx.coroutines.CancellationException) throw e
        vm.message("导出诊断报告失败：${e.localizedMessage ?: "请重试"}")
    }
}
