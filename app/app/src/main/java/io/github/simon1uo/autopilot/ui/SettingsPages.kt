package io.github.simon1uo.autopilot.ui

import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.simon1uo.autopilot.BuildConfig
import io.github.simon1uo.autopilot.R
import io.github.simon1uo.autopilot.control.HttpServerService
import io.github.simon1uo.autopilot.data.BackupManager
import io.github.simon1uo.autopilot.data.SettingsStore
import io.github.simon1uo.autopilot.data.TaskRepository
import io.github.simon1uo.autopilot.engine.AppUpdater
import io.github.simon1uo.autopilot.engine.CoreActions
import io.github.simon1uo.autopilot.engine.EventMonitorService
import io.github.simon1uo.autopilot.engine.Permissions
import io.github.simon1uo.autopilot.engine.ReliabilityAdvisor
import io.github.simon1uo.autopilot.engine.UpdateChecker
import io.github.simon1uo.autopilot.model.Action
import io.github.simon1uo.autopilot.model.StepStatus
import io.github.simon1uo.autopilot.model.Task
import io.github.simon1uo.autopilot.model.TriggerType
import io.github.simon1uo.autopilot.ui.theme.*
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.net.Inet4Address
import java.net.NetworkInterface
import java.security.SecureRandom

@Composable
private fun SettingsPage(title: String, onBack: () -> Unit, content: @Composable ColumnScope.() -> Unit) {
    val c = LocalAutoColors.current
    Box(Modifier.fillMaxSize().background(c.bg)) {
        Column(Modifier.fillMaxSize()) {
            SettingsTopBar(title, onBack)
            Column(Modifier.fillMaxWidth().weight(1f).verticalScroll(rememberScrollState()).padding(16.dp)) {
                content()
                Spacer(Modifier.height(32.dp))
            }
        }
    }
}

// ==================== 通用与外观 ====================

@Composable
fun GeneralSettingsScreen(onBack: () -> Unit) {
    val ctx = LocalContext.current
    val store = remember { SettingsStore(ctx) }
    var newTaskEnabled by remember { mutableStateOf(store.newTaskEnabledByDefault) }
    var bootAutoStart by remember { mutableStateOf(store.autoStartOnBoot) }
    SettingsPage(stringResource(R.string.st_home_entry_general), onBack) {
        SettingsSection(stringResource(R.string.st_section_appearance)) {
            ThemeModeRow(ctx)
            SettingsDivider()
            LanguageRow()
        }
        Spacer(Modifier.height(16.dp))
        SettingsSection(stringResource(R.string.st_section_general)) {
            ToggleRow(
                stringResource(R.string.st_toggle_new_task_enabled),
                stringResource(R.string.st_toggle_new_task_enabled_desc),
                newTaskEnabled,
            ) { newTaskEnabled = it; store.newTaskEnabledByDefault = it }
            ToggleRow(
                stringResource(R.string.st_toggle_boot_autostart),
                stringResource(R.string.st_toggle_boot_autostart_desc),
                bootAutoStart,
                showDivider = false,
            ) { bootAutoStart = it; store.autoStartOnBoot = it }
        }
    }
}

// ==================== 运行与可靠性 ====================

@Composable
fun ReliabilitySettingsScreen(vm: TaskViewModel, onBack: () -> Unit) {
    val ctx = LocalContext.current
    val c = LocalAutoColors.current
    val scope = rememberCoroutineScope()
    var refresh by remember { mutableIntStateOf(0) }
    var readiness by remember { mutableStateOf(Permissions.readUnattendedReadiness(ctx)) }
    LifecycleResumeEffect(ctx) {
        readiness = Permissions.readUnattendedReadiness(ctx)
        refresh++
        onPauseOrDispose {}
    }
    val reliability = remember(refresh) { ReliabilityAdvisor.checklist(ctx) }
    SettingsPage(stringResource(R.string.st_home_entry_reliability), onBack) {
        SettingsSection(stringResource(R.string.st_section_reliability)) {
            ReliabilitySummary(ctx, reliability)
            SettingsDivider()
            reliability.forEachIndexed { index, item ->
                ReliabilityItemRow(ctx, item, showDivider = index != reliability.lastIndex)
            }
            InfoRow(
                stringResource(R.string.st_strong_lock),
                if (readiness.isDeviceLocked) stringResource(R.string.st_strong_lock_detected) else stringResource(R.string.st_strong_lock_not),
                showDivider = false,
            )
            Text(
                stringResource(R.string.st_reliability_hint),
                Modifier.padding(16.dp),
                color = c.textSecondary,
                style = MaterialTheme.typography.bodySmall,
            )
        }
        Spacer(Modifier.height(16.dp))
        SettingsSection(stringResource(R.string.st_section_diagnostics)) {
            ActionRow(
                Icons.Outlined.Description,
                stringResource(R.string.st_action_diagnostics),
                stringResource(R.string.st_action_diagnostics_desc),
                showDivider = false,
            ) {
                scope.launch { exportDiagnostics(ctx, vm, share = true) }
            }
        }
    }
}

