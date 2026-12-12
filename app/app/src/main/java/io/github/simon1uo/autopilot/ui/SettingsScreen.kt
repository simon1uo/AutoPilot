package io.github.simon1uo.autopilot.ui

import android.content.Context
import android.content.Intent
import android.content.ClipboardManager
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
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.simon1uo.autopilot.BuildConfig
import io.github.simon1uo.autopilot.control.HttpServerService
import io.github.simon1uo.autopilot.data.BackupManager
import io.github.simon1uo.autopilot.data.SettingsStore
import io.github.simon1uo.autopilot.data.TaskRepository
import io.github.simon1uo.autopilot.engine.EventMonitorService
import io.github.simon1uo.autopilot.engine.Permissions
import io.github.simon1uo.autopilot.engine.ReliabilityAdvisor
import io.github.simon1uo.autopilot.engine.UpdateChecker
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import io.github.simon1uo.autopilot.engine.CoreActions
import io.github.simon1uo.autopilot.model.Action
import io.github.simon1uo.autopilot.model.StepStatus
import io.github.simon1uo.autopilot.model.Task
import io.github.simon1uo.autopilot.model.TriggerType
import java.net.Inet4Address
import java.net.NetworkInterface
import java.security.SecureRandom
import io.github.simon1uo.autopilot.ui.theme.*
import io.github.simon1uo.autopilot.ui.theme.ThemeState

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsScreen(vm: TaskViewModel, onShowPrivacy: () -> Unit, onShowLicenses: () -> Unit) {
    val ctx = LocalContext.current
    val store = remember { SettingsStore(ctx) }
    val c = LocalAutoColors.current
    var refresh by remember { mutableIntStateOf(0) }
    val scope = rememberCoroutineScope()
    var readiness by remember { mutableStateOf(Permissions.readUnattendedReadiness(ctx)) }
    var httpAutoStart by remember { mutableStateOf(store.httpAutoStart) }
    var portText by rememberSaveable { mutableStateOf(store.httpPort.toString()) }
    var tokenText by rememberSaveable { mutableStateOf(store.httpToken) }
    var ip by remember { mutableStateOf<String?>(null) }
    val http by HttpServerService.state.collectAsStateWithLifecycle()
    LifecycleResumeEffect(ctx) {
        readiness = Permissions.readUnattendedReadiness(ctx)
        refresh++
        val job = scope.launch { ip = withContext(Dispatchers.IO) { localIp() } }
        onPauseOrDispose { job.cancel() }
    }

    var pendingImport by remember { mutableStateOf<List<Task>?>(null) }
    var importing by remember { mutableStateOf(false) }
    var importSource by remember { mutableStateOf(false) }
    var clearTasks by remember { mutableStateOf(false) }
    var testingNotification by remember { mutableStateOf(false) }
    var tileTaskId by remember { mutableStateOf(store.tileTaskId) }
    var tilePicker by remember { mutableStateOf(false) }
    // 本机备份：backupTick 作为「上次备份」刷新依赖
    var backupTick by remember { mutableIntStateOf(0) }
    var backupChoices by remember { mutableStateOf<List<BackupManager.BackupEntry>?>(null) }
    var restoreTasks by remember { mutableStateOf<List<Task>?>(null) }
    var restoreIssues by remember { mutableStateOf<List<String>?>(null) }
    fun readImport(read: suspend () -> String) {
        scope.launch {
            try {
                pendingImport = withContext(Dispatchers.IO) { TaskRepository(ctx).decodeTasks(read()) }
            } catch (e: Exception) {
                if (e is CancellationException) throw e
                vm.message("导入失败：${e.localizedMessage ?: "无法读取任务 JSON"}")
            }
        }
    }
    val filePicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) readImport {
            ctx.contentResolver.openInputStream(uri)?.bufferedReader()?.use { it.readText() }
                ?: error("无法读取所选文件")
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
                        } ?: error("无法写入所选文件")
                    }
                    vm.message("已导出任务到文件")
                } catch (e: Exception) {
                    if (e is CancellationException) throw e
                    vm.message("导出到文件失败：${e.localizedMessage ?: "无法写入"}")
                }
            }
        }
    }
    var checking by remember { mutableStateOf(false) }
    var updateResult by remember { mutableStateOf<UpdateChecker.Result?>(null) }
    var updating by remember { mutableStateOf(false) }
    var updateProgress by remember { mutableStateOf(0) }

    Box(Modifier.fillMaxSize().background(c.bg)) {
        Column(Modifier.fillMaxSize().imePadding()) {
            // top bar
            Row(Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                Text("设置", color = c.textPrimary, fontWeight = FontWeight.Bold, style = MaterialTheme.typography.headlineSmall)
            }
            Hairline()

            Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp)) {
                // ============= 可靠性自检 =============
                val reliability = remember(refresh) { ReliabilityAdvisor.checklist(ctx) }
                SettingsSection("可靠性自检") {
                    ReliabilitySummary(ctx, reliability)
                    reliability.forEach { item -> ReliabilityItemRow(ctx, item) }
                    InfoRow("强锁屏", if (readiness.isDeviceLocked) "已检测到强锁屏" else "当前未处于强锁屏")
                    Text("强锁屏会阻挡后台打开外部 App。厂商的自启动 / 后台弹窗 / 省电策略无公开接口，状态只能标注「需手动确认」，请按提示逐项核对。",
                        Modifier.padding(16.dp), color = c.textSecondary, style = MaterialTheme.typography.bodySmall)
                }
                Spacer(Modifier.height(16.dp))
                SettingsSection("辅助权限") {
                    PermissionRow(ctx, Permissions.Perm.POST_NOTIF, refreshKey = refresh)
                    ActionRow(Icons.Outlined.Notifications, "测试本地通知",
                        if (testingNotification) "正在发送…" else "发送一条测试通知") {
                        if (!testingNotification) {
                            testingNotification = true
                            scope.launch {
                                try {
                                    val result = CoreActions.runSingleAction(ctx, Action.notify("AutoPilot 本地通知测试"))
                                    vm.message("本地通知${result.status.displayName()}" +
                                        if (result.detail.isNotBlank()) "：${result.detail}" else "")
                                } finally { testingNotification = false }
                            }
                        }
                    }
                    ActionRow(Icons.Outlined.Description, "生成诊断包", "生成设备状态及滚动日志，打开系统分享") {
                        scope.launch { exportDiagnostics(ctx, vm, share = true) }
                    }
                }
                Spacer(Modifier.height(16.dp))

                // ============= 通用 =============
                SettingsSection("通用") {
                    ToggleRow("开机自启", "重启后自动恢复所有任务", store.autoStartOnBoot) { store.autoStartOnBoot = it }
                    ToggleRow("新任务默认启用", "新建任务时默认开启", store.newTaskEnabledByDefault) { store.newTaskEnabledByDefault = it }
                    ToggleRow(
                        "事件触发监听",
                        "存在事件任务时前台监听（耗电略增，可靠性低于时间触发）",
                        store.eventMonitorEnabled,
                    ) {
                        store.eventMonitorEnabled = it
                        runCatching {
                            if (it && TaskRepository(ctx).load().any { t -> t.triggerType == TriggerType.EVENT })
                                EventMonitorService.start(ctx)
                            else EventMonitorService.stop(ctx)
                        }
                    }
                    ThemeModeRow(ctx)
                    val tileName = remember(tileTaskId, refresh) {
                        if (tileTaskId <= 0) null
                        else runCatching { TaskRepository(ctx).load().firstOrNull { it.id == tileTaskId }?.name }.getOrNull()
                    }
                    ActionRow(
                        Icons.Outlined.Widgets,
                        "快捷设置磁贴",
                        tileName?.let { "当前触发任务：$it" } ?: "未设置…用磁贴一键触发指定任务",
                    ) { tilePicker = true }
                }
                Spacer(Modifier.height(16.dp))

                // ============= HTTP 服务 =============
                SettingsSection("HTTP 控制服务") {
                    ToggleRow("随应用启动", "开启后立即启动服务，关闭后停止", httpAutoStart) {
                        httpAutoStart = it
                        store.httpAutoStart = it
                        if (it) HttpServerService.start(ctx) else HttpServerService.stop(ctx)
                    }
                    HttpPortRow(portText, { portText = it }, http.port != null || httpAutoStart) { port ->
                        store.httpPort = port
                        portText = port.toString()
                        if (http.port != null || httpAutoStart) HttpServerService.start(ctx)
                        else vm.message("端口已保存")
                    }
                    HttpTokenRow(
                        text = tokenText,
                        onChange = { tokenText = it },
                        onApply = { t -> store.httpToken = t; tokenText = t },
                    )
                    val activePort = http.port
                    InfoRow("服务状态", if (activePort == null) "已停止" else "监听端口 $activePort")
                    if (activePort != null) InfoRow("本机地址", ip?.let { "http://$it:$activePort" } ?: "无可用 IPv4 地址")
                    if (httpAutoStart) http.error?.let {
                        Text(it, Modifier.padding(16.dp), color = c.danger, style = MaterialTheme.typography.bodySmall)
                    }

                }
                Spacer(Modifier.height(16.dp))

                // ============= 通知 =============
                SettingsSection("通知") {
                    ToggleRow("任务执行时通知", "任务完成时发一条本地通知", store.notifyOnTaskRun) { store.notifyOnTaskRun = it }
                    ToggleRow("通知声音", "通知附带提示音", store.notifySound) { store.notifySound = it }
                }
                Spacer(Modifier.height(16.dp))

                // ============= 数据管理 =============
                SettingsSection("数据管理") {
                    ActionRow(Icons.Outlined.SaveAlt, "导出到文件", "保存为 autopilot-tasks-YYYYMMDD.json 文件，便于备份与迁移") {
                        exportFilePicker.launch("autopilot-tasks-" + formatTimestamp(System.currentTimeMillis(), "yyyyMMdd") + ".json")
                    }
                    ActionRow(Icons.Outlined.FileUpload, "导出任务", "将任务 JSON 复制到剪贴板") {
                        scope.launch {
                            try {
                                val tasks = withContext(Dispatchers.IO) { TaskRepository(ctx).load() }
                                copyText(ctx, "AutoPilot 任务", taskExportJson.encodeToString(tasks))
                                vm.message("已复制任务 JSON")
                            } catch (e: Exception) {
                                if (e is CancellationException) throw e
                                vm.message("导出任务失败")
                            }
                        }
                    }
                    ActionRow(Icons.Outlined.FileDownload, "导入任务", "从文件或剪贴板读取 JSON") {
                        if (!importing) importSource = true
                    }
                    ActionRow(Icons.Outlined.DeleteSweep, "清空所有任务", "取消已安排的闹钟并移除任务", danger = true) {
                        clearTasks = true
                    }
                    ToggleRow("自动备份（本机）", "任务变更或每日首次打开时自动备份，仅存本机", store.autoBackup) { store.autoBackup = it }
                    InfoRow(
                        "上次备份",
                        remember(backupTick) { BackupManager(ctx).lastBackupTime() }
                            ?.let { formatTimestamp(it, "MM-dd HH:mm") } ?: "暂无",
                    )
                    ActionRow(Icons.Outlined.FileDownload, "立即备份", "手动生成本机备份") {
                        scope.launch {
                            withContext(Dispatchers.IO) { BackupManager(ctx).backup(TaskRepository(ctx).load()) }
                            backupTick++
                            vm.message("已备份")
                        }
                    }
                    ActionRow(Icons.Outlined.FolderOpen, "从备份恢复", "选择本机备份，恢复前做体检") {
                        scope.launch {
                            val list = withContext(Dispatchers.IO) { BackupManager(ctx).listBackups() }
                            if (list.isEmpty()) vm.message("暂无备份") else backupChoices = list
                        }
                    }
                }
                Spacer(Modifier.height(16.dp))

                // ============= 版本更新 =============
                SettingsSection("版本更新") {
                    ToggleRow("启动时自动检查", "打开 App 时在后台检查新版本", store.autoCheckUpdate) { store.autoCheckUpdate = it }
                    ActionRow(Icons.Outlined.SystemUpdate, if (checking) "检查中…" else "检查更新", "查询 GitHub 最新版本") {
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
                                if (r.error != null) {
                                    Text("检查失败：${r.error}", color = c.danger, style = MaterialTheme.typography.bodySmall)
                                } else if (r.hasUpdate) {
                                    Text("发现新版本 v${r.latestVersion}（当前 v${r.currentVersion}）", color = c.accent, fontWeight = FontWeight.Medium)
                                    TextButton(enabled = !updating, onClick = {
                                        if (BuildConfig.SELF_UPDATE && r.apkUrl.isNotBlank()) {
                                            if (!io.github.simon1uo.autopilot.engine.AppUpdater.canInstall(ctx)) {
                                                io.github.simon1uo.autopilot.engine.AppUpdater.openInstallPermission(ctx)
                                                android.widget.Toast.makeText(ctx, "请允许「安装未知应用」后重试", android.widget.Toast.LENGTH_LONG).show()
                                            } else {
                                                updating = true
                                                scope.launch {
                                                    runCatching { io.github.simon1uo.autopilot.engine.AppUpdater.downloadAndInstall(ctx, r.apkUrl, r.apkSha256) { updateProgress = it } }
                                                        .onFailure { android.widget.Toast.makeText(ctx, "更新失败：${it.message}", android.widget.Toast.LENGTH_LONG).show() }
                                                    updating = false
                                                }
                                            }
                                        } else {
                                            runCatching { ctx.startActivity(Intent(Intent.ACTION_VIEW, android.net.Uri.parse(if (r.releaseUrl.isNotBlank()) r.releaseUrl else "https://github.com/simon1uo/AutoPilot/releases")).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
                                        }
                                    }) { Text(if (updating) "更新中 $updateProgress%" else if (BuildConfig.SELF_UPDATE && r.apkUrl.isNotBlank()) "立即更新" else "前往下载", color = c.accent) }
                                } else {
                                    Text("已是最新版本 v${r.currentVersion}", color = c.textSecondary, style = MaterialTheme.typography.bodySmall)
                                }
                            }
                        }
                    }
                }
                Spacer(Modifier.height(16.dp))

                // ============= 关于 =============
                SettingsSection("关于") {
                    InfoRow("版本", "v${BuildConfig.VERSION_NAME} (build ${BuildConfig.VERSION_CODE})")
                    InfoRow("构建类型", BuildConfig.BUILD_TYPE)
                    ActionRow(Icons.Outlined.PrivacyTip, "隐私政策", "本 App 不收集任何数据") { onShowPrivacy() }
                    ActionRow(Icons.Outlined.Description, "开源许可", "第三方库许可声明") { onShowLicenses() }
                    ActionRow(Icons.Outlined.Code, "开源地址", "github.com/simon1uo/AutoPilot") {
                        runCatching { ctx.startActivity(Intent(Intent.ACTION_VIEW, android.net.Uri.parse("https://github.com/simon1uo/AutoPilot")).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
                    }
                }
                Spacer(Modifier.height(40.dp))
            }
        }
    }
    if (importSource) AlertDialog(
        onDismissRequest = { importSource = false },
        title = { Text("选择任务 JSON 来源") },
        confirmButton = {
            TextButton(onClick = { importSource = false; filePicker.launch(arrayOf("application/json", "text/plain", "application/octet-stream")) }) {
                Text("选择文件")
            }
        },
        dismissButton = {
            TextButton(onClick = {
                importSource = false
                val clip = ctx.getSystemService(ClipboardManager::class.java)
                val text = clip.primaryClip?.getItemAt(0)?.coerceToText(ctx)?.toString()
                if (text.isNullOrBlank()) vm.message("剪贴板没有任务 JSON")
                else readImport { text }
            }) { Text("从剪贴板读取") }
        },
    )
    pendingImport?.let { tasks ->
        AlertDialog(
            onDismissRequest = { if (!importing) pendingImport = null },
            title = { Text("导入 ${tasks.size} 个任务") },
            text = { Text("追加会为导入任务生成新 ID。覆盖会移除现有任务并取消原有闹钟。") },
            confirmButton = {
                TextButton(enabled = !importing, onClick = {
                    importing = true
                    vm.importTasks(tasks, append = true) { importing = false; pendingImport = null }
                }) { Text("追加合并") }
            },
            dismissButton = {
                TextButton(enabled = !importing, onClick = {
                    importing = true
                    vm.importTasks(tasks, append = false) { importing = false; pendingImport = null }
                }) { Text("覆盖全部", color = c.danger) }
            },
        )
    }
    if (clearTasks) AlertDialog(
        onDismissRequest = { clearTasks = false },
        title = { Text("清空所有任务？") },
        text = { Text("所有任务及其系统闹钟都会移除，历史记录仍保留。") },
        confirmButton = { TextButton(onClick = { clearTasks = false; vm.clearTasks() }) { Text("清空任务", color = c.danger) } },
        dismissButton = { TextButton(onClick = { clearTasks = false }) { Text("取消") } },
    )
    if (tilePicker) {
        val tileTasks = remember(tilePicker) { TaskRepository(ctx).load() }
        AlertDialog(
            onDismissRequest = { tilePicker = false },
            title = { Text("选择磁贴触发的任务") },
            text = {
                Column(Modifier.heightIn(max = 360.dp).verticalScroll(rememberScrollState())) {
                    if (tileTasks.isEmpty()) {
                        Text("暂无任务，请先创建任务", color = c.textTertiary, style = MaterialTheme.typography.bodySmall)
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
                                        if (t.enabled) "已启用" else "已停用",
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
                }) { Text("清除", color = c.danger) }
            },
            dismissButton = { TextButton(onClick = { tilePicker = false }) { Text("取消") } },
        )
    }
    backupChoices?.let { list ->
        AlertDialog(
            onDismissRequest = { backupChoices = null },
            title = { Text("选择备份（${list.size} 份）") },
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
                                Text("${entry.count} 个任务", color = c.textTertiary, style = MaterialTheme.typography.labelSmall)
                            }
                            Icon(Icons.Outlined.ChevronRight, null, tint = c.textTertiary, modifier = Modifier.size(18.dp))
                        }
                    }
                }
            },
            confirmButton = { TextButton(onClick = { backupChoices = null }) { Text("取消") } },
        )
    }
    restoreTasks?.let { tasks ->
        val issues = restoreIssues ?: emptyList()
        val appIssues = issues.filter { it.contains("未安装") }
        val permIssues = issues.filterNot { it.contains("未安装") }
        AlertDialog(
            onDismissRequest = { restoreTasks = null; restoreIssues = null },
            title = { Text("恢复前体检") },
            text = {
                Column(Modifier.heightIn(max = 360.dp).verticalScroll(rememberScrollState())) {
                    Text("任务数：${tasks.size}", color = c.textPrimary, fontWeight = FontWeight.Medium)
                    Spacer(Modifier.height(8.dp))
                    Text("缺失 App（${appIssues.size}）", color = c.textSecondary, style = MaterialTheme.typography.labelMedium)
                    if (appIssues.isEmpty()) Text("未发现", color = c.textTertiary, style = MaterialTheme.typography.bodySmall)
                    else appIssues.forEach { Text("• $it", color = c.textTertiary, style = MaterialTheme.typography.bodySmall) }
                    Spacer(Modifier.height(8.dp))
                    Text("缺失权限项（${permIssues.size}）", color = c.textSecondary, style = MaterialTheme.typography.labelMedium)
                    if (permIssues.isEmpty()) Text("未发现", color = c.textTertiary, style = MaterialTheme.typography.bodySmall)
                    else permIssues.forEach { Text("• $it", color = c.textTertiary, style = MaterialTheme.typography.bodySmall) }
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    vm.importTasks(tasks, append = false, onFinished = {})
                    backupTick++
                    vm.message("已从备份恢复 ${tasks.size} 个任务")
                    restoreTasks = null
                    restoreIssues = null
                }) { Text("恢复") }
            },
            dismissButton = { TextButton(onClick = { restoreTasks = null; restoreIssues = null }) { Text("取消") } },
        )
    }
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

