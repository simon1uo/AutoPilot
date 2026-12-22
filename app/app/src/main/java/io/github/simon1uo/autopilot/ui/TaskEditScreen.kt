package io.github.simon1uo.autopilot.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.snapshots.SnapshotStateList
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.res.stringResource
import androidx.core.graphics.drawable.toBitmap
import io.github.simon1uo.autopilot.R
import io.github.simon1uo.autopilot.data.displayDetail
import io.github.simon1uo.autopilot.engine.CoreActions
import io.github.simon1uo.autopilot.engine.evaluate
import io.github.simon1uo.autopilot.engine.Scheduler
import io.github.simon1uo.autopilot.engine.HolidayCalendar
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.ZoneOffset
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.zIndex
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.selected
import io.github.simon1uo.autopilot.model.*
import io.github.simon1uo.autopilot.ui.theme.*

private data class AppEntry(val label: String, val pkg: String, val activity: String)

/** 动作列表行的稳定标识（增删时保持身份，避免 LazyColumn 复用错位） */
data class ActionItem(val uid: Long, val action: Action)

private var uidSeq = 0L
private fun nextUid(): Long = ++uidSeq

private fun List<Action>.toItems() = map { ActionItem(nextUid(), it) }.toMutableStateList()
private fun List<ActionItem>.toActions(): List<Action> = map { it.action }