// ==================== 通知与提醒 ====================

@Composable
fun NotificationsSettingsScreen(vm: TaskViewModel, onBack: () -> Unit) {
    val ctx = LocalContext.current
    val store = remember { SettingsStore(ctx) }
    val scope = rememberCoroutineScope()
    var refresh by remember { mutableIntStateOf(0) }
    var notifyRun by remember { mutableStateOf(store.notifyOnTaskRun) }
    var notifySound by remember { mutableStateOf(store.notifySound) }
    var testingNotification by remember { mutableStateOf(false) }
    LifecycleResumeEffect(ctx) {
        refresh++
        onPauseOrDispose {}
    }
    SettingsPage(stringResource(R.string.st_home_entry_notifications), onBack) {
        SettingsSection(stringResource(R.string.st_section_permissions)) {
            PermissionRow(ctx, Permissions.Perm.POST_NOTIF, refreshKey = refresh)
            NotificationChannelRow(ctx, refreshKey = refresh, showDivider = false)
        }
        Spacer(Modifier.height(16.dp))
        SettingsSection(stringResource(R.string.st_section_notify_behavior)) {
            ToggleRow(
                stringResource(R.string.st_toggle_notify_task_run),
                stringResource(R.string.st_toggle_notify_task_run_desc),
                notifyRun,
            ) { notifyRun = it; store.notifyOnTaskRun = it }
            ToggleRow(
                stringResource(R.string.st_toggle_notify_sound),
                stringResource(R.string.st_toggle_notify_sound_desc),
                notifySound,
            ) { notifySound = it; store.notifySound = it }
            ActionRow(
                Icons.Outlined.Notifications,
                stringResource(R.string.st_action_test_notification),
                if (testingNotification) stringResource(R.string.st_testing_sending) else stringResource(R.string.st_test_notification_desc),
                showDivider = false,
            ) {
                if (!testingNotification) {
                    testingNotification = true
                    scope.launch {
                        try {
                            val result = CoreActions.runSingleAction(ctx, Action.notify(ctx.getString(R.string.st_notification_test_body)))
                            vm.message(
                                ctx.getString(R.string.st_msg_notification_result, ctx.getString(stepStatusRes(result.status))) +
                                    if (result.detail.isNotBlank()) ctx.getString(R.string.st_msg_detail_suffix, result.detail) else "",
                            )
                        } finally {
                            testingNotification = false
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun NotificationChannelRow(ctx: Context, refreshKey: Int, showDivider: Boolean) {
    val c = LocalAutoColors.current
    val item = remember(refreshKey) { ReliabilityAdvisor.checklist(ctx).firstOrNull { it.key == "notif_channel" } } ?: return
    Row(
        Modifier.fillMaxWidth().clickable { ReliabilityAdvisor.openSettings(ctx, "notif_channel") }
            .heightIn(min = 56.dp).padding(horizontal = 16.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(item.title, color = c.textPrimary, fontWeight = FontWeight.Medium)
            Text(item.desc, color = c.textTertiary, style = MaterialTheme.typography.labelSmall, modifier = Modifier.padding(top = 2.dp))
        }
        Spacer(Modifier.width(12.dp))
        when (item.status) {
            ReliabilityAdvisor.Status.OK -> Icon(Icons.Outlined.CheckCircle, null, tint = c.accent, modifier = Modifier.size(18.dp))
            else -> Pill(stringResource(R.string.st_perm_go_grant), bg = c.accent, fg = c.bg)
        }
    }
    if (showDivider) SettingsDivider()
}

// ==================== 自动化与集成 ====================

@Composable
fun AutomationSettingsScreen(vm: TaskViewModel, onBack: () -> Unit) {
    val ctx = LocalContext.current
    val c = LocalAutoColors.current
    val store = remember { SettingsStore(ctx) }
    val scope = rememberCoroutineScope()
    var refresh by remember { mutableIntStateOf(0) }
    var httpAutoStart by remember { mutableStateOf(store.httpAutoStart) }
    var portText by rememberSaveable { mutableStateOf(store.httpPort.toString()) }
    var tokenText by rememberSaveable { mutableStateOf(store.httpToken) }
    var ip by remember { mutableStateOf<String?>(null) }
    val http by HttpServerService.state.collectAsStateWithLifecycle()
    var eventMonitor by remember { mutableStateOf(store.eventMonitorEnabled) }
    var tileTaskId by remember { mutableStateOf(store.tileTaskId) }
    var tilePicker by remember { mutableStateOf(false) }
    LifecycleResumeEffect(ctx) {
        refresh++
        val job = scope.launch { ip = withContext(Dispatchers.IO) { localIp() } }
        onPauseOrDispose { job.cancel() }
    }
    SettingsPage(stringResource(R.string.st_home_entry_automation), onBack) {
        SettingsSection(stringResource(R.string.st_section_triggers)) {
            val tileName = remember(tileTaskId, refresh) {
                if (tileTaskId <= 0) null
                else runCatching { TaskRepository(ctx).load().firstOrNull { it.id == tileTaskId }?.name }.getOrNull()
            }
            ActionRow(
                Icons.Outlined.Widgets,
                stringResource(R.string.st_action_quick_tile),
                tileName?.let { stringResource(R.string.st_tile_current_task, it) } ?: stringResource(R.string.st_tile_unset_desc),
            ) { tilePicker = true }
            ToggleRow(
                stringResource(R.string.st_toggle_event_monitor),
                stringResource(R.string.st_toggle_event_monitor_desc),
                eventMonitor,
                showDivider = false,
            ) {
                eventMonitor = it
                store.eventMonitorEnabled = it
                runCatching {
                    if (it && TaskRepository(ctx).load().any { t -> t.triggerType == TriggerType.EVENT })
                        EventMonitorService.start(ctx)
                    else EventMonitorService.stop(ctx)
                }
            }
        }
        Spacer(Modifier.height(16.dp))
        SettingsSection(stringResource(R.string.st_section_http)) {
            ToggleRow(
                stringResource(R.string.st_toggle_http_autostart),
                stringResource(R.string.st_toggle_http_autostart_desc),
                httpAutoStart,
            ) {
                httpAutoStart = it
                store.httpAutoStart = it
                if (it) HttpServerService.start(ctx) else HttpServerService.stop(ctx)
            }
            HttpPortRow(portText, { portText = it }, http.port != null || httpAutoStart) { port ->
                store.httpPort = port
                portText = port.toString()
                if (http.port != null || httpAutoStart) HttpServerService.start(ctx)
                else vm.message(ctx.getString(R.string.st_msg_port_saved))
            }
            HttpTokenRow(
                text = tokenText,
                onChange = { tokenText = it },
                onApply = { t -> store.httpToken = t; tokenText = t },
            )
            val activePort = http.port
            InfoRow(
                stringResource(R.string.st_http_status),
                if (activePort == null) stringResource(R.string.st_http_status_stopped) else stringResource(R.string.st_http_status_listening, activePort),
                showDivider = activePort != null,
            )
            if (activePort != null) {
                InfoRow(
                    stringResource(R.string.st_http_local_address),
                    ip?.let { "http://$it:$activePort" } ?: stringResource(R.string.st_http_no_ipv4),
                    showDivider = httpAutoStart && http.errorRes != null,
                )
            }
            if (httpAutoStart) http.errorRes?.let { res ->
                Text(
                    stringResource(res, *http.errorArgs.toTypedArray()),
                    Modifier.padding(16.dp),
                    color = c.danger,
                    style = MaterialTheme.typography.bodySmall,
                )
            }
        }
    }
    if (tilePicker) {
        val tileTasks = remember(tilePicker) { TaskRepository(ctx).load() }
        AlertDialog(
            onDismissRequest = { tilePicker = false },
            title = { Text(stringResource(R.string.st_dialog_tile_title)) },
            text = {
                Column(Modifier.heightIn(max = 360.dp).verticalScroll(rememberScrollState())) {
                    if (tileTasks.isEmpty()) {
                        Text(stringResource(R.string.st_dialog_tile_empty), color = c.textTertiary, style = MaterialTheme.typography.bodySmall)
                    } else {
                        tileTasks.forEach { t ->
                            Row(
                                Modifier.fillMaxWidth().clickable {
                                    store.tileTaskId = t.id
                                    tileTaskId = t.id
                                    tilePicker = false
                                }.padding(vertical = 12.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Column(Modifier.weight(1f)) {
                                    Text(t.name, color = c.textPrimary)
                                    Text(
                                        if (t.enabled) stringResource(R.string.st_task_enabled) else stringResource(R.string.st_task_disabled),
                                        color = c.textTertiary, style = MaterialTheme.typography.labelSmall,
                                    )
                                }
                                if (t.id == tileTaskId) {
                                    Icon(Icons.Outlined.CheckCircle, null, tint = c.accent, modifier = Modifier.size(18.dp))
                                }
                            }
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    store.tileTaskId = 0L
                    tileTaskId = 0L
                    tilePicker = false
                }) { Text(stringResource(R.string.st_btn_clear), color = c.danger) }
            },
            dismissButton = { TextButton(onClick = { tilePicker = false }) { Text(stringResource(R.string.st_btn_cancel)) } },
        )
    }
}

// ==================== 数据与备份 ====================

@Composable
fun DataSettingsScreen(vm: TaskViewModel, onBack: () -> Unit) {
    val ctx = LocalContext.current
    val c = LocalAutoColors.current
    val store = remember { SettingsStore(ctx) }
    val scope = rememberCoroutineScope()
    var autoBackup by remember { mutableStateOf(store.autoBackup) }
    var backupTick by remember { mutableIntStateOf(0) }
    var backupChoices by remember { mutableStateOf<List<BackupManager.BackupEntry>?>(null) }
    var restoreTasks by remember { mutableStateOf<List<Task>?>(null) }
    var restoreIssues by remember { mutableStateOf<List<BackupManager.HealthIssue>?>(null) }
    var pendingImport by remember { mutableStateOf<List<Task>?>(null) }
    var importing by remember { mutableStateOf(false) }
    var importSource by remember { mutableStateOf(false) }
    var clearTasks by remember { mutableStateOf(false) }

    fun readImport(read: suspend () -> String) {
        scope.launch {
            try {
                pendingImport = withContext(Dispatchers.IO) { TaskRepository(ctx).decodeTasks(read()) }
            } catch (e: Exception) {
                if (e is CancellationException) throw e
                vm.message(ctx.getString(R.string.st_msg_import_failed, e.localizedMessage ?: ctx.getString(R.string.st_error_read_task_json)))
            }
        }
    }
    val filePicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) readImport {
            ctx.contentResolver.openInputStream(uri)?.bufferedReader()?.use { it.readText() }
                ?: error(ctx.getString(R.string.st_error_read_file))
        }
    }
    val exportFilePicker = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { uri ->
        if (uri != null) {
            scope.launch {
                try {
                    val repo = TaskRepository(ctx)
                    val payload = withContext(Dispatchers.IO) { repo.exportEnvelope(repo.load()) }
                    withContext(Dispatchers.IO) {
                        ctx.contentResolver.openOutputStream(uri)?.use { out ->
                            out.write(payload.toByteArray(Charsets.UTF_8))
                        } ?: error(ctx.getString(R.string.st_error_write_file))
                    }
                    vm.message(ctx.getString(R.string.st_msg_exported_to_file))
                } catch (e: Exception) {
                    if (e is CancellationException) throw e
                    vm.message(ctx.getString(R.string.st_msg_export_to_file_failed, e.localizedMessage ?: ctx.getString(R.string.st_error_write)))
                }
            }
        }
    }

    SettingsPage(stringResource(R.string.st_home_entry_data), onBack) {
        SettingsSection(stringResource(R.string.st_section_backup)) {
            ToggleRow(
                stringResource(R.string.st_toggle_auto_backup),
                stringResource(R.string.st_toggle_auto_backup_desc),
                autoBackup,
            ) { autoBackup = it; store.autoBackup = it }
            InfoRow(
                stringResource(R.string.st_info_last_backup),
                remember(backupTick) { BackupManager(ctx).lastBackupTime() }
                    ?.let { formatTimestamp(it, "MM-dd HH:mm") } ?: stringResource(R.string.st_none_value),
            )
            ActionRow(Icons.Outlined.SaveAlt, stringResource(R.string.st_action_backup_now), stringResource(R.string.st_action_backup_now_desc)) {
                scope.launch {
                    withContext(Dispatchers.IO) { BackupManager(ctx).backup(TaskRepository(ctx).load()) }
                    backupTick++
                    vm.message(ctx.getString(R.string.st_msg_backed_up))
                }
            }
            ActionRow(
                Icons.Outlined.FolderOpen,
                stringResource(R.string.st_action_restore_backup),
                stringResource(R.string.st_action_restore_backup_desc),
                showDivider = false,
            ) {
                scope.launch {
                    val list = withContext(Dispatchers.IO) { BackupManager(ctx).listBackups() }
                    if (list.isEmpty()) vm.message(ctx.getString(R.string.st_msg_no_backups)) else backupChoices = list
                }
            }
        }
        Spacer(Modifier.height(16.dp))
        SettingsSection(stringResource(R.string.st_section_transfer)) {
            ActionRow(Icons.Outlined.SaveAlt, stringResource(R.string.st_action_export_file), stringResource(R.string.st_action_export_file_desc)) {
                exportFilePicker.launch("autopilot-tasks-" + formatTimestamp(System.currentTimeMillis(), "yyyyMMdd") + ".json")
            }
            ActionRow(Icons.Outlined.FileUpload, stringResource(R.string.st_action_export_tasks), stringResource(R.string.st_action_export_tasks_desc)) {
                scope.launch {
                    try {
                        val tasks = withContext(Dispatchers.IO) { TaskRepository(ctx).load() }
                        copyText(ctx, ctx.getString(R.string.st_clip_tasks_label), taskExportJson.encodeToString(tasks))
                        vm.message(ctx.getString(R.string.st_msg_tasks_copied))
                    } catch (e: Exception) {
                        if (e is CancellationException) throw e
                        vm.message(ctx.getString(R.string.st_msg_export_failed))
                    }
                }
            }
            ActionRow(
                Icons.Outlined.FileDownload,
                stringResource(R.string.st_action_import_tasks),
                stringResource(R.string.st_action_import_tasks_desc),
                showDivider = false,
            ) {
                if (!importing) importSource = true
            }
        }
        Spacer(Modifier.height(16.dp))
        SettingsSection(stringResource(R.string.st_section_danger)) {
            ActionRow(
                Icons.Outlined.DeleteSweep,
                stringResource(R.string.st_action_clear_tasks),
                stringResource(R.string.st_action_clear_tasks_desc),
                danger = true,
                showDivider = false,
            ) { clearTasks = true }
        }
    }

    if (importSource) AlertDialog(
        onDismissRequest = { importSource = false },
        title = { Text(stringResource(R.string.st_dialog_import_source_title)) },
        confirmButton = {
            TextButton(onClick = { importSource = false; filePicker.launch(arrayOf("application/json", "text/plain", "application/octet-stream")) }) {
                Text(stringResource(R.string.st_btn_choose_file))
            }
        },
        dismissButton = {
            TextButton(onClick = {
                importSource = false
                val clip = ctx.getSystemService(ClipboardManager::class.java)
                val text = clip.primaryClip?.getItemAt(0)?.coerceToText(ctx)?.toString()
                if (text.isNullOrBlank()) vm.message(ctx.getString(R.string.st_msg_clipboard_no_json))
                else readImport { text }
            }) { Text(stringResource(R.string.st_btn_read_clipboard)) }
        },
    )
    pendingImport?.let { tasks ->
        AlertDialog(
            onDismissRequest = { if (!importing) pendingImport = null },
            title = { Text(stringResource(R.string.st_dialog_import_title, tasks.size)) },
            text = { Text(stringResource(R.string.st_dialog_import_body)) },
            confirmButton = {
                TextButton(enabled = !importing, onClick = {
                    importing = true
                    vm.importTasks(tasks, append = true) { importing = false; pendingImport = null }
                }) { Text(stringResource(R.string.st_btn_append_merge)) }
            },
            dismissButton = {
                TextButton(enabled = !importing, onClick = {
                    importing = true
                    vm.importTasks(tasks, append = false) { importing = false; pendingImport = null }
                }) { Text(stringResource(R.string.st_btn_replace_all), color = c.danger) }
            },
        )
    }
    if (clearTasks) AlertDialog(
        onDismissRequest = { clearTasks = false },
        title = { Text(stringResource(R.string.st_dialog_clear_title)) },
        text = { Text(stringResource(R.string.st_dialog_clear_body)) },
        confirmButton = { TextButton(onClick = { clearTasks = false; vm.clearTasks() }) { Text(stringResource(R.string.st_btn_clear_tasks), color = c.danger) } },
        dismissButton = { TextButton(onClick = { clearTasks = false }) { Text(stringResource(R.string.st_btn_cancel)) } },
    )
    backupChoices?.let { list ->
        AlertDialog(
            onDismissRequest = { backupChoices = null },
            title = { Text(stringResource(R.string.st_dialog_backup_title, list.size)) },
            text = {
                Column(Modifier.heightIn(max = 360.dp).verticalScroll(rememberScrollState())) {
                    list.forEach { entry ->
                        Row(
                            Modifier.fillMaxWidth().clickable {
                                scope.launch {
                                    val result = withContext(Dispatchers.IO) {
                                        val bm = BackupManager(ctx)
                                        val tasks = bm.restore(entry.file)
                                        tasks to bm.healthCheck(ctx, tasks)
                                    }
                                    restoreTasks = result.first
                                    restoreIssues = result.second
                                    backupChoices = null
                                }
                            }.padding(vertical = 12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Column(Modifier.weight(1f)) {
                                Text(formatTimestamp(entry.timestamp, "MM-dd HH:mm:ss"), color = c.textPrimary)
                                Text(stringResource(R.string.st_backup_task_count, entry.count), color = c.textTertiary, style = MaterialTheme.typography.labelSmall)
                            }
                            Icon(Icons.Outlined.ChevronRight, null, tint = c.textTertiary, modifier = Modifier.size(18.dp))
                        }
                    }
                }
            },
            confirmButton = { TextButton(onClick = { backupChoices = null }) { Text(stringResource(R.string.st_btn_cancel)) } },
        )
    }
    restoreTasks?.let { tasks ->
        val issues = restoreIssues ?: emptyList()
        val appIssues = issues.filter { it.isAppIssue }
        val permIssues = issues.filterNot { it.isAppIssue }
        AlertDialog(
            onDismissRequest = { restoreTasks = null; restoreIssues = null },
            title = { Text(stringResource(R.string.st_dialog_restore_title)) },
            text = {
                Column(Modifier.heightIn(max = 360.dp).verticalScroll(rememberScrollState())) {
                    Text(stringResource(R.string.st_dialog_restore_task_count, tasks.size), color = c.textPrimary, fontWeight = FontWeight.Medium)
                    Spacer(Modifier.height(8.dp))
                    Text(stringResource(R.string.st_dialog_restore_missing_apps, appIssues.size), color = c.textSecondary, style = MaterialTheme.typography.labelMedium)
                    if (appIssues.isEmpty()) Text(stringResource(R.string.st_dialog_restore_none), color = c.textTertiary, style = MaterialTheme.typography.bodySmall)
                    else appIssues.forEach { Text("• ${it.message}", color = c.textTertiary, style = MaterialTheme.typography.bodySmall) }
                    Spacer(Modifier.height(8.dp))
                    Text(stringResource(R.string.st_dialog_restore_missing_perms, permIssues.size), color = c.textSecondary, style = MaterialTheme.typography.labelMedium)
                    if (permIssues.isEmpty()) Text(stringResource(R.string.st_dialog_restore_none), color = c.textTertiary, style = MaterialTheme.typography.bodySmall)
                    else permIssues.forEach { Text("• ${it.message}", color = c.textTertiary, style = MaterialTheme.typography.bodySmall) }
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    vm.importTasks(tasks, append = false, onFinished = {})
                    backupTick++
                    vm.message(ctx.getString(R.string.st_msg_restored, tasks.size))
                    restoreTasks = null
                    restoreIssues = null
                }) { Text(stringResource(R.string.st_btn_restore)) }
            },
            dismissButton = { TextButton(onClick = { restoreTasks = null; restoreIssues = null }) { Text(stringResource(R.string.st_btn_cancel)) } },
        )
    }
}

// ==================== 关于与更新 ====================

@Composable
fun AboutSettingsScreen(vm: TaskViewModel, onBack: () -> Unit, onShowPrivacy: () -> Unit, onShowLicenses: () -> Unit) {
    val ctx = LocalContext.current
    val c = LocalAutoColors.current
    val store = remember { SettingsStore(ctx) }
    val scope = rememberCoroutineScope()
    var autoCheckUpdate by remember { mutableStateOf(store.autoCheckUpdate) }
    var checking by remember { mutableStateOf(false) }
    var updateResult by remember { mutableStateOf<UpdateChecker.Result?>(null) }
    var updating by remember { mutableStateOf(false) }
    var updateProgress by remember { mutableIntStateOf(0) }
    SettingsPage(stringResource(R.string.st_home_entry_about), onBack) {
        SettingsSection(stringResource(R.string.st_section_updates)) {
            InfoRow(stringResource(R.string.st_info_version), "v${BuildConfig.VERSION_NAME} (build ${BuildConfig.VERSION_CODE})")
            InfoRow(stringResource(R.string.st_info_build_type), BuildConfig.BUILD_TYPE)
            ToggleRow(
                stringResource(R.string.st_toggle_auto_check_update),
                stringResource(R.string.st_toggle_auto_check_update_desc),
                autoCheckUpdate,
            ) { autoCheckUpdate = it; store.autoCheckUpdate = it }
            ActionRow(
                Icons.Outlined.SystemUpdate,
                if (checking) stringResource(R.string.st_action_checking) else stringResource(R.string.st_action_check_update),
                stringResource(R.string.st_action_check_update_desc),
                showDivider = updateResult != null,
            ) {
                if (!checking) {
                    checking = true
                    scope.launch {
                        updateResult = UpdateChecker.check()
                        checking = false
                    }
                }
            }
            updateResult?.let { r ->
                Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 10.dp)) {
                    Column {
                        val errType = r.error
                        if (errType != null) {
                            val err = stringResource(
                                when (errType) {
                                    UpdateChecker.Error.NETWORK -> R.string.st_error_network
                                    UpdateChecker.Error.RATE_LIMIT -> R.string.st_error_rate_limit
                                }
                            )
                            Text(stringResource(R.string.st_msg_check_failed, err), color = c.danger, style = MaterialTheme.typography.bodySmall)
                        } else if (r.hasUpdate) {
                            Text(stringResource(R.string.st_msg_update_found, r.latestVersion, r.currentVersion), color = c.accent, fontWeight = FontWeight.Medium)
                            TextButton(enabled = !updating, onClick = {
                                if (BuildConfig.SELF_UPDATE && r.apkUrl.isNotBlank()) {
                                    if (!AppUpdater.canInstall(ctx)) {
                                        AppUpdater.openInstallPermission(ctx)
                                        Toast.makeText(ctx, ctx.getString(R.string.st_toast_allow_install), Toast.LENGTH_LONG).show()
                                    } else {
                                        updating = true
                                        scope.launch {
                                            runCatching { AppUpdater.downloadAndInstall(ctx, r.apkUrl, r.apkSha256) { updateProgress = it } }
                                                .onFailure { Toast.makeText(ctx, ctx.getString(R.string.st_toast_update_failed, it.message ?: ""), Toast.LENGTH_LONG).show() }
                                            updating = false
                                        }
                                    }
                                } else {
                                    runCatching {
                                        ctx.startActivity(
                                            Intent(Intent.ACTION_VIEW, Uri.parse(if (r.releaseUrl.isNotBlank()) r.releaseUrl else "https://github.com/simon1uo/AutoPilot/releases"))
                                                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
                                        )
                                    }
                                }
                            }) {
                                Text(
                                    if (updating) stringResource(R.string.st_btn_updating_progress, updateProgress)
                                    else if (BuildConfig.SELF_UPDATE && r.apkUrl.isNotBlank()) stringResource(R.string.st_btn_update_now)
                                    else stringResource(R.string.st_btn_go_download),
                                    color = c.accent,
                                )
                            }
                        } else {
                            Text(stringResource(R.string.st_msg_up_to_date, r.currentVersion), color = c.textSecondary, style = MaterialTheme.typography.bodySmall)
                        }
                    }
                }
            }
        }
        Spacer(Modifier.height(16.dp))
        SettingsSection(stringResource(R.string.st_section_about)) {
            ActionRow(Icons.Outlined.PrivacyTip, stringResource(R.string.st_action_privacy), stringResource(R.string.st_action_privacy_desc)) { onShowPrivacy() }
            ActionRow(Icons.Outlined.Description, stringResource(R.string.st_action_licenses), stringResource(R.string.st_action_licenses_desc)) { onShowLicenses() }
            ActionRow(
                Icons.Outlined.Code,
                stringResource(R.string.st_action_open_source),
                "github.com/simon1uo/AutoPilot",
                showDivider = false,
            ) {
                runCatching {
                    ctx.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("https://github.com/simon1uo/AutoPilot")).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                }
            }
        }
    }
}

// ==================== 共享行组件 ====================

@Composable
private fun HttpPortRow(text: String, onChange: (String) -> Unit, willRestart: Boolean, onApply: (Int) -> Unit) {
    val port = text.toIntOrNull()?.takeIf { it in 1024..65535 }
    Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 10.dp)) {
        OutlinedTextField(
            value = text, onValueChange = { onChange(it.filter(Char::isDigit).take(5)) },
            modifier = Modifier.fillMaxWidth(), label = { Text(stringResource(R.string.st_http_port_label)) },
            isError = port == null, supportingText = { Text(stringResource(R.string.st_http_port_support)) },
            singleLine = true, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
        )
        TextButton(onClick = { port?.let(onApply) }, enabled = port != null) {
            Text(if (willRestart) stringResource(R.string.st_http_port_apply_restart) else stringResource(R.string.st_http_port_save))
        }
    }
    SettingsDivider()
}

@Composable
private fun HttpTokenRow(text: String, onChange: (String) -> Unit, onApply: (String) -> Unit) {
    Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 10.dp)) {
        OutlinedTextField(
            value = text, onValueChange = onChange,
            modifier = Modifier.fillMaxWidth(), label = { Text(stringResource(R.string.st_http_token_label)) },
            supportingText = { Text(stringResource(R.string.st_http_token_support)) },
            singleLine = true,
        )
        Row(verticalAlignment = Alignment.CenterVertically) {
            TextButton(onClick = { onApply(text) }) { Text(stringResource(R.string.st_http_token_save)) }
            TextButton(onClick = {
                val generated = randomToken()
                onChange(generated)
                onApply(generated)
            }) { Text(stringResource(R.string.st_http_token_generate)) }
        }
    }
    SettingsDivider()
}