@Composable
fun SettingsSection(title: String, content: @Composable ColumnScope.() -> Unit) {
    val c = LocalAutoColors.current
    Text(title, color = c.textTertiary, fontWeight = FontWeight.SemiBold, style = MaterialTheme.typography.labelMedium,
        modifier = Modifier.padding(start = 4.dp, bottom = 8.dp))
    Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(18.dp)).background(c.card)) {
        content()
    }
}

@Composable
fun PermissionRow(ctx: Context, perm: Permissions.Perm, refreshKey: Int) {
    val c = LocalAutoColors.current
    val relevant = remember(refreshKey) { Permissions.isRelevant(ctx, perm) }
    val granted = remember(refreshKey) { Permissions.isGranted(ctx, perm) }
    Row(
        Modifier.fillMaxWidth().clickable(enabled = relevant) { Permissions.openSettingsFor(ctx, perm) }
            .padding(horizontal = 16.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(perm.title, color = c.textPrimary, fontWeight = FontWeight.Medium)
            Text(perm.desc, color = c.textTertiary, style = MaterialTheme.typography.labelSmall)
        }
        if (!relevant) {
            Pill("不适用", bg = c.cardHigh, fg = c.textTertiary)
        } else if (granted) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Outlined.CheckCircle, null, tint = c.accent, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(4.dp))
                Text("已授权", color = c.accent, style = MaterialTheme.typography.labelMedium)
            }
        } else {
            Pill("去授权", bg = c.accent, fg = c.bg)
        }
    }
    Hairline()
}