private val actionItemsSaver = listSaver<SnapshotStateList<ActionItem>, String>(
    save = { items -> items.map { Json.encodeToString(it.action) } },
    restore = { saved -> saved.map { Json.decodeFromString<Action>(it) }.toItems() },
)

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun TaskEditScreen(
    initial: Task,
    isNew: Boolean,
    onSave: (Task, () -> Unit) -> Unit,
    onCancel: () -> Unit,
    active: Boolean = true,
) {
    val c = LocalAutoColors.current
    var name by rememberSaveable { mutableStateOf(initial.name) }
    val initialOnceZdt = if (initial.onceAt > 0) Instant.ofEpochMilli(initial.onceAt).atZone(ZoneId.systemDefault()) else null
    var hour by rememberSaveable { mutableStateOf(initialOnceZdt?.hour ?: initial.hour.coerceIn(0, 23)) }
    var minute by rememberSaveable { mutableStateOf(initialOnceZdt?.minute ?: initial.minute.coerceIn(0, 59)) }
    var days by rememberSaveable { mutableStateOf(List(7) { initial.daysOfWeek.getOrNull(it) == true }) }
    var intervalMode by rememberSaveable { mutableStateOf(initial.intervalMinutes > 0 && initial.onceAt <= 0L) }
    var onceMode by rememberSaveable { mutableStateOf(initial.onceAt > 0) }
    var onceEpochDay by rememberSaveable {
        mutableLongStateOf(
            if (initial.onceAt > 0) Instant.ofEpochMilli(initial.onceAt).atZone(ZoneId.systemDefault()).toLocalDate().toEpochDay()
            else LocalDate.now().toEpochDay()
        )
    }
    var intervalText by rememberSaveable { mutableStateOf(initial.intervalMinutes.takeIf { it > 0 }?.toString().orEmpty()) }
    val items = rememberSaveable(saver = actionItemsSaver) { initial.actions.toItems() }
    var expanded by rememberSaveable { mutableStateOf(false) }
    var retryCount by rememberSaveable { mutableIntStateOf(initial.retryCount) }
    var continueOnError by rememberSaveable { mutableStateOf(initial.continueOnError) }
    var wakeHold by rememberSaveable { mutableIntStateOf(initial.wakeHoldSeconds) }
    var periodIndex by rememberSaveable { mutableIntStateOf(initial.weekPeriod.ordinal.coerceIn(0, 2)) }
    var anchorEpochDay by rememberSaveable { mutableStateOf(initial.bigWeekAnchorEpochDay) }
    var randomWindow by rememberSaveable { mutableStateOf(initial.randomWindow) }
    var endHour by rememberSaveable { mutableIntStateOf(initial.windowEndHour) }
    var endMinute by rememberSaveable { mutableIntStateOf(initial.windowEndMinute) }
    var showEndPicker by remember { mutableStateOf(false) }
    var activeFromEpochDay by rememberSaveable {
        mutableLongStateOf(if (initial.activeFrom > 0) Instant.ofEpochMilli(initial.activeFrom).atZone(ZoneId.systemDefault()).toLocalDate().toEpochDay() else 0L)
    }
    var activeUntilEpochDay by rememberSaveable {
        mutableLongStateOf(if (initial.activeUntil > 0) Instant.ofEpochMilli(initial.activeUntil).atZone(ZoneId.systemDefault()).toLocalDate().toEpochDay() else 0L)
    }
    var pausedUntilEpochDay by rememberSaveable {
        mutableLongStateOf(if (initial.pausedUntil > 0) Instant.ofEpochMilli(initial.pausedUntil).atZone(ZoneId.systemDefault()).toLocalDate().toEpochDay() else 0L)
    }
    var showActiveFromPicker by remember { mutableStateOf(false) }
    var showActiveUntilPicker by remember { mutableStateOf(false) }
    var showPausedUntilPicker by remember { mutableStateOf(false) }
    var showDiscard by remember { mutableStateOf(false) }
    var saving by remember { mutableStateOf(false) }
    var validation by remember { mutableStateOf<String?>(null) }
    var eventTrigger by rememberSaveable { mutableStateOf(initial.triggerType == TriggerType.EVENT) }
    var eventType by rememberSaveable { mutableStateOf(initial.eventType ?: EventType.BOOT) }
    var thresholdText by rememberSaveable { mutableStateOf((if (initial.eventThreshold > 0) initial.eventThreshold else 20).toString()) }
    var showTimePicker by remember { mutableStateOf(false) }
    var showDatePicker by remember { mutableStateOf(false) }
    var showAddSheet by remember { mutableStateOf(false) }
    var editingUid by remember { mutableStateOf<Long?>(null) }
    val listState = rememberLazyListState()
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    var conditions by remember { mutableStateOf(initial.conditions) }
    var showConditionMenu by remember { mutableStateOf(false) }
    var trialRunning by remember { mutableStateOf(false) }
    var trialFailure by remember { mutableStateOf<String?>(null) }
    var trialResult by remember { mutableStateOf<List<StepLogEntry>?>(null) }
    // 任务变量（键值对行编辑，供动作引用）
    val varRows = remember { mutableStateListOf<Pair<String, String>>().apply { addAll(initial.variables.toList()) } }
    var tagsText by rememberSaveable { mutableStateOf(initial.tags.joinToString(",")) }

    // 拖拽状态（仅作用于动作列表的拖拽手柄）
    var draggingUid by remember { mutableStateOf<Long?>(null) }
    var dragOffset by remember { mutableStateOf(0f) }
    val interval = if (intervalMode) intervalText.toIntOrNull() ?: 0 else 0
    val onceAtMillis = if (onceMode)
        LocalDate.ofEpochDay(onceEpochDay).atTime(hour, minute).atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()
    else 0L
    val editZone = ZoneId.systemDefault()
    val activeFromMillis = if (activeFromEpochDay > 0) LocalDate.ofEpochDay(activeFromEpochDay).atStartOfDay(editZone).toInstant().toEpochMilli() else 0L
    val activeUntilMillis = if (activeUntilEpochDay > 0)
        LocalDate.ofEpochDay(activeUntilEpochDay).atTime(23, 59, 59, 999_000_000).atZone(editZone).toInstant().toEpochMilli() else 0L
    val pausedUntilMillis = if (pausedUntilEpochDay > 0)
        LocalDate.ofEpochDay(pausedUntilEpochDay).atTime(23, 59, 59, 999_000_000).atZone(editZone).toInstant().toEpochMilli() else 0L
    val draft = initial.copy(
        name = name, hour = hour, minute = minute, daysOfWeek = days, intervalMinutes = interval, onceAt = onceAtMillis,
        actions = items.toActions(), retryCount = retryCount, continueOnError = continueOnError,
        wakeHoldSeconds = wakeHold,
        weekPeriod = WeekPeriod.entries.getOrElse(periodIndex) { WeekPeriod.WEEKLY },
        bigWeekAnchorEpochDay = anchorEpochDay,
        randomWindow = randomWindow,
        windowEndHour = endHour,
        windowEndMinute = endMinute,
        pausedUntil = pausedUntilMillis,
        activeFrom = activeFromMillis,
        activeUntil = activeUntilMillis,
        conditions = conditions,
        triggerType = if (eventTrigger) TriggerType.EVENT else TriggerType.TIME,
        eventType = if (eventTrigger) eventType else null,
        eventThreshold = if (eventTrigger && eventType == EventType.BATTERY_LEVEL) (thresholdText.toIntOrNull() ?: 0) else 0,
        variables = varRows.filter { it.first.isNotBlank() }.toMap(),
        tags = tagsText.split(",").map { it.trim() }.filter { it.isNotBlank() },
    )

    fun requestBack() {
        if (saving) return
        if (draft != initial || intervalMode != (initial.intervalMinutes > 0 && initial.onceAt <= 0L) || onceMode != (initial.onceAt > 0)) showDiscard = true
        else onCancel()
    }
    BackHandler(enabled = active) { requestBack() }

    fun saveTask() {
        val bad = items.firstOrNull { it.action.type == ActionType.LAUNCH_APP && it.action.packageName.isBlank() }
        val windowSpan = ((endHour * 60 + endMinute) - (hour * 60 + minute)).let { if (it < 0) it + 24 * 60 else it }
        validation = when {
            eventTrigger && eventType == EventType.BATTERY_LEVEL && (thresholdText.toIntOrNull() ?: 0) <= 0 -> ctx.getString(R.string.te_v_battery_threshold)
            activeFromMillis > 0 && activeUntilMillis > 0 && activeUntilMillis < activeFromMillis -> ctx.getString(R.string.te_v_active_until_before_from)
            pausedUntilMillis > 0 && pausedUntilMillis <= System.currentTimeMillis() -> ctx.getString(R.string.te_v_pause_future)
            onceMode && onceAtMillis <= System.currentTimeMillis() -> ctx.getString(R.string.te_v_once_future)
            intervalMode && interval <= 0 -> ctx.getString(R.string.te_v_interval_positive)
            !intervalMode && !onceMode && randomWindow && windowSpan == 0 -> ctx.getString(R.string.te_v_random_same)
            !intervalMode && !onceMode && periodIndex == 0 && days.none { it } -> ctx.getString(R.string.te_v_need_day)
            items.isEmpty() -> ctx.getString(R.string.te_v_need_action)
            bad != null -> ctx.getString(R.string.te_v_launch_target)
            else -> null
        }
        if (validation != null) {
            if (bad != null) editingUid = bad.uid
            return
        }
        saving = true
        onSave(draft.copy(name = name.trim().ifBlank { ctx.getString(R.string.te_default_task_name) })) { saving = false }
    }

    /** 添加动作：需要配置的类型自动弹出配置框；无需配置的直接加 */
    fun addAction(type: ActionType) {
        val action = if (type == ActionType.NOTIFY) Action.notify(ctx.getString(R.string.core_default_notify_message)) else defaultAction(type)
        val item = ActionItem(nextUid(), action)
        items.add(item)
        if (type.needsConfig) editingUid = item.uid
    }

    fun moveByUid(fromIndex: Int, toIndex: Int) {
        if (toIndex in items.indices && fromIndex in items.indices && fromIndex != toIndex) {
            val it = items.removeAt(fromIndex)
            items.add(toIndex, it)
        }
    }

    /** 试运行整条任务：先判断条件，再按序执行启用的动作；不写历史。 */
    fun runTrial() {
        if (trialRunning) return
        trialRunning = true
        trialFailure = null
        trialResult = null
        scope.launch {
            try {
                val cond = evaluate(ctx, draft.conditions)
                if (!cond.passed) {
                    trialFailure = cond.failedReason ?: ctx.getString(R.string.te_condition_not_met)
                    return@launch
                }
                val logs = mutableListOf<StepLogEntry>()
                draft.actions.filter { it.enabled }.forEach { action ->
                    logs.add(CoreActions.runSingleAction(ctx, action, draft.wakeHoldSeconds))
                }
                trialResult = logs
            } finally {
                trialRunning = false
            }
        }
    }

    Box(Modifier.fillMaxSize().background(c.bg)) {
        Column(Modifier.fillMaxSize().imePadding()) {
            // Top bar
            Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = { requestBack() }, enabled = !saving) { Icon(Icons.AutoMirrored.Filled.ArrowBack, stringResource(R.string.te_back), tint = c.textPrimary) }
                Text(if (isNew) stringResource(R.string.te_title_new) else stringResource(R.string.te_title_edit),
                    color = c.textPrimary, fontWeight = FontWeight.Bold, fontSize = 18.sp, modifier = Modifier.weight(1f))
                IconButton(onClick = { saveTask() }, enabled = !saving) { Icon(Icons.Default.Check, stringResource(R.string.te_save), tint = c.accent) }
            }
            Hairline()
            validation?.let { message ->
                Text(message, Modifier.fillMaxWidth().background(c.card).padding(horizontal = 20.dp, vertical = 10.dp),
                    color = c.danger, style = MaterialTheme.typography.bodySmall)
            }

            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                state = listState,
                contentPadding = PaddingValues(20.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                item { FieldLabel(stringResource(R.string.te_label_task_name)) }
                item { NeonTextField(name, { name = it }, stringResource(R.string.te_hint_task_name)) }

                item { FieldLabel(stringResource(R.string.te_label_trigger_mode)) }
                item {
                    Segments(listOf(triggerTypeLabel(TriggerType.TIME), triggerTypeLabel(TriggerType.EVENT)), if (eventTrigger) 1 else 0) { idx ->
                        eventTrigger = idx == 1
                        validation = null
                    }
                }
                if (eventTrigger) {
                    item { FieldLabel(stringResource(R.string.te_label_event_type)) }
                    item {
                        // 事件类型有 7 项且英文标签较长，SegmentedButton 等分会把标签压成一字一行；
                        // 改用可换行的 FilterChip 流式排布
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            EventType.entries.forEach { type ->
                                val selected = type == eventType
                                FilterChip(
                                    selected = selected,
                                    onClick = { eventType = type; validation = null },
                                    label = {
                                        Text(
                                            eventTypeLabel(type),
                                            fontSize = 12.sp,
                                            maxLines = 1,
                                            softWrap = false,
                                        )
                                    },
                                    colors = FilterChipDefaults.filterChipColors(
                                        selectedContainerColor = c.accent,
                                        selectedLabelColor = c.onAccent,
                                        containerColor = c.card,
                                        labelColor = c.textSecondary,
                                    ),
                                )
                            }
                        }
                    }
                    if (eventType == EventType.BATTERY_LEVEL) {
                        item { FieldLabel(stringResource(R.string.te_label_battery_threshold)) }
                        item {
                            NeonTextField(thresholdText, { thresholdText = it.filter(Char::isDigit); validation = null },
                                stringResource(R.string.te_hint_battery_threshold), KeyboardType.Number)
                        }
                        item {
                            Text(stringResource(R.string.te_hint_battery_desc), color = c.textTertiary, style = MaterialTheme.typography.labelSmall)
                        }
                    }
                    item {
                        Text(stringResource(R.string.te_hint_event_no_schedule), color = c.textTertiary, style = MaterialTheme.typography.labelSmall)
                    }
                }
                if (!eventTrigger) {
                item { FieldLabel(stringResource(R.string.te_label_schedule_mode)) }
                item {
                    Segments(listOf(stringResource(R.string.te_mode_fixed), stringResource(R.string.te_mode_interval), stringResource(R.string.te_mode_once)), when {
                        onceMode -> 2
                        intervalMode -> 1
                        else -> 0
                    }) { idx ->
                        intervalMode = idx == 1
                        onceMode = idx == 2
                        validation = null
                    }
                }
                if (intervalMode) {
                    item {
                        NeonTextField(intervalText, { intervalText = it.filter(Char::isDigit); validation = null },
                            stringResource(R.string.te_hint_interval_minutes), KeyboardType.Number)
                    }
                    item {
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            listOf(15 to stringResource(R.string.te_chip_15min), 30 to stringResource(R.string.te_chip_30min), 60 to stringResource(R.string.te_chip_1hour)).forEach { (value, label) ->
                                FilterChip(intervalText == value.toString(), onClick = { intervalText = value.toString(); validation = null },
                                    label = { Text(label) })
                            }
                        }
                    }
                } else if (onceMode) {
                    item {
                        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                            OutlinedButton(onClick = { showDatePicker = true }, shape = RoundedCornerShape(14.dp)) {
                                Icon(Icons.Outlined.CalendarMonth, null, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(8.dp))
                                Text(LocalDate.ofEpochDay(onceEpochDay).toString(), fontWeight = FontWeight.Bold)
                            }
                            OutlinedButton(onClick = { showTimePicker = true }, shape = RoundedCornerShape(14.dp)) {
                                Icon(Icons.Outlined.Schedule, null, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(8.dp))
                                Text(String.format("%02d:%02d", hour, minute), fontWeight = FontWeight.Bold)
                            }
                        }
                    }
                    item {
                        Text(
                            stringResource(R.string.te_once_summary, LocalDate.ofEpochDay(onceEpochDay).toString(), String.format("%02d:%02d", hour, minute)),
                            color = c.textTertiary, style = MaterialTheme.typography.labelSmall,
                        )
                    }
                } else {
                    item {
                        Segments(listOf(stringResource(R.string.te_seg_fixed_time), stringResource(R.string.te_seg_random_window)), if (randomWindow) 1 else 0) {
                            randomWindow = it == 1
                            if (randomWindow && endHour == 0 && endMinute == 0) {
                                val total = (hour * 60 + minute + 5) % (24 * 60)
                                endHour = total / 60
                                endMinute = total % 60
                            }
                            validation = null
                        }
                    }
                    item {
                        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                            OutlinedButton(onClick = { showTimePicker = true }, shape = RoundedCornerShape(14.dp)) {
                                Icon(Icons.Outlined.Schedule, null, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(8.dp))
                                Text(
                                    if (randomWindow) stringResource(R.string.te_button_start_time, String.format("%02d:%02d", hour, minute))
                                    else String.format("%02d:%02d", hour, minute),
                                    fontWeight = FontWeight.Bold,
                                )
                            }
                            if (randomWindow) {
                                OutlinedButton(onClick = { showEndPicker = true }, shape = RoundedCornerShape(14.dp)) {
                                    Icon(Icons.Outlined.Schedule, null, modifier = Modifier.size(18.dp))
                                    Spacer(Modifier.width(8.dp))
                                    Text(stringResource(R.string.te_button_end_time, String.format("%02d:%02d", endHour, endMinute)), fontWeight = FontWeight.Bold)
                                }
                            }
                        }
                    }
                    if (randomWindow) {
                        item {
                            val span = ((endHour * 60 + endMinute) - (hour * 60 + minute)).let { if (it < 0) it + 24 * 60 else it }
                            val crossMidnight = endHour * 60 + endMinute <= hour * 60 + minute
                            Text(
                                if (span == 0) stringResource(R.string.te_random_same_warning)
                                else stringResource(R.string.te_random_summary, String.format("%02d:%02d", hour, minute), String.format("%02d:%02d", endHour, endMinute)) + if (crossMidnight) stringResource(R.string.te_cross_midnight) else "",
                                color = if (span == 0) c.danger else c.textTertiary,
                                style = MaterialTheme.typography.labelSmall,
                            )
                        }
                    }
                    item {
                        FieldLabel(stringResource(R.string.te_label_cycle))
                        Segments(listOf(stringResource(R.string.te_cycle_weekly), stringResource(R.string.te_cycle_bigsmall), stringResource(R.string.te_cycle_cn_workday)), periodIndex) { idx ->
                            periodIndex = idx
                            if (idx == 1 && anchorEpochDay == 0L) anchorEpochDay = LocalDate.now().toEpochDay()
                            validation = null
                        }
                    }
                    when (periodIndex) {
                        1 -> {
                            item {
                                Text(stringResource(R.string.te_hint_bigsmall),
                                    color = c.textTertiary, style = MaterialTheme.typography.labelSmall)
                            }
                            item {
                                val today = LocalDate.now().toEpochDay()
                                val thisBig = Scheduler.isBigWeek(anchorEpochDay, today)
                                FieldLabel(stringResource(R.string.te_label_ref_week, stringResource(if (thisBig) R.string.te_week_big else R.string.te_week_small)))
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    FilterChip(thisBig, onClick = { anchorEpochDay = today; validation = null }, label = { Text(stringResource(R.string.te_chip_this_big)) })
                                    FilterChip(!thisBig, onClick = { anchorEpochDay = today + 7; validation = null }, label = { Text(stringResource(R.string.te_chip_this_small)) })
                                }
                            }
                        }
                        2 -> {
                            item {
                                Text(stringResource(R.string.te_hint_cn_workday),
                                    color = c.textTertiary, style = MaterialTheme.typography.labelSmall)
                            }
                            item {
                                Text(stringResource(R.string.te_hint_holiday_coverage, HolidayCalendar.coverageText()),
                                    color = c.textTertiary, style = MaterialTheme.typography.labelSmall)
                            }
                        }
                        else -> {
                            item {
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    listOf(stringResource(R.string.te_preset_daily) to List(7) { true }, stringResource(R.string.te_preset_workday) to List(7) { it < 5 },
                                        stringResource(R.string.te_preset_weekend) to List(7) { it >= 5 }).forEach { (label, preset) ->
                                        FilterChip(days == preset, onClick = { days = preset; validation = null }, label = { Text(label) })
                                    }
                                }
                            }
                            item {
                                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                                    listOf(stringResource(R.string.te_day_1), stringResource(R.string.te_day_2), stringResource(R.string.te_day_3), stringResource(R.string.te_day_4), stringResource(R.string.te_day_5), stringResource(R.string.te_day_6), stringResource(R.string.te_day_7)).forEachIndexed { index, label ->
                                        DayChip(label, days[index], Modifier.weight(1f)) {
                                            days = days.toMutableList().also { it[index] = !it[index] }
                                            validation = null
                                        }
                                    }
                                }
                            }
                        }
                    }
                }

                item {
                    Spacer(Modifier.height(10.dp))
                    FieldLabel(stringResource(R.string.te_label_active_pause))
                }
                item {
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            OutlinedButton(onClick = { showActiveFromPicker = true }, shape = RoundedCornerShape(14.dp)) {
                                Icon(Icons.Outlined.CalendarMonth, null, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(6.dp))
                                Text(if (activeFromEpochDay > 0) stringResource(R.string.te_active_from, LocalDate.ofEpochDay(activeFromEpochDay).toString()) else stringResource(R.string.te_active_from_none), fontWeight = FontWeight.Bold)
                            }
                            if (activeFromEpochDay > 0) TextButton(onClick = { activeFromEpochDay = 0L; validation = null }) { Text(stringResource(R.string.te_clear), color = c.textSecondary) }
                        }
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            OutlinedButton(onClick = { showActiveUntilPicker = true }, shape = RoundedCornerShape(14.dp)) {
                                Icon(Icons.Outlined.CalendarMonth, null, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(6.dp))
                                Text(if (activeUntilEpochDay > 0) stringResource(R.string.te_active_until, LocalDate.ofEpochDay(activeUntilEpochDay).toString()) else stringResource(R.string.te_active_until_none), fontWeight = FontWeight.Bold)
                            }
                            if (activeUntilEpochDay > 0) TextButton(onClick = { activeUntilEpochDay = 0L; validation = null }) { Text(stringResource(R.string.te_clear), color = c.textSecondary) }
                        }
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            OutlinedButton(onClick = { showPausedUntilPicker = true }, shape = RoundedCornerShape(14.dp)) {
                                Icon(Icons.Outlined.Schedule, null, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(6.dp))
                                Text(if (pausedUntilEpochDay > 0) stringResource(R.string.te_paused_until, LocalDate.ofEpochDay(pausedUntilEpochDay).toString()) else stringResource(R.string.te_paused_until_none), fontWeight = FontWeight.Bold)
                            }
                            if (pausedUntilEpochDay > 0) TextButton(onClick = { pausedUntilEpochDay = 0L; validation = null }) { Text(stringResource(R.string.te_clear_pause), color = c.textSecondary) }
                        }
                        Text(stringResource(R.string.te_hint_active_range), color = c.textTertiary, style = MaterialTheme.typography.labelSmall)
                    }
                }
                }  // end if (!eventTrigger)

                item {
                    Spacer(Modifier.height(6.dp))
                    FieldLabel(stringResource(R.string.te_label_conditions))
                }
                item {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        if (conditions.isEmpty()) {
                            Text(stringResource(R.string.te_hint_conditions_empty), color = c.textTertiary, style = MaterialTheme.typography.labelSmall)
                        }
                        conditions.forEachIndexed { idx, cond ->
                            Row(
                                Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(c.card).padding(horizontal = 12.dp, vertical = 8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                    Text(conditionTypeLabel(cond.type), color = c.textPrimary, fontWeight = FontWeight.SemiBold, style = MaterialTheme.typography.bodyMedium)
                                    if (cond.type == ConditionType.BATTERY_ABOVE || cond.type == ConditionType.BATTERY_BELOW) {
                                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                            OutlinedTextField(
                                                value = cond.value.toString(),
                                                onValueChange = { txt ->
                                                    val v = txt.filter(Char::isDigit).toIntOrNull()?.coerceIn(0, 100) ?: 0
                                                    conditions = conditions.mapIndexed { i, cc -> if (i == idx) cc.copy(value = v) else cc }
                                                },
                                                singleLine = true,
                                                modifier = Modifier.width(88.dp),
                                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                                                colors = OutlinedTextFieldDefaults.colors(
                                                    focusedContainerColor = c.cardHigh, unfocusedContainerColor = c.cardHigh,
                                                    focusedBorderColor = c.accent, unfocusedBorderColor = c.hairline,
                                                    focusedTextColor = c.textPrimary, unfocusedTextColor = c.textPrimary,
                                                    cursorColor = c.accent,
                                                ),
                                            )
                                            Text("%", color = c.textSecondary)
                                        }
                                    }
                                }
                                Switch(checked = cond.enabled, onCheckedChange = { on ->
                                    conditions = conditions.mapIndexed { i, cc -> if (i == idx) cc.copy(enabled = on) else cc }
                                })
                                IconButton(onClick = { conditions = conditions.filterIndexed { i, _ -> i != idx } }) {
                                    Icon(Icons.Outlined.Close, stringResource(R.string.te_cd_delete_condition), tint = c.textTertiary, modifier = Modifier.size(18.dp))
                                }
                            }
                        }
                        Box {
                            OutlinedButton(
                                onClick = { showConditionMenu = true },
                                shape = RoundedCornerShape(14.dp),
                                colors = ButtonDefaults.outlinedButtonColors(contentColor = c.accent),
                            ) {
                                Icon(Icons.Default.Add, null, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(6.dp))
                                Text(stringResource(R.string.te_add_condition), fontWeight = FontWeight.Bold)
                            }
                            DropdownMenu(expanded = showConditionMenu, onDismissRequest = { showConditionMenu = false }) {
                                ConditionType.entries.forEach { type ->
                                    DropdownMenuItem(
                                        text = { Text(conditionTypeLabel(type)) },
                                        onClick = {
                                            val initValue = if (type == ConditionType.BATTERY_ABOVE || type == ConditionType.BATTERY_BELOW) 20 else 0
                                            conditions = conditions + Condition(type = type, enabled = true, value = initValue)
                                            showConditionMenu = false
                                        },
                                    )
                                }
                            }
                        }
                    }
                }

                item {
                    Spacer(Modifier.height(6.dp))
                    FieldLabel(stringResource(R.string.te_label_variables))
                }
                item {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        if (varRows.isEmpty()) {
                            Text(stringResource(R.string.te_hint_variables_empty), color = c.textTertiary, style = MaterialTheme.typography.labelSmall)
                        }
                        varRows.forEachIndexed { idx, row ->
                            Row(
                                Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                Box(Modifier.weight(1f)) {
                                    NeonTextField(row.first, { v -> varRows[idx] = v to row.second }, stringResource(R.string.te_hint_key))
                                }
                                Box(Modifier.weight(1f)) {
                                    NeonTextField(row.second, { v -> varRows[idx] = row.first to v }, stringResource(R.string.te_hint_value))
                                }
                                IconButton(onClick = { varRows.removeAt(idx) }) {
                                    Icon(Icons.Outlined.Close, stringResource(R.string.te_cd_delete_variable), tint = c.textTertiary, modifier = Modifier.size(18.dp))
                                }
                            }
                        }
                        OutlinedButton(
                            onClick = { varRows.add("" to "") },
                            shape = RoundedCornerShape(14.dp),
                            colors = ButtonDefaults.outlinedButtonColors(contentColor = c.accent),
                        ) {
                            Icon(Icons.Default.Add, null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text(stringResource(R.string.te_add_variable), fontWeight = FontWeight.Bold)
                        }
                        Text(stringResource(R.string.te_hint_variable_note), color = c.textTertiary, style = MaterialTheme.typography.labelSmall)
                    }
                }

                item {
                    Spacer(Modifier.height(6.dp))
                    FieldLabel(stringResource(R.string.te_label_tags))
                }
                item {
                    NeonTextField(tagsText, { tagsText = it }, stringResource(R.string.te_hint_tags))
                    Spacer(Modifier.height(4.dp))
                    Text(stringResource(R.string.te_hint_tags_note), color = c.textTertiary, style = MaterialTheme.typography.labelSmall)
                }

                item {
                    Spacer(Modifier.height(6.dp))
                    // 英文计数文案较长，与标题并排会互相挤压/重叠，改为上下堆叠
                    FieldLabel(stringResource(R.string.te_label_actions))
                    Text(
                        stringResource(R.string.te_actions_count, items.size),
                        color = c.textTertiary,
                        style = MaterialTheme.typography.labelSmall,
                        modifier = Modifier.padding(top = 2.dp),
                    )
                }

                itemsIndexed(items, key = { _, it -> it.uid }) { _, item ->
                    val isDragging = draggingUid == item.uid
                    ActionRow(
                        action = item.action,
                        onToggle = { enabled ->
                            val current = items.indexOfFirst { it.uid == item.uid }
                            if (current >= 0) items[current] = item.copy(action = item.action.copy(enabled = enabled))
                        },
                        onEdit = { editingUid = item.uid },
                        onDelete = { items.removeAll { it.uid == item.uid }; validation = null },
                        dragHandleModifier = Modifier.pointerInput(item.uid) {
                            detectDragGesturesAfterLongPress(
                                onDragStart = { draggingUid = item.uid; dragOffset = 0f },
                                onDrag = { change, amount ->
                                    change.consume()
                                    dragOffset += amount.y
                                    val index = items.indexOfFirst { it.uid == item.uid }
                                    val direction = if (amount.y > 0) 1 else -1
                                    val target = items.getOrNull(index + direction)
                                    val visibleItems = listState.layoutInfo.visibleItemsInfo
                                    val currentLayout = visibleItems.firstOrNull { it.key == item.uid }
                                    val targetLayout = visibleItems.firstOrNull { it.key == target?.uid }
                                    if (currentLayout != null && targetLayout != null && targetLayout.index == currentLayout.index + direction) {
                                        val center = currentLayout.offset + currentLayout.size / 2f + dragOffset
                                        val threshold = targetLayout.offset + targetLayout.size / 2f
                                        if ((center - threshold) * direction >= 0) {
                                            moveByUid(index, index + direction)
                                            val originalDistance = targetLayout.offset - currentLayout.offset
                                            val movement = if (direction > 0)
                                                originalDistance + targetLayout.size - currentLayout.size else originalDistance
                                            dragOffset -= movement
                                        }
                                    }
                                },
                                onDragEnd = { draggingUid = null; dragOffset = 0f },
                                onDragCancel = { draggingUid = null; dragOffset = 0f },
                            )
                        },
                        modifier = Modifier
                            .zIndex(if (isDragging) 1f else 0f)
                            .graphicsLayer { if (isDragging) { translationY = dragOffset; shadowElevation = 16f } },
                    )
                }

                item {
                    Spacer(Modifier.height(4.dp))
                    OutlinedButton(
                        onClick = { showAddSheet = true },
                        modifier = Modifier.fillMaxWidth().height(52.dp),
                        shape = RoundedCornerShape(16.dp),
                        colors = ButtonDefaults.outlinedButtonColors(contentColor = c.accent),
                    ) {
                        Icon(Icons.Default.Add, null, modifier = Modifier.size(20.dp))
                        Spacer(Modifier.width(8.dp))
                        Text(stringResource(R.string.te_add_action), fontWeight = FontWeight.Bold)
                    }
                }
                item {
                    TextButton(onClick = { expanded = !expanded }) {
                        Icon(if (expanded) Icons.Outlined.ExpandLess else Icons.Outlined.ExpandMore, null)
                        Spacer(Modifier.width(8.dp))
                        Text(stringResource(R.string.te_advanced_settings))
                    }
                }
                if (expanded) {
                    item {
                        FieldLabel(stringResource(R.string.te_label_retry_count))
                        Segments(listOf(stringResource(R.string.te_retry_0), stringResource(R.string.te_retry_1), stringResource(R.string.te_retry_2), stringResource(R.string.te_retry_3)), retryCount.coerceIn(0, 3)) { retryCount = it }
                    }
                    item { ToggleRow(stringResource(R.string.te_toggle_continue_on_error), stringResource(R.string.te_toggle_continue_desc), continueOnError) { continueOnError = it } }
                    item {
                        FieldLabel(stringResource(R.string.te_label_wake_hold, wakeHold))
                        Slider(wakeHold.coerceIn(5, 30).toFloat(), { wakeHold = it.toInt() },
                            valueRange = 5f..30f, steps = 24)
                    }
                }
                item {
                    Spacer(Modifier.height(10.dp))
                    OutlinedButton(
                        onClick = { runTrial() },
                        enabled = !trialRunning && items.isNotEmpty(),
                        modifier = Modifier.fillMaxWidth().height(52.dp),
                        shape = RoundedCornerShape(16.dp),
                        colors = ButtonDefaults.outlinedButtonColors(contentColor = c.accent),
                    ) {
                        Icon(Icons.Outlined.PlayArrow, null, modifier = Modifier.size(20.dp))
                        Spacer(Modifier.width(8.dp))
                        Text(stringResource(if (trialRunning) R.string.te_trial_running else R.string.te_trial_all), fontWeight = FontWeight.Bold)
                    }
                }
            }
        }
    }

    if (showDiscard) AlertDialog(
        onDismissRequest = { showDiscard = false },
        title = { Text(stringResource(R.string.te_discard_title)) },
        confirmButton = { TextButton(onClick = onCancel) { Text(stringResource(R.string.te_discard_confirm), color = c.danger) } },
        dismissButton = { TextButton(onClick = { showDiscard = false }) { Text(stringResource(R.string.te_discard_cancel)) } },
    )
    if (showTimePicker) TimePickerDialog(hour, minute, { h, m -> hour = h; minute = m; showTimePicker = false }, { showTimePicker = false })
    if (showEndPicker) TimePickerDialog(endHour, endMinute, { h, m -> endHour = h; endMinute = m; showEndPicker = false }, { showEndPicker = false })
    if (showDatePicker) OnceDatePickerDialog(
        initialEpochDay = onceEpochDay,
        onConfirm = { day -> onceEpochDay = day; showDatePicker = false; validation = null },
        onDismiss = { showDatePicker = false },
    )
    if (showActiveFromPicker) OnceDatePickerDialog(
        initialEpochDay = if (activeFromEpochDay > 0) activeFromEpochDay else LocalDate.now().toEpochDay(),
        onConfirm = { day -> activeFromEpochDay = day; showActiveFromPicker = false; validation = null },
        onDismiss = { showActiveFromPicker = false },
    )
    if (showActiveUntilPicker) OnceDatePickerDialog(
        initialEpochDay = if (activeUntilEpochDay > 0) activeUntilEpochDay else LocalDate.now().toEpochDay(),
        onConfirm = { day -> activeUntilEpochDay = day; showActiveUntilPicker = false; validation = null },
        onDismiss = { showActiveUntilPicker = false },
    )
    if (showPausedUntilPicker) OnceDatePickerDialog(
        initialEpochDay = if (pausedUntilEpochDay > 0) pausedUntilEpochDay else LocalDate.now().toEpochDay(),
        onConfirm = { day -> pausedUntilEpochDay = day; showPausedUntilPicker = false; validation = null },
        onDismiss = { showPausedUntilPicker = false },
    )
    if (showAddSheet) AddActionSheet(
        onPick = { type -> addAction(type); showAddSheet = false },
        onDismiss = { showAddSheet = false },
    )
    trialFailure?.let { reason ->
        AlertDialog(
            onDismissRequest = { trialFailure = null },
            title = { Text(stringResource(R.string.te_condition_not_met)) },
            text = { Text(reason) },
            confirmButton = { TextButton(onClick = { trialFailure = null }) { Text(stringResource(R.string.te_got_it), color = c.accent) } },
        )
    }
    trialResult?.let { logs ->
        AlertDialog(
            onDismissRequest = { trialResult = null },
            title = { Text(stringResource(R.string.te_trial_result_title)) },
            text = {
                Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    if (logs.isEmpty()) {
                        Text(stringResource(R.string.te_trial_no_actions), color = c.textSecondary)
                    }
                    logs.forEachIndexed { i, step ->
                        val stepDetail = step.displayDetail(ctx)
                        Text(
                            stringResource(R.string.te_trial_step_line, i + 1, actionLabel(step.type), stepStatusLabel(step.status)) +
                                if (stepDetail.isNotBlank()) " $stepDetail" else "",
                            color = statusColor(step.status),
                            style = MaterialTheme.typography.bodySmall,
                        )
                    }
                }
            },
            confirmButton = { TextButton(onClick = { trialResult = null }) { Text(stringResource(R.string.te_close), color = c.accent) } },
        )
    }
    val editingItem = items.firstOrNull { it.uid == editingUid }
    if (editingItem != null) {
        ActionConfigDialog(
            action = editingItem.action,
            wakeHoldSeconds = wakeHold,
            onSave = { updated ->
                val idx = items.indexOfFirst { it.uid == editingItem.uid }
                if (idx >= 0) items[idx] = editingItem.copy(action = updated)
                editingUid = null
                validation = null
            },
            onDismiss = { editingUid = null },
        )
    }
}