@Composable
private fun ReliabilitySummary(ctx: Context, items: List<ReliabilityAdvisor.CheckItem>) {
    val c = LocalAutoColors.current
    val need = items.count { it.status == ReliabilityAdvisor.Status.NEED_ACTION }
    val unknown = items.count { it.status == ReliabilityAdvisor.Status.UNKNOWN }
    val warn = statusColor(StepStatus.RESTRICTED)
    val summary = when {
        need > 0 && unknown > 0 -> stringResource(R.string.st_rel_summary_need_unknown, need, unknown)
        need > 0 -> stringResource(R.string.st_rel_summary_need, need)
        unknown > 0 -> stringResource(R.string.st_rel_summary_unknown, unknown)
        else -> stringResource(R.string.st_rel_summary_all_ok)
    }
    Row(
        Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(
                summary,
                color = if (need > 0) warn else if (unknown > 0) c.textSecondary else c.accent,
                fontWeight = FontWeight.SemiBold,
            )
            Text(stringResource(R.string.st_rel_summary_hint), color = c.textTertiary, style = MaterialTheme.typography.labelSmall, modifier = Modifier.padding(top = 2.dp))
        }
        if (need > 0 || unknown > 0) {
            Spacer(Modifier.width(12.dp))
            TextButton(onClick = {
                items.filter { it.status != ReliabilityAdvisor.Status.OK }
                    .forEach { ReliabilityAdvisor.openSettings(ctx, it.key) }
            }) { Text(stringResource(R.string.st_rel_all_grant), color = c.accent) }
        }
    }
}