@Composable
fun ToggleRow(title: String, desc: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    val c = LocalAutoColors.current
    Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(title, color = c.textPrimary, fontWeight = FontWeight.Medium)
            Text(desc, color = c.textTertiary, style = MaterialTheme.typography.labelSmall)
        }
        Switch(checked = checked, onCheckedChange = onChange, colors = SwitchDefaults.colors(
            checkedThumbColor = c.bg, checkedTrackColor = c.accent,
            uncheckedThumbColor = c.textTertiary, uncheckedTrackColor = c.cardHigh,
        ))
    }
    Hairline()
}

@Composable
fun InfoRow(title: String, value: String) {
    val c = LocalAutoColors.current
    Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 14.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(title, color = c.textPrimary, fontWeight = FontWeight.Medium, modifier = Modifier.weight(1f))
        Text(value, color = c.textSecondary, style = MaterialTheme.typography.bodySmall)
    }
    Hairline()
}

@Composable
fun ActionRow(icon: ImageVector, title: String, desc: String, danger: Boolean = false, onClick: () -> Unit) {
    val c = LocalAutoColors.current
    Row(Modifier.fillMaxWidth().clickable { onClick() }.padding(horizontal = 16.dp, vertical = 14.dp), verticalAlignment = Alignment.CenterVertically) {
        Icon(icon, null, tint = if (danger) c.danger else c.textSecondary, modifier = Modifier.size(20.dp))
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(title, color = if (danger) c.danger else c.textPrimary, fontWeight = FontWeight.Medium)
            Text(desc, color = c.textTertiary, style = MaterialTheme.typography.labelSmall)
        }
        Icon(Icons.Outlined.ChevronRight, null, tint = c.textTertiary, modifier = Modifier.size(18.dp))
    }
    Hairline()
}