private fun defaultAction(type: ActionType): Action = when (type) {
    ActionType.WAKE_SCREEN -> Action.wake()
    ActionType.LAUNCH_APP -> Action.launch("", "", "")
    ActionType.WAIT -> Action.wait(5)
    ActionType.SET_VOLUME -> Action.volume(50)
    ActionType.TOGGLE_WIFI -> Action.wifi(true)
    ActionType.TOGGLE_BLUETOOTH -> Action.bluetooth(true)
    ActionType.NOTIFY -> Action.notify()
    ActionType.BEEP_VIBRATE -> Action.beep()
    ActionType.OPEN_URL -> Action.openUrl("")
    ActionType.HTTP_REQUEST -> Action.http("")
    ActionType.DND -> Action.dnd(true)
    ActionType.MEDIA_CONTROL -> Action.media("PLAY_PAUSE")
    ActionType.DIAL_SMS -> Action.dialSms("")
}

/** 需要进入配置的动作类型 */
private val ActionType.needsConfig: Boolean
    get() = when (this) {
        ActionType.WAKE_SCREEN, ActionType.BEEP_VIBRATE -> false
        else -> true
    }

@Composable
fun FieldLabel(text: String) {
    Text(text, color = LocalAutoColors.current.textSecondary, fontWeight = FontWeight.SemiBold, style = MaterialTheme.typography.labelLarge,
        modifier = Modifier.padding(top = 8.dp))
}

