package io.github.simon1uo.autopilot.ui

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.simon1uo.autopilot.engine.Permissions
import io.github.simon1uo.autopilot.engine.ReliabilityAdvisor
import io.github.simon1uo.autopilot.data.RuntimeStateRepository
import io.github.simon1uo.autopilot.data.SettingsStore
import io.github.simon1uo.autopilot.data.TaskRecipe
import io.github.simon1uo.autopilot.model.Action
import io.github.simon1uo.autopilot.model.HistoryEntry
import io.github.simon1uo.autopilot.model.StepStatus
import io.github.simon1uo.autopilot.model.Task
import io.github.simon1uo.autopilot.ui.theme.*

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun TaskListScreen(
    vm: TaskViewModel,
    onNew: (Task) -> Unit,
    onEdit: (Task) -> Unit,
    onOpenSettings: () -> Unit = {},
    onOpenHistory: (Long) -> Unit,
) {
    val tasks by vm.tasks.collectAsStateWithLifecycle()
    val listState = androidx.compose.foundation.lazy.rememberLazyListState()
    val latest by vm.latestHistoryByTask.collectAsStateWithLifecycle()
    val running by vm.runningTaskId.collectAsStateWithLifecycle()
    val leaks by vm.leaks.collectAsStateWithLifecycle()
    val ctx = LocalContext.current
    val c = LocalAutoColors.current

    // 搜索 & 筛选 & 批量
    var query by rememberSaveable { mutableStateOf("") }
    var showFilter by rememberSaveable { mutableStateOf(false) }
    var showOnlyEnabled by rememberSaveable { mutableStateOf(false) }
    val allTags = remember(tasks) { tasks.flatMap { it.tags }.distinct() }
    var selectedTag by rememberSaveable { mutableStateOf<String?>(null) }
    var selectionMode by remember { mutableStateOf(false) }
    val selected = remember { mutableStateListOf<Long>() }
    var refreshing by remember { mutableStateOf(false) }
    var showTemplates by remember { mutableStateOf(false) }
    var leakDialog by remember { mutableStateOf<RuntimeStateRepository.Leak?>(null) }
    var readiness by remember { mutableStateOf(Permissions.readUnattendedReadiness(ctx)) }
    LifecycleResumeEffect(ctx) {
        readiness = Permissions.readUnattendedReadiness(ctx)
        onPauseOrDispose {}
    }
    val scope = rememberCoroutineScope()

    // 分享配方：点击「分享配方」后暂存任务，交由系统文件选择器写出 JSON
    var recipeTask by remember { mutableStateOf<Task?>(null) }
    val recipeLauncher = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { uri ->
        uri?.let { u ->
            recipeTask?.let { t ->
                scope.launch {
                    runCatching {
                        withContext(Dispatchers.IO) {
                            ctx.contentResolver.openOutputStream(u)?.use { os -> os.write(TaskRecipe.encode(t).toByteArray()) }
                        }
                    }
                }
            }
        }
        recipeTask = null
    }

    val filtered = remember(tasks, query, showOnlyEnabled, selectedTag) {
        tasks.filter { t ->
            (query.isBlank() || t.name.contains(query, true) || t.actions.any { it.appLabel.contains(query, true) }) &&
            (!showOnlyEnabled || t.enabled) &&
            (selectedTag.let { tag -> tag == null || t.tags.contains(tag) })
        }
    }

    fun doRefresh() {
        scope.launch {
            refreshing = true
            vm.reloadAll().join()
            readiness = Permissions.readUnattendedReadiness(ctx)
            refreshing = false
        }
    }

    Box(Modifier.fillMaxSize().background(c.bg)) {
        Column(Modifier.fillMaxSize().imePadding()) {
            // ===== Header =====
            Row(Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 16.dp), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("AutoPilot", color = c.textPrimary, fontSize = 28.sp, fontWeight = FontWeight.Black)
                    Text(
                        if (tasks.isEmpty()) "还没有任务" else "共 ${tasks.size} 个任务" + if (filtered.size != tasks.size) " · 筛选出 ${filtered.size}" else "",
                        color = c.textTertiary, style = MaterialTheme.typography.bodySmall,
                    )
                }
                IconButton(onClick = {
                    selectionMode = !selectionMode
                    if (!selectionMode) selected.clear()
                }) {
                    Icon(
                        if (selectionMode) Icons.Outlined.Close else Icons.Outlined.Checklist,
                        "选择", tint = if (selectionMode) c.accent else c.textSecondary,
                    )
                }
            }

            // ===== Search bar（紧凑胶囊 + 可展开筛选）=====
            if (tasks.isNotEmpty()) {
                Row(
                    Modifier.fillMaxWidth().padding(horizontal = 20.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    CompactSearchField(
                        value = query, onChange = { query = it },
                        modifier = Modifier.weight(1f),
                    )
                    // 筛选开关（圆形图标钮）
                    Box(
                        Modifier.size(48.dp).clip(RoundedCornerShape(50))
                            .background(if (showFilter || showOnlyEnabled) c.accent else c.card)
                            .clickable { showFilter = !showFilter },
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(
                            Icons.Outlined.FilterList, "筛选",
                            tint = if (showFilter || showOnlyEnabled) c.onAccent else c.textSecondary,
                            modifier = Modifier.size(20.dp),
                        )
                    }
                }
                AnimatedVisibility(visible = showFilter) {
                    Row(
                        Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 8.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        FilterChip(
                            selected = showOnlyEnabled, onClick = { showOnlyEnabled = !showOnlyEnabled },
                            label = { Text("仅启用", fontSize = 12.sp) },
                            colors = FilterChipDefaults.filterChipColors(
                                selectedContainerColor = c.accent, selectedLabelColor = c.onAccent,
                                containerColor = c.card, labelColor = c.textSecondary,
                            ),
                        )
                        if (showOnlyEnabled || query.isNotBlank()) {
                            FilterChip(
                                selected = false, onClick = { showOnlyEnabled = false; query = "" },
                                label = { Text("清除", fontSize = 12.sp) },
                                colors = FilterChipDefaults.filterChipColors(
                                    containerColor = c.card, labelColor = c.textSecondary,
                                ),
                            )
                        }
                    }
                }
                if (allTags.isNotEmpty()) {
                    FlowRow(
                        Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 4.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        FilterChip(
                            selected = selectedTag == null,
                            onClick = { selectedTag = null },
                            label = { Text("全部", fontSize = 12.sp) },
                            colors = FilterChipDefaults.filterChipColors(
                                selectedContainerColor = c.accent, selectedLabelColor = c.onAccent,
                                containerColor = c.card, labelColor = c.textSecondary,
                            ),
                        )
                        allTags.forEach { tag ->
                            FilterChip(
                                selected = selectedTag == tag,
                                onClick = { selectedTag = if (selectedTag == tag) null else tag },
                                label = { Text(tag, fontSize = 12.sp) },
                                colors = FilterChipDefaults.filterChipColors(
                                    selectedContainerColor = c.accent, selectedLabelColor = c.onAccent,
                                    containerColor = c.card, labelColor = c.textSecondary,
                                ),
                            )
                        }
                    }
                }
                Spacer(Modifier.height(8.dp))
            }

            ReadinessCard(readiness, onOpenSettings)

            // ===== 批量操作条 =====
            if (selectionMode) {
                Row(
                    Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 6.dp)
                        .clip(RoundedCornerShape(14.dp)).background(c.cardHigh).padding(horizontal = 12.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text("已选 ${selected.size}", color = c.accent, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
                    TextButton(onClick = { vm.setEnabledMany(selected.toSet(), true); selected.clear() }, enabled = selected.isNotEmpty()) { Text("启用", color = c.accent) }
                    TextButton(onClick = { vm.setEnabledMany(selected.toSet(), false); selected.clear() }, enabled = selected.isNotEmpty()) { Text("停用", color = c.textSecondary) }
                    TextButton(enabled = selected.isNotEmpty(), onClick = { vm.deleteMany(selected.toSet()); selected.clear(); selectionMode = false }) { Text("删除", color = c.danger) }
                }
            }

            // ===== List =====
            if (tasks.isEmpty()) {
                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Icon(Icons.Outlined.Bolt, null, tint = c.accent.copy(alpha = 0.7f), modifier = Modifier.size(56.dp))
                        Spacer(Modifier.height(16.dp))
                        Text("开始创建第一个自动化任务", color = c.textSecondary, fontWeight = FontWeight.Medium)
                        Spacer(Modifier.height(4.dp))
                        Text("右下角 + 新建任务", color = c.textTertiary, style = MaterialTheme.typography.bodySmall)
                    }
                }
            } else {
                PullToRefreshBox(
                    isRefreshing = refreshing, onRefresh = { doRefresh() },
                    modifier = Modifier.fillMaxSize(),
                ) {
                    LazyColumn(
                        Modifier.fillMaxSize(), state = listState,
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                        contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = 8.dp, bottom = 120.dp),
                    ) {
                        items(filtered.size, key = { filtered[it].id }) { i ->
                            val task = filtered[i]
                            TaskCard(
                                task = task, latest = latest[task.id], running = running == task.id,
                                onHistory = { onOpenHistory(task.id) },
                                nextText = if (task.enabled) vm.nextTimeText(task) else "已停用",
                                selectionMode = selectionMode,
                                selected = selected.contains(task.id),
                                onToggleSelect = {
                                    if (selected.contains(task.id)) selected.remove(task.id) else selected.add(task.id)
                                },
                                onToggle = { vm.toggle(task) },
                                onClick = { if (selectionMode) { if (selected.contains(task.id)) selected.remove(task.id) else selected.add(task.id) } else onEdit(task) },
                                onTrigger = { vm.triggerNow(task) },
                                onDelete = { vm.deleteMany(setOf(task.id)) },
                                onClone = { vm.clone(task) },
                                onShareRecipe = { recipeTask = task; recipeLauncher.launch("autopilot-recipe-" + task.name + ".json") },
                                leak = leaks[task.id],
                                onShowLeak = { leakDialog = leaks[task.id] },
                            )
                        }
                    }
                }
            }
        }

        if (!selectionMode) {
            ExtendedFloatingActionButton(
                onClick = { showTemplates = true },
                modifier = Modifier.align(Alignment.BottomEnd).padding(20.dp),
                containerColor = c.accent, contentColor = c.onAccent, shape = RoundedCornerShape(20.dp),
                icon = { Icon(Icons.Default.Add, null, tint = c.onAccent) },
                text = { Text("新建任务", fontWeight = FontWeight.Bold, color = c.onAccent) },
            )
        }
    }
    if (showTemplates) {
        val enabled = SettingsStore(ctx).newTaskEnabledByDefault
        AlertDialog(
            onDismissRequest = { showTemplates = false },
            title = { Text("选择任务模板") },
            text = {
                Column {
                    val templates = listOf(
                        Triple("定时亮屏开 App", "点亮屏幕后启动指定 App", listOf(Action.wake(), Action.launch(""))),
                        Triple("定时音量提醒", "设置媒体音量并发送通知", listOf(Action.volume(), Action.notify())),
                        Triple("睡前勿扰", "开启勿扰并调低音量", listOf(Action.dnd(true), Action.volume(20))),
                        Triple("上班连WiFi提醒", "发送一条通知", listOf(Action.notify("已连接办公 WiFi"))),
                        Triple("工作日闹钟", "唤醒屏幕并打开 App", listOf(Action.wake(), Action.launch(""))),
                        Triple("空白任务", "从空动作序列开始", emptyList()),
                    )
                    templates.forEach { (title, description, actions) ->
                        ListItem(
                            headlineContent = { Text(title) },
                            supportingContent = { Text(description) },
                            modifier = Modifier.clickable {
                                showTemplates = false
                                onNew(Task(name = if (actions.isEmpty()) "新任务" else title, enabled = enabled, actions = actions))
                            },
                            colors = ListItemDefaults.colors(containerColor = androidx.compose.ui.graphics.Color.Transparent),
                        )
                    }
                }
            },
            confirmButton = { TextButton(onClick = { showTemplates = false }) { Text("取消") } },
        )
    }
    leakDialog?.let { leak ->
        AlertDialog(
            onDismissRequest = { leakDialog = null },
            title = { Text("疑似漏跑") },
            text = {
                Column {
                    Text("计划时间：" + formatTimestamp(leak.scheduledFor, "MM-dd HH:mm"))
                    Spacer(Modifier.height(8.dp))
                    Text("可能原因：")
                    leak.reasons.forEach { reason ->
                        Text("· " + reason, style = MaterialTheme.typography.bodySmall)
                    }
                    Spacer(Modifier.height(8.dp))
                    Text(
                        "应用未运行时无法检测，仅打开/下拉刷新时回看，非实时守护。",
                        style = MaterialTheme.typography.bodySmall, color = c.textTertiary,
                    )
                }
            },
            confirmButton = { TextButton(onClick = { leakDialog = null; onOpenSettings() }) { Text("去自检") } },
            dismissButton = { TextButton(onClick = { leakDialog = null }) { Text("知道了") } },
        )
    }
}