@Composable
private fun ReliabilityItemRow(ctx: Context, item: ReliabilityAdvisor.CheckItem, showDivider: Boolean) {
    val c = LocalAutoColors.current
    val (icon, tint) = when (item.status) {
        ReliabilityAdvisor.Status.OK -> Icons.Outlined.CheckCircle to c.accent
        ReliabilityAdvisor.Status.NEED_ACTION -> Icons.Outlined.ErrorOutline to statusColor(StepStatus.RESTRICTED)
        ReliabilityAdvisor.Status.UNKNOWN -> Icons.Outlined.HelpOutline to c.textTertiary
    }
    Row(
        Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.Top,
    ) {
        Icon(icon, null, tint = tint, modifier = Modifier.size(20.dp))
        Spacer(Modifier.width(10.dp))
        Column(Modifier.weight(1f)) {
            Text(item.title, color = c.textPrimary, fontWeight = FontWeight.Medium)
            if (item.status == ReliabilityAdvisor.Status.UNKNOWN) {
                Pill(
                    stringResource(R.string.st_rel_verify_manual),
                    modifier = Modifier.padding(top = 4.dp),
                    bg = c.cardHigh,
                    fg = c.textTertiary,
                )
            }
            Text(
                item.desc,
                color = c.textTertiary,
                style = MaterialTheme.typography.labelSmall,
                modifier = Modifier.padding(top = 2.dp),
            )
            if (item.status != ReliabilityAdvisor.Status.OK) {
                TextButton(
                    onClick = { ReliabilityAdvisor.openSettings(ctx, item.key) },
                    contentPadding = PaddingValues(horizontal = 0.dp, vertical = 4.dp),
                ) { Text(stringResource(R.string.st_rel_go_settings), color = c.accent) }
            }
        }
    }
    if (showDivider) SettingsDivider()
}

private val taskExportJson = Json { prettyPrint = true; encodeDefaults = true }

private fun localIp(): String? = runCatching {
    NetworkInterface.getNetworkInterfaces()?.toList().orEmpty().asSequence()
        .filter { it.isUp && !it.isLoopback }
        .flatMap { it.inetAddresses.toList().asSequence() }
        .filterIsInstance<Inet4Address>()
        .firstOrNull { !it.isLoopbackAddress && !it.isLinkLocalAddress }
        ?.hostAddress
}.getOrNull()

/** 生成 16 字节随机令牌的 hex 表示，降低弱口令概率。 */
private fun randomToken(): String {
    val bytes = ByteArray(16)
    SecureRandom().nextBytes(bytes)
    return bytes.joinToString("") { "%02x".format(it.toInt() and 0xFF) }
}