@Composable
fun NeonTextField(value: String, onChange: (String) -> Unit, placeholder: String, keyboardType: KeyboardType = KeyboardType.Text) {
    val c = LocalAutoColors.current
    OutlinedTextField(
        value = value, onValueChange = onChange,
        placeholder = { Text(placeholder, color = c.textTertiary) },
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(14.dp),
        singleLine = true,
        keyboardOptions = KeyboardOptions(keyboardType = keyboardType),
        colors = OutlinedTextFieldDefaults.colors(
            focusedContainerColor = c.card, unfocusedContainerColor = c.card,
            focusedBorderColor = c.accent, unfocusedBorderColor = c.hairline,
            focusedTextColor = c.textPrimary, unfocusedTextColor = c.textPrimary,
            cursorColor = c.accent,
        ),
    )
}

@Composable
fun NeonMultilineField(value: String, onChange: (String) -> Unit, placeholder: String, minLines: Int = 3) {
    val c = LocalAutoColors.current
    OutlinedTextField(
        value = value, onValueChange = onChange,
        placeholder = { Text(placeholder, color = c.textTertiary) },
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(14.dp),
        minLines = minLines,
        keyboardOptions = KeyboardOptions.Default,
        colors = OutlinedTextFieldDefaults.colors(
            focusedContainerColor = c.card, unfocusedContainerColor = c.card,
            focusedBorderColor = c.accent, unfocusedBorderColor = c.hairline,
            focusedTextColor = c.textPrimary, unfocusedTextColor = c.textPrimary,
            cursorColor = c.accent,
        ),
    )
}