@Composable
private fun HttpPortRow(text: String, onChange: (String) -> Unit, willRestart: Boolean, onApply: (Int) -> Unit) {
    val port = text.toIntOrNull()?.takeIf { it in 1024..65535 }
    Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 10.dp)) {
        OutlinedTextField(
            value = text, onValueChange = { onChange(it.filter(Char::isDigit).take(5)) },
            modifier = Modifier.fillMaxWidth(), label = { Text("监听端口") },
            isError = port == null, supportingText = { Text("可用范围 1024–65535") },
            singleLine = true, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
        )
        TextButton(onClick = { port?.let(onApply) }, enabled = port != null) {
            Text(if (willRestart) "立即应用端口" else "保存端口")
        }
    }
    Hairline()
}

@Composable
private fun HttpTokenRow(text: String, onChange: (String) -> Unit, onApply: (String) -> Unit) {
    Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 10.dp)) {
        OutlinedTextField(
            value = text, onValueChange = onChange,
            modifier = Modifier.fillMaxWidth(), label = { Text("访问令牌（可选）") },
            supportingText = { Text("留空则不校验；设置后请请求头带 Authorization: Bearer <token>") },
            singleLine = true,
        )
        Row(verticalAlignment = Alignment.CenterVertically) {
            TextButton(onClick = { onApply(text) }) { Text("保存令牌") }
            TextButton(onClick = {
                val generated = randomToken()
                onChange(generated)
                onApply(generated)
            }) { Text("生成随机令牌") }
        }
    }
    Hairline()
}

