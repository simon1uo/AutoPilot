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
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.simon1uo.autopilot.BuildConfig
import io.github.simon1uo.autopilot.R
import io.github.simon1uo.autopilot.data.AppLogger
import io.github.simon1uo.autopilot.data.HistoryStats
import io.github.simon1uo.autopilot.data.displayDetail
import io.github.simon1uo.autopilot.data.displayMessage
import io.github.simon1uo.autopilot.engine.Permissions
import io.github.simon1uo.autopilot.engine.localizedActionLabel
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
    val logReadFailed = stringResource(R.string.hs_read_log_failed)
    val csvLauncher = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("text/csv")) { uri ->
        if (uri != null) {
            scope.launch {
                try {
                    val csv = HistoryStats.toCsv(entries) { it.displayMessage(ctx) }
                    withContext(Dispatchers.IO) {
                        ctx.contentResolver.openOutputStream(uri)?.use { out ->
                            out.write(csv.toByteArray(Charsets.UTF_8))
                        } ?: error(ctx.getString(R.string.hs_error_write_file))
                    }
                    vm.message(ctx.getString(R.string.hs_export_csv_success))
                } catch (e: Exception) {
                    if (e is kotlinx.coroutines.CancellationException) throw e
                    vm.message(ctx.getString(R.string.hs_export_csv_failed, e.localizedMessage ?: ctx.getString(R.string.hs_write_failed)))
                }
            }
        }
    }
    val recordsState = androidx.compose.foundation.lazy.rememberLazyListState()
    val logsState = androidx.compose.foundation.lazy.rememberLazyListState()
    val logLines by produceState<List<String>?>(null, pane, logRevision) {
        if (pane == 1) {
            value = withContext(Dispatchers.IO) {
                runCatching { logger.recentLines(300) }.getOrElse { listOf(logReadFailed) }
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
            Text(stringResource(R.string.hs_page_title), Modifier.weight(1f), style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
            if (pane == 0 && entries.isNotEmpty()) {
                TextButton(onClick = { csvLauncher.launch(csvFileName()) }) { Text(stringResource(R.string.hs_export_csv)) }
                TextButton(onClick = { clear = true }) { Text(stringResource(R.string.hs_clear_records), color = colors.danger) }
            }
            if (pane == 1) {
                IconButton(onClick = { logRevision++ }) { Icon(Icons.Outlined.Refresh, stringResource(R.string.hs_refresh_logs_cd)) }
            }
        }
        Column(Modifier.fillMaxWidth().padding(horizontal = 20.dp)) {
            Segments(listOf(stringResource(R.string.hs_tab_records), stringResource(R.string.hs_tab_logs)), pane) { pane = it }
            if (pane == 0) {
                Spacer(Modifier.height(8.dp))
                CompactSearchField(query, { query = it }, Modifier.fillMaxWidth(), placeholder = stringResource(R.string.hs_search_placeholder))
                Segments(listOf(stringResource(R.string.hs_filter_all), stringResource(R.string.hs_filter_success), stringResource(R.string.hs_filter_restricted_failed)), resultFilter) { resultFilter = it }
                if (initialFilterTaskId != null) {
                    TextButton(onClick = onClearTaskFilter) {
                        Text(stringResource(R.string.hs_clear_task_filter))
                    }
                }
            } else {
                Segments(listOf(stringResource(R.string.hs_log_filter_all), stringResource(R.string.hs_log_filter_warn_error), stringResource(R.string.hs_log_filter_error_only)), logFilter) { logFilter = it }
                TextButton(onClick = { export = true }) { Text(stringResource(R.string.hs_export_diagnostics)) }
            }
        }

        if (pane == 0) {
            val filtered = entries.filter { entry ->
                val matchesTask = initialFilterTaskId == null || entry.taskId == initialFilterTaskId
                val matchesQuery = entry.taskName.contains(query.trim(), true) || entry.displayMessage(ctx).contains(query.trim(), true)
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
            if (filtered.isEmpty()) LogEmptyState(if (entries.isEmpty()) stringResource(R.string.hs_empty_no_records) else stringResource(R.string.hs_empty_no_match))
            else LazyColumn(
                Modifier.weight(1f).fillMaxWidth(), state = recordsState, contentPadding = PaddingValues(16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                items(filtered.size) { index ->
                    val entry = filtered[index]
                    val key = "${entry.id}:${entry.taskId}:${entry.startedAt}:$index"
                    val reportClipLabel = stringResource(R.string.hs_report_clip_label)
                    val reportCopied = stringResource(R.string.hs_report_copied)
                    HistoryCard(entry, expanded == key, { expanded = if (expanded == key) null else key }) {
                        copyText(ctx, reportClipLabel, entry.report(ctx))
                        vm.message(reportCopied)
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
                filtered.isEmpty() -> LogEmptyState(stringResource(R.string.hs_empty_no_log_match))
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
        title = { Text(stringResource(R.string.hs_clear_title)) },
        text = { Text(stringResource(R.string.hs_clear_message)) },
        confirmButton = { TextButton(onClick = { clear = false; vm.clearHistory() }) { Text(stringResource(R.string.hs_clear), color = colors.danger) } },
        dismissButton = { TextButton(onClick = { clear = false }) { Text(stringResource(R.string.hs_cancel)) } },
    )
    if (export) AlertDialog(
        onDismissRequest = { export = false },
        title = { Text(stringResource(R.string.hs_export_diagnostics)) },
        text = { Text(stringResource(R.string.hs_export_dialog_message)) },
        confirmButton = {
            TextButton(onClick = { export = false; scope.launch { exportDiagnostics(ctx, vm, share = true) } }) { Text(stringResource(R.string.hs_share)) }
        },
        dismissButton = {
            TextButton(onClick = { export = false; scope.launch { exportDiagnostics(ctx, vm, share = false) } }) { Text(stringResource(R.string.hs_copy)) }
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
            StatValue(stringResource(R.string.hs_stat_total), stats.total.toString(), c.textPrimary)
            StatValue(stringResource(R.string.hs_stat_success), stats.success.toString(), statusColor(StepStatus.SUCCESS))
            StatValue(stringResource(R.string.hs_stat_restricted), stats.restricted.toString(), statusColor(StepStatus.RESTRICTED))
            StatValue(stringResource(R.string.hs_stat_failed), stats.failed.toString(), c.danger)
            StatValue(stringResource(R.string.hs_stat_success_rate), formatPercent(stats.successRate), c.textPrimary)
            StatValue(stringResource(R.string.hs_stat_avg_drift), stats.avgDriftMs?.let { "$it ms" } ?: stringResource(R.string.hs_stat_none), c.textSecondary)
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
    val ctx = LocalContext.current
    val result = entry.resultStatus()
    Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(c.card).padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(entry.taskName, Modifier.weight(1f), color = c.textPrimary, fontWeight = FontWeight.SemiBold)
            Pill(stepStatusLabel(result), fg = statusColor(result))
        }
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Pill(entry.sourceLabel(ctx))
            Text(formatTimestamp(entry.startedAt), color = c.textSecondary, style = MaterialTheme.typography.bodySmall)
            Text("${entry.durationMs} ms", color = c.textSecondary, style = MaterialTheme.typography.bodySmall)
            entry.driftMs?.let { Text(stringResource(R.string.hs_drift, if (it > 0) "+" else "", it), color = c.textSecondary,
                style = MaterialTheme.typography.bodySmall) }
        }
        val displayMsg = entry.displayMessage(ctx)
        if (displayMsg.isNotBlank()) Text(displayMsg, color = c.textSecondary, style = MaterialTheme.typography.bodySmall)
        TextButton(onClick = toggle) { Text(stringResource(if (expanded) R.string.hs_collapse_details else R.string.hs_expand_details)) }
        if (expanded) {
            Hairline()
            entry.environment?.let {
                SectionLabel(stringResource(R.string.hs_env_snapshot))
                Text(entry.environmentLines(ctx).joinToString("\n"), color = c.textSecondary, style = MaterialTheme.typography.bodySmall)
            }
            SectionLabel(stringResource(R.string.hs_step_timeline))
            entry.steps.forEach { step ->
                Row(Modifier.fillMaxWidth().padding(vertical = 3.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text((step.index + 1).toString().padStart(2, '0'),
                        color = c.textSecondary, style = MaterialTheme.typography.labelMedium)
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text(actionLabel(step.type), color = c.textPrimary, style = MaterialTheme.typography.bodyMedium)
                        Text(stringResource(R.string.hs_step_meta, stepStatusLabel(step.status), step.durationMs, (step.attempts - 1).coerceAtLeast(0)),
                            color = statusColor(step.status), style = MaterialTheme.typography.bodySmall)
                        val displayDetail = step.displayDetail(ctx)
                        if (displayDetail.isNotBlank()) Text(displayDetail, color = c.textSecondary, style = MaterialTheme.typography.bodySmall)
                    }
                }
            }
            if (entry.steps.isEmpty()) entry.stepLog.forEach { Text(it, color = c.textSecondary) }
            if (entry.steps.isEmpty() && entry.stepLog.isEmpty()) Text(stringResource(R.string.hs_no_steps), color = c.textSecondary)
            TextButton(onClick = copy) { Text(stringResource(R.string.hs_copy_this_report)) }
        }
    }
}

private fun statusRes(status: StepStatus): Int = when (status) {
    StepStatus.SUCCESS -> R.string.status_success
    StepStatus.RESTRICTED -> R.string.status_restricted
    StepStatus.FAILED -> R.string.status_failed
    StepStatus.SKIPPED -> R.string.status_skipped
}

private fun statusText(ctx: Context, status: StepStatus): String = ctx.getString(statusRes(status))

private fun HistoryEntry.sourceLabel(ctx: Context) = when (triggerSource) {
    "SCHEDULED" -> ctx.getString(R.string.hs_source_scheduled)
    "HTTP_API" -> ctx.getString(R.string.hs_source_http)
    "ADB_CONTROL" -> ctx.getString(R.string.hs_source_adb)
    else -> ctx.getString(R.string.hs_source_manual)
}

private fun HistoryEntry.environmentLines(ctx: Context): List<String> = environment?.let { env ->
    val on = ctx.getString(R.string.hs_screen_on)
    val off = ctx.getString(R.string.hs_screen_off)
    val lock = ctx.getString(
        when {
            env.deviceLocked -> R.string.hs_lock_strong
            env.keyguardLocked -> R.string.hs_lock_swipe
            else -> R.string.hs_unlocked
        }
    )
    val battery = env.batteryPercent?.let { "$it%" } ?: ctx.getString(R.string.hs_battery_unknown)
    val charging = ctx.getString(if (env.isCharging) R.string.hs_charging else R.string.hs_not_charging)
    val doze = ctx.getString(if (env.isDozeMode) R.string.hs_on else R.string.hs_off)
    listOf(
        ctx.getString(R.string.hs_env_screen, if (env.screenOnBefore) on else off, if (env.screenOnAfter) on else off, lock),
        ctx.getString(R.string.hs_env_battery, battery, charging, doze),
        ctx.getString(R.string.hs_env_permissions, permissionText(ctx, env.canScheduleExact), permissionText(ctx, env.ignoringBatteryOpt), permissionText(ctx, env.canDrawOverlays)),
    )
}.orEmpty()

private fun HistoryEntry.report(ctx: Context): String = buildString {
    appendLine(ctx.getString(R.string.hs_report_line1, taskName))
    appendLine(ctx.getString(R.string.hs_report_meta, formatTimestamp(startedAt), sourceLabel(ctx), statusText(ctx, resultStatus()), durationMs))
    scheduledAt?.let { appendLine(ctx.getString(R.string.hs_report_scheduled, formatTimestamp(it))) }
    driftMs?.let { appendLine(ctx.getString(R.string.hs_report_drift, it)) }
    val displayMsg = displayMessage(ctx)
    if (displayMsg.isNotBlank()) appendLine(displayMsg)
    environmentLines(ctx).forEach { appendLine(it) }
    if (steps.isEmpty()) stepLog.forEach { appendLine(it) }
    else steps.forEach {
        appendLine(ctx.getString(R.string.hs_report_step, it.index + 1, localizedActionLabel(ctx, it.type), statusText(ctx, it.status), it.durationMs, it.attempts))
        val displayDetail = it.displayDetail(ctx)
        if (displayDetail.isNotBlank()) appendLine(displayDetail)
    }
}

private fun permissionText(ctx: Context, granted: Boolean) = ctx.getString(if (granted) R.string.hs_granted else R.string.hs_not_granted)

internal suspend fun exportDiagnostics(ctx: Context, vm: TaskViewModel, share: Boolean) {
    val state = Permissions.readUnattendedReadiness(ctx)
    try {
        val report = withContext(Dispatchers.IO) {
            buildString {
                appendLine(ctx.getString(R.string.hs_diag_title, BuildConfig.VERSION_NAME))
                appendLine("${Build.MANUFACTURER} ${Build.MODEL} · Android ${Build.VERSION.RELEASE}")
                appendLine(formatTimestamp(System.currentTimeMillis()))
                appendLine(ctx.getString(R.string.hs_diag_alarms_battery, permissionText(ctx, state.canScheduleExact), permissionText(ctx, state.ignoringBatteryOpt)))
                appendLine(ctx.getString(R.string.hs_diag_overlay_notify, permissionText(ctx, state.canDrawOverlays), permissionText(ctx, state.canPostNotifications)))
                appendLine(ctx.getString(R.string.hs_diag_locks, state.isDeviceLocked, state.isKeyguardLocked, state.isDozeMode))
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
            val clip = android.content.ClipData.newUri(ctx.contentResolver, ctx.getString(R.string.hs_diag_clip_label), uri)
            if (share) {
                val intent = Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_STREAM, uri)
                    .apply { clipData = clip; addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION) }
                ctx.startActivity(Intent.createChooser(intent, ctx.getString(R.string.hs_share_diag_title)))
            } else {
                ctx.getSystemService(android.content.ClipboardManager::class.java).setPrimaryClip(clip)
                vm.message(ctx.getString(R.string.hs_diag_copied_file))
            }
        } else {
            copyText(ctx, ctx.getString(R.string.hs_diag_clip_label), report)
            vm.message(ctx.getString(R.string.hs_diag_copied))
        }
    } catch (e: Exception) {
        if (e is kotlinx.coroutines.CancellationException) throw e
        vm.message(ctx.getString(R.string.hs_export_diag_failed, e.localizedMessage ?: ctx.getString(R.string.hs_retry)))
    }
}