@Composable
fun DayChip(label: String, selected: Boolean, modifier: Modifier = Modifier, onClick: () -> Unit) {
    val c = LocalAutoColors.current
    Box(
        modifier.heightIn(min = 48.dp).semantics { this.selected = selected }.clip(RoundedCornerShape(12.dp))
            .background(if (selected) c.accent else c.cardHigh)
            .clickable { onClick() },
        contentAlignment = Alignment.Center,
    ) { Text(label, color = if (selected) c.onAccent else c.textSecondary, fontWeight = FontWeight.Bold) }
}

@Composable
fun ActionRow(
    action: Action, onToggle: (Boolean) -> Unit,
    onEdit: () -> Unit, onDelete: () -> Unit,
    dragHandleModifier: Modifier, modifier: Modifier = Modifier,
) {
    val c = LocalAutoColors.current
    val typeLabel = actionLabel(action.type)
    val enableCd = stringResource(R.string.te_cd_enable_action, typeLabel)
    Row(
        modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(c.card).padding(horizontal = 12.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        // 拖拽手柄
        Box(
            dragHandleModifier.size(30.dp),
            contentAlignment = Alignment.Center,
        ) { Icon(Icons.Outlined.DragIndicator, stringResource(R.string.te_cd_drag_sort), tint = c.textTertiary, modifier = Modifier.size(20.dp)) }
        Spacer(Modifier.width(8.dp))
        Box(Modifier.size(36.dp).clip(RoundedCornerShape(10.dp)).background(c.cardHigh), contentAlignment = Alignment.Center) {
            Icon(action.type.iconVector(), null, tint = c.accent, modifier = Modifier.size(20.dp))
        }
        Spacer(Modifier.width(12.dp))
        // 整行可点编辑
        Row(
            Modifier.weight(1f).clip(RoundedCornerShape(10.dp)).clickable { onEdit() }.padding(vertical = 2.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(Modifier.weight(1f)) {
                Text(typeLabel, color = c.textPrimary, fontWeight = FontWeight.SemiBold, style = MaterialTheme.typography.bodyMedium)
                val missingTarget = action.type == ActionType.LAUNCH_APP && action.packageName.isBlank()
                Text(
                    if (missingTarget) stringResource(R.string.te_pick_target_app) else actionSummaryText(action),
                    color = if (missingTarget) c.danger else c.textSecondary,
                    style = MaterialTheme.typography.labelSmall,
                )
            }
            Icon(Icons.Outlined.ChevronRight, null, tint = c.textTertiary, modifier = Modifier.size(18.dp))
        }
        Switch(checked = action.enabled, onCheckedChange = onToggle,
            modifier = Modifier.semantics { contentDescription = enableCd })
        IconButton(onClick = onDelete) {
            Icon(Icons.Outlined.Close, stringResource(R.string.te_cd_delete_action), tint = c.textTertiary, modifier = Modifier.size(18.dp))
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AddActionSheet(onPick: (ActionType) -> Unit, onDismiss: () -> Unit) {
    val c = LocalAutoColors.current
    ModalBottomSheet(onDismissRequest = onDismiss, containerColor = c.card) {
        Column(Modifier.padding(horizontal = 20.dp).padding(bottom = 32.dp)) {
            Text(stringResource(R.string.te_add_action), color = c.textPrimary, fontWeight = FontWeight.Black, fontSize = 20.sp)
            Spacer(Modifier.height(16.dp))
            ActionType.entries.forEach { type ->
                Row(
                    Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).clickable { onPick(type) }.padding(vertical = 12.dp, horizontal = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Box(Modifier.size(38.dp).clip(RoundedCornerShape(11.dp)).background(c.cardHigh), contentAlignment = Alignment.Center) {
                        Icon(type.iconVector(), null, tint = c.accent, modifier = Modifier.size(20.dp))
                    }
                    Spacer(Modifier.width(14.dp))
                    Text(actionLabel(type), color = c.textPrimary, fontWeight = FontWeight.Medium)
                }
            }
        }
    }
}

@Composable
fun ActionConfigDialog(action: Action, wakeHoldSeconds: Int, onSave: (Action) -> Unit, onDismiss: () -> Unit) {
    val c = LocalAutoColors.current
    var current by remember { mutableStateOf(action) }
    var showAppPicker by remember { mutableStateOf(false) }
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    var testing by remember { mutableStateOf(false) }
    var result by remember(current) { mutableStateOf<StepLogEntry?>(null) }
    Dialog(onDismissRequest = onDismiss) {
        Card(colors = CardDefaults.cardColors(containerColor = c.card), shape = RoundedCornerShape(22.dp)) {
            Column(Modifier.verticalScroll(rememberScrollState()).padding(20.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(stringResource(R.string.te_action_settings, actionLabel(action.type)), color = c.textPrimary, fontWeight = FontWeight.Bold, fontSize = 18.sp)
                when (action.type) {
                    ActionType.WAIT -> NeonTextField(current.waitSeconds.toString(),
                        { current = current.copy(waitSeconds = it.filter { ch -> ch.isDigit() }.toIntOrNull() ?: 0) },
                        stringResource(R.string.te_hint_wait_seconds), KeyboardType.Number)
                    ActionType.SET_VOLUME -> {
                        Text(stringResource(R.string.te_volume_percent, current.volumePercent), color = c.textSecondary)
                        Slider(
                            value = current.volumePercent.toFloat(), onValueChange = { current = current.copy(volumePercent = it.toInt()) },
                            valueRange = 0f..100f,
                            colors = SliderDefaults.colors(thumbColor = c.accent, activeTrackColor = c.accent, inactiveTrackColor = c.cardHigh),
                        )
                    }
                    ActionType.TOGGLE_WIFI, ActionType.TOGGLE_BLUETOOTH -> {
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            ToggleChip(stringResource(R.string.te_toggle_on), current.turnOn) { current = current.copy(turnOn = true) }
                            ToggleChip(stringResource(R.string.te_toggle_off), !current.turnOn) { current = current.copy(turnOn = false) }
                        }
                    }
                    ActionType.NOTIFY -> {
                        NeonTextField(current.message, { current = current.copy(message = it) }, stringResource(R.string.te_hint_notify_message))
                        Text(stringResource(R.string.te_hint_notify_vars),
                            color = c.textTertiary, style = MaterialTheme.typography.labelSmall)
                    }
                    ActionType.LAUNCH_APP -> {
                        OutlinedButton(onClick = { showAppPicker = true }, modifier = Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(14.dp), colors = ButtonDefaults.outlinedButtonColors(contentColor = c.accent)) {
                            Text(if (current.appLabel.isBlank()) stringResource(R.string.te_pick_app) else stringResource(R.string.te_target_app, current.appLabel))
                        }
                    }
                    ActionType.OPEN_URL -> {
                        NeonTextField(current.url, { current = current.copy(url = it) }, stringResource(R.string.te_hint_url), KeyboardType.Uri)
                    }
                    ActionType.HTTP_REQUEST -> {
                        NeonTextField(current.url, { current = current.copy(url = it) }, stringResource(R.string.te_hint_request_url), KeyboardType.Uri)
                        Segments(listOf("GET", "POST"), if (current.httpMethod == "POST") 1 else 0) { idx ->
                            current = current.copy(httpMethod = if (idx == 1) "POST" else "GET")
                        }
                        NeonMultilineField(current.httpHeaders, { current = current.copy(httpHeaders = it) }, stringResource(R.string.te_hint_headers))
                        if (current.httpMethod == "POST") {
                            NeonMultilineField(current.httpBody, { current = current.copy(httpBody = it) }, stringResource(R.string.te_hint_body))
                        }
                    }
                    ActionType.DND -> {
                        Segments(listOf(stringResource(R.string.te_dnd_on), stringResource(R.string.te_dnd_off)), if (current.turnOn) 0 else 1) { idx ->
                            current = current.copy(turnOn = idx == 0)
                        }
                    }
                    ActionType.MEDIA_CONTROL -> {
                        Segments(listOf(stringResource(R.string.te_media_play_pause), stringResource(R.string.te_media_next), stringResource(R.string.te_media_prev)), when (current.mediaCommand) {
                            "NEXT" -> 1
                            "PREVIOUS" -> 2
                            else -> 0
                        }) { idx ->
                            current = current.copy(mediaCommand = when (idx) {
                                1 -> "NEXT"
                                2 -> "PREVIOUS"
                                else -> "PLAY_PAUSE"
                            })
                        }
                    }
                    ActionType.DIAL_SMS -> {
                        NeonTextField(current.phoneNumber, { current = current.copy(phoneNumber = it) }, stringResource(R.string.te_hint_phone), KeyboardType.Phone)
                        NeonMultilineField(current.smsText, { current = current.copy(smsText = it) }, stringResource(R.string.te_hint_sms))
                        Text(stringResource(R.string.te_hint_sms_note), color = c.textTertiary, style = MaterialTheme.typography.labelSmall)
                    }
                    else -> Text(stringResource(R.string.te_no_config_needed), color = c.textTertiary)
                }
                val missingConfig = when (action.type) {
                    ActionType.LAUNCH_APP -> current.packageName.isBlank()
                    ActionType.OPEN_URL, ActionType.HTTP_REQUEST -> current.url.isBlank()
                    ActionType.DIAL_SMS -> current.phoneNumber.isBlank()
                    else -> false
                }
                if (missingConfig) {
                    Text(
                        when (action.type) {
                            ActionType.LAUNCH_APP -> stringResource(R.string.te_cfg_pick_app)
                            ActionType.DIAL_SMS -> stringResource(R.string.te_cfg_need_phone)
                            else -> stringResource(R.string.te_cfg_need_url)
                        },
                        color = c.danger, style = MaterialTheme.typography.labelSmall,
                    )
                } else if ((action.type == ActionType.OPEN_URL || action.type == ActionType.HTTP_REQUEST) &&
                    !current.url.startsWith("http://") && !current.url.startsWith("https://")
                ) {
                    Text(stringResource(R.string.te_cfg_url_scheme), color = c.textTertiary, style = MaterialTheme.typography.labelSmall)
                }
                OutlinedButton(
                    onClick = {
                        val tested = current
                        testing = true
                        scope.launch {
                            try { result = CoreActions.runSingleAction(ctx, tested, wakeHoldSeconds) }
                            finally { testing = false }
                        }
                    }, enabled = !testing && !missingConfig,
                    modifier = Modifier.fillMaxWidth(),
                ) { Text(stringResource(if (testing) R.string.te_trial_step_running else R.string.te_trial_step)) }
                result?.let { step ->
                    Text("${stepStatusLabel(step.status)} · ${step.durationMs} ms", color = statusColor(step.status),
                        style = MaterialTheme.typography.labelLarge)
                    val stepDetail = step.displayDetail(ctx)
                    if (stepDetail.isNotBlank()) Text(stepDetail, color = c.textSecondary)
                }
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                    TextButton(onClick = onDismiss) { Text(stringResource(R.string.te_cancel), color = c.textSecondary) }
                    TextButton(
                        onClick = { onSave(current) },
                        enabled = !missingConfig,
                    ) { Text(stringResource(R.string.te_ok), color = c.accent, fontWeight = FontWeight.Bold) }
                }
            }
        }
    }
    if (showAppPicker) AppPickerDialog(
        onPick = { e -> current = current.copy(packageName = e.pkg, activityName = e.activity, appLabel = e.label); showAppPicker = false },
        onDismiss = { showAppPicker = false },
    )
}

@Composable
fun ToggleChip(text: String, selected: Boolean, onClick: () -> Unit) {
    val c = LocalAutoColors.current
    Box(Modifier.clip(RoundedCornerShape(12.dp)).background(if (selected) c.accent else c.cardHigh)
        .clickable { onClick() }.padding(horizontal = 20.dp, vertical = 10.dp)) {
        Text(text, color = if (selected) c.onAccent else c.textSecondary, fontWeight = FontWeight.Bold)
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TimePickerDialog(hour: Int, minute: Int, onConfirm: (Int, Int) -> Unit, onDismiss: () -> Unit) {
    val c = LocalAutoColors.current
    val state = rememberTimePickerState(initialHour = hour, initialMinute = minute, is24Hour = true)
    Dialog(onDismissRequest = onDismiss) {
        Card(colors = CardDefaults.cardColors(containerColor = c.card), shape = RoundedCornerShape(22.dp)) {
            Column(Modifier.padding(16.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                TimePicker(state = state, colors = TimePickerDefaults.colors(
                    clockDialColor = c.cardHigh, clockDialSelectedContentColor = c.onAccent,
                    selectorColor = c.accent, containerColor = c.card, timeSelectorSelectedContainerColor = c.accent,
                    timeSelectorSelectedContentColor = c.onAccent, timeSelectorUnselectedContainerColor = c.cardHigh,
                    timeSelectorUnselectedContentColor = c.textPrimary,
                ))
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                    TextButton(onClick = onDismiss) { Text(stringResource(R.string.te_cancel), color = c.textSecondary) }
                    TextButton(onClick = { onConfirm(state.hour, state.minute) }) { Text(stringResource(R.string.te_ok), color = c.accent, fontWeight = FontWeight.Bold) }
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun OnceDatePickerDialog(initialEpochDay: Long, onConfirm: (Long) -> Unit, onDismiss: () -> Unit) {
    val c = LocalAutoColors.current
    val initialMillis = LocalDate.ofEpochDay(initialEpochDay).atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli()
    val state = rememberDatePickerState(initialSelectedDateMillis = initialMillis)
    DatePickerDialog(
        onDismissRequest = onDismiss,
        confirmButton = {
            TextButton(onClick = {
                val millis = state.selectedDateMillis
                if (millis != null) {
                    onConfirm(Instant.ofEpochMilli(millis).atZone(ZoneOffset.UTC).toLocalDate().toEpochDay())
                }
            }) { Text(stringResource(R.string.te_ok), color = c.accent, fontWeight = FontWeight.Bold) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.te_cancel), color = c.textSecondary) } },
    ) {
        DatePicker(state = state)
    }
}

@Suppress("ProduceStateDoesNotAssignValue")
@Composable
private fun AppPickerDialog(onPick: (AppEntry) -> Unit, onDismiss: () -> Unit) {
    val c = LocalAutoColors.current
    val ctx = LocalContext.current
    var query by remember { mutableStateOf("") }
    val apps by produceState<List<AppEntry>?>(null, ctx) {
        value = withContext(Dispatchers.IO) {
            val pm = ctx.packageManager
            val intent = android.content.Intent(android.content.Intent.ACTION_MAIN)
                .addCategory(android.content.Intent.CATEGORY_LAUNCHER)
            pm.queryIntentActivities(intent, 0).mapNotNull { info ->
                val activity = info.activityInfo ?: return@mapNotNull null
                AppEntry(info.loadLabel(pm).toString(), activity.packageName, activity.name)
            }.filter { it.pkg != ctx.packageName }.distinctBy { it.pkg }.sortedBy { it.label.lowercase() }
        }
    }
    val icons = remember { mutableMapOf<String, ImageBitmap>() }
    val filtered = remember(query, apps) {
        apps.orEmpty().filter { it.label.contains(query, true) || it.pkg.contains(query, true) }
    }
    Dialog(onDismissRequest = onDismiss) {
        Card(Modifier.fillMaxWidth().fillMaxHeight(0.85f), colors = CardDefaults.cardColors(containerColor = c.card), shape = RoundedCornerShape(22.dp)) {
            Column(Modifier.padding(16.dp)) {
                Text(stringResource(R.string.te_pick_app), color = c.textPrimary, fontWeight = FontWeight.Bold, fontSize = 18.sp)
                Spacer(Modifier.height(10.dp))
                NeonTextField(query, { query = it }, stringResource(R.string.te_hint_search_app))
                Spacer(Modifier.height(8.dp))
                if (apps == null) LinearProgressIndicator(Modifier.fillMaxWidth())
                else if (filtered.isEmpty()) Text(stringResource(R.string.te_no_app_match), color = c.textSecondary)
                LazyColumn(Modifier.weight(1f)) {
                    itemsIndexed(filtered, key = { _, app -> app.pkg }) { _, e ->
                        val icon by produceState(icons[e.pkg], e.pkg) {
                            if (value == null) value = withContext(Dispatchers.IO) {
                                runCatching {
                                    ctx.packageManager.getApplicationIcon(e.pkg).toBitmap(96, 96).asImageBitmap()
                                }.getOrNull()
                            }?.also { icons[e.pkg] = it }
                        }
                        Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).clickable { onPick(e) }
                            .padding(vertical = 10.dp, horizontal = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                            Box(Modifier.size(36.dp), contentAlignment = Alignment.Center) {
                                val appIcon = icon
                                if (appIcon != null) Image(appIcon, null, Modifier.fillMaxSize())
                                else Icon(Icons.Outlined.Apps, null, tint = c.textSecondary)
                            }
                            Spacer(Modifier.width(12.dp))
                            Column(Modifier.weight(1f)) {
                                Text(e.label, color = c.textPrimary, fontWeight = FontWeight.Medium)
                                Text(e.pkg, color = c.textTertiary, style = MaterialTheme.typography.labelSmall)
                            }
                        }
                    }
                }
            }
        }
    }
}