/** 生成 16 字节随机令牌的 hex 表示，降低弱口令概率。 */
private fun randomToken(): String {
    val bytes = ByteArray(16)
    SecureRandom().nextBytes(bytes)
    return bytes.joinToString("") { "%02x".format(it.toInt() and 0xFF) }
}

/** 主题模式四档分段控件，点完立即全局生效 */
@Composable
fun ThemeModeRow(ctx: Context) {
    val c = LocalAutoColors.current
    val current = ThemeState.mode
    val options = listOf(
        "dark" to "深色",
        "amoled" to "纯黑",
        "light" to "浅色",
        "system" to "跟随系统",
    )
    Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp)) {
        Text("主题", color = c.textPrimary, fontWeight = FontWeight.Medium)
        Text("选择 App 的外观模式，点击即时生效", color = c.textTertiary, style = MaterialTheme.typography.labelSmall)
        Spacer(Modifier.height(10.dp))
        Row(
            Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(c.cardHigh).padding(4.dp),
            horizontalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            options.forEach { (value, label) ->
                val selected = current == value
                Box(
                    Modifier.weight(1f).clip(RoundedCornerShape(11.dp))
                        .background(if (selected) c.accent else androidx.compose.ui.graphics.Color.Transparent)
                        .clickable { if (!selected) ThemeState.set(ctx, value) }
                        .padding(vertical = 9.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        label,
                        color = if (selected) c.onAccent else c.textSecondary,
                        fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                        fontSize = 13.sp,
                    )
                }
            }
        }
    }
    Hairline()
}
@Composable
private fun ReliabilitySummary(ctx: Context, items: List<ReliabilityAdvisor.CheckItem>) {
    val c = LocalAutoColors.current
    val need = items.count { it.status == ReliabilityAdvisor.Status.NEED_ACTION }
    val unknown = items.count { it.status == ReliabilityAdvisor.Status.UNKNOWN }
    val warn = statusColor(StepStatus.RESTRICTED)
    val summary = when {
        need > 0 && unknown > 0 -> "$need 项待处理 · $unknown 项需手动确认"
        need > 0 -> "$need 项待处理"
        unknown > 0 -> "可查项已就绪 · $unknown 项需手动确认"
        else -> "全部就绪"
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
            Text("按提示逐项授权，降低「定时不跑」的风险", color = c.textTertiary, style = MaterialTheme.typography.labelSmall)
        }
        if (need > 0 || unknown > 0) {
            TextButton(onClick = {
                items.filter { it.status != ReliabilityAdvisor.Status.OK }
                    .forEach { ReliabilityAdvisor.openSettings(ctx, it.key) }
            }) { Text("全部去授权", color = c.accent) }
        }
    }
    Hairline()
}

@Composable
private fun ReliabilityItemRow(ctx: Context, item: ReliabilityAdvisor.CheckItem) {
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
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(item.title, color = c.textPrimary, fontWeight = FontWeight.Medium)
                if (item.status == ReliabilityAdvisor.Status.UNKNOWN) {
                    Spacer(Modifier.width(6.dp))
                    Pill("部分机型需手动确认", bg = c.cardHigh, fg = c.textTertiary)
                }
            }
            Text(item.desc, color = c.textTertiary, style = MaterialTheme.typography.labelSmall)
        }
        if (item.status != ReliabilityAdvisor.Status.OK) {
            TextButton(onClick = { ReliabilityAdvisor.openSettings(ctx, item.key) }) { Text("去设置", color = c.accent) }
        }
    }
    Hairline()
}