/** 紧凑胶囊搜索框：小号字、约 44dp 高 */
@Composable
fun CompactSearchField(
    value: String, onChange: (String) -> Unit, modifier: Modifier = Modifier, placeholder: String = "搜索任务或应用",
) {
    val c = LocalAutoColors.current
    OutlinedTextField(
        value = value, onValueChange = onChange,
        modifier = modifier.heightIn(min = 52.dp),
        placeholder = { Text(placeholder, color = c.textTertiary, style = MaterialTheme.typography.bodySmall) },
        leadingIcon = { Icon(Icons.Outlined.Search, null, tint = c.textTertiary, modifier = Modifier.size(18.dp)) },
        trailingIcon = {
            if (value.isNotEmpty()) IconButton(onClick = { onChange("") }, modifier = Modifier.size(32.dp)) {
                Icon(Icons.Outlined.Close, "清除", tint = c.textTertiary, modifier = Modifier.size(16.dp))
            }
        },
        singleLine = true,
        textStyle = MaterialTheme.typography.bodyMedium.copy(color = c.textPrimary),
        shape = RoundedCornerShape(50),
        colors = OutlinedTextFieldDefaults.colors(
            focusedContainerColor = c.card, unfocusedContainerColor = c.card,
            focusedBorderColor = c.accent, unfocusedBorderColor = c.hairline,
            focusedTextColor = c.textPrimary, unfocusedTextColor = c.textPrimary, cursorColor = c.accent,
        ),
    )
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ReadinessCard(readiness: io.github.simon1uo.autopilot.engine.UnattendedReadiness, onSettings: () -> Unit) {
    val c = LocalAutoColors.current
    val ctx = LocalContext.current
    val items = remember(readiness) { ReliabilityAdvisor.checklist(ctx) }
    val actionable = items.filter { it.status == ReliabilityAdvisor.Status.NEED_ACTION }
    val unknown = items.count { it.status == ReliabilityAdvisor.Status.UNKNOWN }
    val warn = statusColor(io.github.simon1uo.autopilot.model.StepStatus.RESTRICTED)
    Column(Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 6.dp)
        .clip(RoundedCornerShape(14.dp)).background(c.card).padding(horizontal = 12.dp, vertical = 4.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("无人值守就绪度", Modifier.weight(1f), color = c.textPrimary, fontWeight = FontWeight.SemiBold)
            TextButton(onClick = onSettings) { Text("权限中心") }
        }
        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            if (actionable.isEmpty() && unknown == 0) {
                Pill("全部就绪", fg = c.textSecondary)
            }
            actionable.forEach { item ->
                FilterChip(
                    selected = false,
                    onClick = { if (!ReliabilityAdvisor.openSettings(ctx, item.key)) onSettings() },
                    label = { Text("${item.title} · 去授权", color = warn) },
                )
            }
            if (unknown > 0) {
                FilterChip(
                    selected = false,
                    onClick = { onSettings() },
                    label = { Text("$unknown 项厂商权限需确认", color = c.textSecondary) },
                )
            }
        }
        if (readiness.isDeviceLocked) {
            Text("设备处于强锁屏，后台打开外部 App 会受阻。",
                Modifier.padding(vertical = 8.dp), color = warn,
                style = MaterialTheme.typography.bodySmall)
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun TaskCard(
    task: Task, latest: HistoryEntry?, running: Boolean, onHistory: () -> Unit, nextText: String, selectionMode: Boolean, selected: Boolean,
    onToggleSelect: () -> Unit, onToggle: () -> Unit, onClick: () -> Unit,
    onTrigger: () -> Unit, onDelete: () -> Unit, onClone: () -> Unit,
    onShareRecipe: () -> Unit = {},
    leak: RuntimeStateRepository.Leak? = null, onShowLeak: () -> Unit = {},
    modifier: Modifier = Modifier,
) {
    val c = LocalAutoColors.current
    var menuOpen by remember { mutableStateOf(false) }
    Column(
        modifier.fillMaxWidth().clip(RoundedCornerShape(22.dp))
            .background(if (selected) c.cardHigh else c.card)
            .clickable { onClick() }.padding(18.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            if (selectionMode) {
                Checkbox(
                    checked = selected, onCheckedChange = { onToggleSelect() },
                    colors = CheckboxDefaults.colors(checkedColor = c.accent, uncheckedColor = c.textTertiary, checkmarkColor = c.onAccent),
                )
                Spacer(Modifier.width(4.dp))
            }
            Column(Modifier.weight(1f)) {
                Text(task.name, color = c.textPrimary, fontWeight = FontWeight.Bold, fontSize = 17.sp)
                Spacer(Modifier.height(3.dp))
                val onceTime = task.onceAt > 0
                val onceCompleted = onceTime && !task.enabled && task.onceAt <= System.currentTimeMillis()
                Text(
                    if (onceTime) "一次性 · " + formatTimestamp(task.onceAt, "MM-dd HH:mm")
                    else if (task.intervalMinutes > 0) task.timeText else "${task.timeText} · ${task.periodText()}",
                    color = c.accent, fontWeight = FontWeight.SemiBold, style = MaterialTheme.typography.bodyMedium,
                )
                val nowMs = System.currentTimeMillis()
                Text(
                    when {
                        task.pausedUntil > nowMs -> "已暂停至 " + formatTimestamp(task.pausedUntil, "MM-dd")
                        task.activeUntil > 0 && nowMs > task.activeUntil -> "已过期"
                        task.activeFrom > 0 && nowMs < task.activeFrom -> "未到生效日"
                        onceCompleted -> "已完成"
                        task.enabled -> "下次 $nextText"
                        else -> "已停用"
                    },
                    color = c.textSecondary, style = MaterialTheme.typography.bodySmall,
                )
                if (leak != null) {
                    Spacer(Modifier.height(6.dp))
                    Pill(
                        text = "疑似漏跑 · 计划 " + formatTimestamp(leak.scheduledFor, "MM-dd HH:mm"),
                        modifier = Modifier.clickable { onShowLeak() },
                        fg = statusColor(StepStatus.RESTRICTED),
                    )
                }
            }
            if (!selectionMode) NeonSwitch(task.enabled) { onToggle() }
        }
        Spacer(Modifier.height(12.dp))
        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            task.actions.take(3).forEach { a -> Pill(a.type.label) }
            if (task.actions.size > 3) Pill("+${task.actions.size - 3}")
        }
        if (!selectionMode) {
            if (running) {
                Row(Modifier.padding(top = 10.dp), verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    CircularProgressIndicator(Modifier.size(14.dp), color = c.accent, strokeWidth = 2.dp)
                    Text("正在执行", color = c.accent, style = MaterialTheme.typography.bodySmall)
                }
            }
            latest?.let { entry ->
                TextButton(onClick = onHistory) {
                    Text("上次 ${formatTimestamp(entry.startedAt, "HH:mm")} ${entry.resultStatus().displayName()}",
                        color = statusColor(entry.resultStatus()))
                }
            }
            Spacer(Modifier.height(6.dp))
            Hairline()
            Row(verticalAlignment = Alignment.CenterVertically) {
                TextButton(onClick = onTrigger) {
                    Icon(Icons.Outlined.PlayArrow, null, modifier = Modifier.size(20.dp))
                    Text("立即执行")
                }
                Spacer(Modifier.weight(1f))
                IconButton(onClick = onClone) { Icon(Icons.Outlined.ContentCopy, "复制", tint = c.textTertiary, modifier = Modifier.size(20.dp)) }
                Box {
                    IconButton(onClick = { menuOpen = true }) { Icon(Icons.Outlined.MoreVert, "更多操作", tint = c.textSecondary) }
                    DropdownMenu(menuOpen, { menuOpen = false }) {
                        DropdownMenuItem(text = { Text("查看任务日志") }, onClick = { menuOpen = false; onHistory() })
                        DropdownMenuItem(text = { Text("分享配方") }, onClick = { menuOpen = false; onShareRecipe() })
                        DropdownMenuItem(text = { Text("删除任务", color = c.danger) }, onClick = { menuOpen = false; onDelete() })
                    }
                }
            }
        }
    }
}

@Composable
fun NeonSwitch(checked: Boolean, onCheckedChange: (Boolean) -> Unit) {
    val c = LocalAutoColors.current
    Switch(checked = checked, onCheckedChange = onCheckedChange, colors = SwitchDefaults.colors(
        checkedThumbColor = c.onAccent, checkedTrackColor = c.accent,
        uncheckedThumbColor = c.textTertiary, uncheckedTrackColor = c.cardHigh, uncheckedBorderColor = c.hairline,
    ))
}


private fun Task.periodText(): String {
    if (isCnWorkday) return "中国工作日"
    if (isAlternating) return "大小周"
    val selected = (0..6).filter { daysOfWeek.getOrNull(it) == true }
    return when (selected) {
        (0..6).toList() -> "每天"
        (0..4).toList() -> "工作日"
        listOf(5, 6) -> "周末"
        emptyList<Int>() -> "未选星期"
        else -> "周" + selected.joinToString("、") { listOf("一", "二", "三", "四", "五", "六", "日")[it] }
    }
}
