package io.github.simon1uo.autopilot.ui

import android.app.Activity
import android.content.Context
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.simon1uo.autopilot.BuildConfig
import io.github.simon1uo.autopilot.R
import io.github.simon1uo.autopilot.control.HttpServerService
import io.github.simon1uo.autopilot.data.AppLocale
import io.github.simon1uo.autopilot.data.BackupManager
import io.github.simon1uo.autopilot.data.SettingsStore
import io.github.simon1uo.autopilot.engine.Permissions
import io.github.simon1uo.autopilot.engine.ReliabilityAdvisor
import io.github.simon1uo.autopilot.model.StepStatus
import io.github.simon1uo.autopilot.ui.theme.*

/** 设置首页的二级页路由 */
enum class SettingsRoute { GENERAL, RELIABILITY, NOTIFICATIONS, AUTOMATION, DATA, ABOUT }

/** 设置首页：状态摘要卡 + 6 个分类入口。 */
@Composable
fun SettingsHomeScreen(onOpen: (SettingsRoute) -> Unit) {
    val ctx = LocalContext.current
    val c = LocalAutoColors.current
    val store = remember { SettingsStore(ctx) }
    var refresh by remember { mutableIntStateOf(0) }
    LifecycleResumeEffect(ctx) {
        refresh++
        onPauseOrDispose {}
    }
    val reliability = remember(refresh) { ReliabilityAdvisor.checklist(ctx) }
    val need = reliability.count { it.status == ReliabilityAdvisor.Status.NEED_ACTION }
    val unknown = reliability.count { it.status == ReliabilityAdvisor.Status.UNKNOWN }
    val http by HttpServerService.state.collectAsStateWithLifecycle()
    val lastBackup = remember(refresh) { BackupManager(ctx).lastBackupTime() }

    Box(Modifier.fillMaxSize().background(c.bg)) {
        Column(Modifier.fillMaxSize()) {
            SettingsTopBar(title = stringResource(R.string.st_title), onBack = null)
            Column(Modifier.fillMaxWidth().weight(1f).verticalScroll(rememberScrollState()).padding(16.dp)) {
                ReliabilityHomeCard(need, unknown) { onOpen(SettingsRoute.RELIABILITY) }
                Spacer(Modifier.height(16.dp))
                SettingsSection(title = null) {
                    SettingsEntryRow(
                        Icons.Outlined.Tune,
                        stringResource(R.string.st_home_entry_general),
                        stringResource(R.string.st_home_summary_general, themeLabel(ThemeState.mode), languageLabel(AppLocale.mode)),
                    ) { onOpen(SettingsRoute.GENERAL) }
                    SettingsEntryRow(
                        Icons.Outlined.HealthAndSafety,
                        stringResource(R.string.st_home_entry_reliability),
                        when {
                            need > 0 -> stringResource(R.string.st_rel_summary_need, need)
                            unknown > 0 -> stringResource(R.string.st_home_reliability_unknown, unknown)
                            else -> stringResource(R.string.st_rel_summary_all_ok)
                        },
                        summaryColor = if (need > 0) statusColor(StepStatus.RESTRICTED) else if (unknown > 0) c.textSecondary else c.accent,
                    ) { onOpen(SettingsRoute.RELIABILITY) }
                    SettingsEntryRow(
                        Icons.Outlined.Notifications,
                        stringResource(R.string.st_home_entry_notifications),
                        stringResource(if (store.notifyOnTaskRun) R.string.st_home_summary_notifications_on else R.string.st_home_summary_notifications_off),
                    ) { onOpen(SettingsRoute.NOTIFICATIONS) }
                    SettingsEntryRow(
                        Icons.Outlined.Bolt,
                        stringResource(R.string.st_home_entry_automation),
                        if (http.port != null) stringResource(R.string.st_http_status_listening, http.port!!) else stringResource(R.string.st_http_status_stopped),
                    ) { onOpen(SettingsRoute.AUTOMATION) }
                    SettingsEntryRow(
                        Icons.Outlined.Storage,
                        stringResource(R.string.st_home_entry_data),
                        lastBackup?.let { stringResource(R.string.st_home_summary_last_backup, formatTimestamp(it, "MM-dd HH:mm")) }
                            ?: stringResource(R.string.st_home_summary_no_backup),
                    ) { onOpen(SettingsRoute.DATA) }
                    SettingsEntryRow(
                        Icons.Outlined.Info,
                        stringResource(R.string.st_home_entry_about),
                        stringResource(R.string.st_home_summary_version, BuildConfig.VERSION_NAME),
                        showDivider = false,
                    ) { onOpen(SettingsRoute.ABOUT) }
                }
                Spacer(Modifier.height(32.dp))
            }
        }
    }
}

@Composable
private fun ReliabilityHomeCard(need: Int, unknown: Int, onClick: () -> Unit) {
    val c = LocalAutoColors.current
    val warn = statusColor(StepStatus.RESTRICTED)
    val ok = need == 0 && unknown == 0
    Row(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(20.dp)).background(c.card)
            .clickable { onClick() }.padding(16.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            Modifier.size(40.dp).clip(RoundedCornerShape(12.dp))
                .background((if (ok) c.accent else warn).copy(alpha = 0.14f)),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                if (ok) Icons.Outlined.CheckCircle else Icons.Outlined.WarningAmber,
                null,
                tint = if (ok) c.accent else warn,
                modifier = Modifier.size(22.dp),
            )
        }
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(stringResource(R.string.st_home_status_title), color = c.textPrimary, fontWeight = FontWeight.SemiBold)
            Text(
                when {
                    need > 0 && unknown > 0 -> stringResource(R.string.st_rel_summary_need_unknown, need, unknown)
                    need > 0 -> stringResource(R.string.st_rel_summary_need, need)
                    unknown > 0 -> stringResource(R.string.st_home_reliability_unknown, unknown)
                    else -> stringResource(R.string.st_rel_summary_all_ok)
                },
                color = if (ok) c.accent else warn,
                style = MaterialTheme.typography.bodySmall,
                modifier = Modifier.padding(top = 2.dp),
            )
        }
        if (!ok) {
            Text(stringResource(R.string.st_home_fix), color = c.accent, fontWeight = FontWeight.Medium, style = MaterialTheme.typography.labelLarge)
            Spacer(Modifier.width(4.dp))
        }
        Icon(Icons.Outlined.ChevronRight, null, tint = c.textTertiary, modifier = Modifier.size(18.dp))
    }
}

@Composable
private fun SettingsEntryRow(
    icon: ImageVector,
    title: String,
    summary: String,
    summaryColor: Color? = null,
    showDivider: Boolean = true,
    onClick: () -> Unit,
) {
    val c = LocalAutoColors.current
    Row(
        Modifier.fillMaxWidth().clickable { onClick() }
            .heightIn(min = 64.dp).padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            Modifier.size(40.dp).clip(RoundedCornerShape(12.dp)).background(c.cardHigh),
            contentAlignment = Alignment.Center,
        ) {
            Icon(icon, null, tint = c.accent, modifier = Modifier.size(21.dp))
        }
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f)) {
            Text(title, color = c.textPrimary, fontWeight = FontWeight.Medium)
            Text(
                summary,
                color = summaryColor ?: c.textTertiary,
                style = MaterialTheme.typography.bodySmall,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(top = 2.dp),
            )
        }
        Spacer(Modifier.width(8.dp))
        Icon(Icons.Outlined.ChevronRight, null, tint = c.textTertiary, modifier = Modifier.size(18.dp))
    }
    if (showDivider) SettingsDivider()
}

/** 二级页顶栏：返回箭头 + 标题。 */
@Composable
fun SettingsTopBar(title: String, onBack: (() -> Unit)?) {
    val c = LocalAutoColors.current
    Row(
        Modifier.fillMaxWidth()
            .padding(start = if (onBack == null) 20.dp else 4.dp, end = 20.dp, top = 6.dp, bottom = 6.dp)
            .heightIn(min = 48.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (onBack != null) {
            IconButton(onClick = onBack) {
                Icon(Icons.Outlined.ArrowBack, contentDescription = stringResource(R.string.doc_back), tint = c.textPrimary)
            }
            Spacer(Modifier.width(4.dp))
        }
        Text(
            title,
            color = c.textPrimary,
            fontWeight = FontWeight.Bold,
            style = MaterialTheme.typography.headlineSmall,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
        )
    }
    Hairline()
}

@Composable
fun SettingsSection(title: String?, content: @Composable ColumnScope.() -> Unit) {
    val c = LocalAutoColors.current
    if (title != null) {
        Text(
            title,
            color = c.textTertiary,
            fontWeight = FontWeight.SemiBold,
            style = MaterialTheme.typography.labelMedium,
            modifier = Modifier.padding(start = 4.dp, bottom = 8.dp),
        )
    }
    Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(20.dp)).background(c.card), content = content)
}

@Composable
fun SettingsDivider(startInset: Dp = 16.dp) {
    Hairline(Modifier.padding(start = startInset))
}

@Composable
fun ToggleRow(
    title: String,
    desc: String,
    checked: Boolean,
    showDivider: Boolean = true,
    onChange: (Boolean) -> Unit,
) {
    val c = LocalAutoColors.current
    Row(
        Modifier.fillMaxWidth().heightIn(min = 56.dp).padding(horizontal = 16.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(title, color = c.textPrimary, fontWeight = FontWeight.Medium)
            Text(desc, color = c.textTertiary, style = MaterialTheme.typography.labelSmall, modifier = Modifier.padding(top = 2.dp))
        }
        Spacer(Modifier.width(12.dp))
        Switch(
            checked = checked,
            onCheckedChange = onChange,
            colors = SwitchDefaults.colors(
                checkedThumbColor = c.bg, checkedTrackColor = c.accent,
                uncheckedThumbColor = c.textTertiary, uncheckedTrackColor = c.cardHigh,
            ),
        )
    }
    if (showDivider) SettingsDivider()
}

@Composable
fun InfoRow(title: String, value: String, showDivider: Boolean = true) {
    val c = LocalAutoColors.current
    Row(
        Modifier.fillMaxWidth().heightIn(min = 48.dp).padding(horizontal = 16.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        // 两侧都用 weight 平分宽度：英文值文本很长时不会把标题挤到 0 宽
        Text(title, color = c.textPrimary, fontWeight = FontWeight.Medium, modifier = Modifier.weight(1f))
        Spacer(Modifier.width(12.dp))
        Text(
            value,
            color = c.textSecondary,
            style = MaterialTheme.typography.bodySmall,
            textAlign = TextAlign.End,
            modifier = Modifier.weight(1f),
        )
    }
    if (showDivider) SettingsDivider()
}

@Composable
fun ActionRow(
    icon: ImageVector,
    title: String,
    desc: String,
    danger: Boolean = false,
    showDivider: Boolean = true,
    onClick: () -> Unit,
) {
    val c = LocalAutoColors.current
    Row(
        Modifier.fillMaxWidth().clickable { onClick() }
            .heightIn(min = 64.dp).padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            Modifier.size(36.dp).clip(RoundedCornerShape(10.dp)).background(c.cardHigh),
            contentAlignment = Alignment.Center,
        ) {
            Icon(icon, null, tint = if (danger) c.danger else c.textSecondary, modifier = Modifier.size(20.dp))
        }
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(title, color = if (danger) c.danger else c.textPrimary, fontWeight = FontWeight.Medium)
            Text(desc, color = c.textTertiary, style = MaterialTheme.typography.labelSmall, modifier = Modifier.padding(top = 2.dp))
        }
        Spacer(Modifier.width(8.dp))
        Icon(Icons.Outlined.ChevronRight, null, tint = c.textTertiary, modifier = Modifier.size(18.dp))
    }
    if (showDivider) SettingsDivider(56.dp)
}

@Composable
fun PermissionRow(ctx: Context, perm: Permissions.Perm, refreshKey: Int, showDivider: Boolean = true) {
    val c = LocalAutoColors.current
    val relevant = remember(refreshKey) { Permissions.isRelevant(ctx, perm) }
    val granted = remember(refreshKey) { Permissions.isGranted(ctx, perm) }
    Row(
        Modifier.fillMaxWidth().clickable(enabled = relevant) { Permissions.openSettingsFor(ctx, perm) }
            .heightIn(min = 56.dp).padding(horizontal = 16.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(stringResource(perm.titleRes), color = c.textPrimary, fontWeight = FontWeight.Medium)
            Text(stringResource(perm.descRes), color = c.textTertiary, style = MaterialTheme.typography.labelSmall, modifier = Modifier.padding(top = 2.dp))
        }
        Spacer(Modifier.width(12.dp))
        when {
            !relevant -> Pill(stringResource(R.string.st_perm_not_applicable), bg = c.cardHigh, fg = c.textTertiary)
            granted -> Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Outlined.CheckCircle, null, tint = c.accent, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(4.dp))
                Text(stringResource(R.string.st_perm_granted), color = c.accent, style = MaterialTheme.typography.labelMedium)
            }
            else -> Pill(stringResource(R.string.st_perm_go_grant), bg = c.accent, fg = c.bg)
        }
    }
    if (showDivider) SettingsDivider()
}

@Composable
fun languageLabel(mode: String): String = when (mode) {
    AppLocale.ZH -> stringResource(R.string.st_language_zh)
    AppLocale.EN -> stringResource(R.string.st_language_en)
    else -> stringResource(R.string.st_language_follow_system)
}

@Composable
fun themeLabel(mode: String): String = when (mode) {
    ThemeMode.AMOLED -> stringResource(R.string.st_theme_amoled)
    ThemeMode.LIGHT -> stringResource(R.string.st_theme_light)
    ThemeMode.SYSTEM -> stringResource(R.string.st_theme_system)
    else -> stringResource(R.string.st_theme_dark)
}

/** 语言选择：行点击弹出单选对话框，选完立即重建当前 Activity。 */
@Composable
fun LanguageRow() {
    val ctx = LocalContext.current
    val c = LocalAutoColors.current
    var show by remember { mutableStateOf(false) }
    val current = AppLocale.mode
    Column(Modifier.fillMaxWidth().clickable { show = true }.padding(horizontal = 16.dp, vertical = 12.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(
                Modifier.size(36.dp).clip(RoundedCornerShape(10.dp)).background(c.cardHigh),
                contentAlignment = Alignment.Center,
            ) {
                Icon(Icons.Outlined.Language, null, tint = c.textSecondary, modifier = Modifier.size(20.dp))
            }
            Spacer(Modifier.width(12.dp))
            Text(stringResource(R.string.st_language_title), color = c.textPrimary, fontWeight = FontWeight.Medium, modifier = Modifier.weight(1f))
            Spacer(Modifier.width(8.dp))
            Text(languageLabel(current), color = c.textSecondary, style = MaterialTheme.typography.bodySmall)
            Spacer(Modifier.width(4.dp))
            Icon(Icons.Outlined.ChevronRight, null, tint = c.textTertiary, modifier = Modifier.size(18.dp))
        }
        Text(
            stringResource(R.string.st_language_desc),
            color = c.textTertiary,
            style = MaterialTheme.typography.labelSmall,
            modifier = Modifier.padding(start = 48.dp, top = 2.dp),
        )
    }
    if (show) {
        AlertDialog(
            onDismissRequest = { show = false },
            title = { Text(stringResource(R.string.st_language_dialog_title)) },
            text = {
                Column {
                    AppLocale.all.forEach { mode ->
                        Row(
                            Modifier.fillMaxWidth().clickable {
                                show = false
                                if (mode != current) {
                                    AppLocale.set(ctx, mode)
                                    (ctx as? Activity)?.recreate()
                                }
                            }.padding(vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            RadioButton(selected = current == mode, onClick = null)
                            Spacer(Modifier.width(12.dp))
                            Text(languageLabel(mode), color = c.textPrimary)
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { show = false }) { Text(stringResource(R.string.st_btn_cancel), color = c.accent) }
            },
        )
    }
}

/** 主题四档：2×2 网格卡片，避免单行四等分把英文长标签挤在一起。 */
@Composable
fun ThemeModeRow(ctx: Context) {
    val c = LocalAutoColors.current
    val current = ThemeState.mode
    val options = listOf(
        Triple(ThemeMode.DARK, R.string.st_theme_dark, Icons.Outlined.DarkMode),
        Triple(ThemeMode.AMOLED, R.string.st_theme_amoled, Icons.Outlined.Contrast),
        Triple(ThemeMode.LIGHT, R.string.st_theme_light, Icons.Outlined.LightMode),
        Triple(ThemeMode.SYSTEM, R.string.st_theme_system, Icons.Outlined.BrightnessAuto),
    )
    Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 14.dp)) {
        Text(stringResource(R.string.st_theme_title), color = c.textPrimary, fontWeight = FontWeight.Medium)
        Text(stringResource(R.string.st_theme_desc), color = c.textTertiary, style = MaterialTheme.typography.labelSmall, modifier = Modifier.padding(top = 2.dp))
        Spacer(Modifier.height(12.dp))
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            options.chunked(2).forEach { row ->
                Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    row.forEach { (value, labelRes, icon) ->
                        val selected = current == value
                        Row(
                            Modifier.weight(1f).fillMaxHeight().heightIn(min = 56.dp)
                                .clip(RoundedCornerShape(14.dp))
                                .background(if (selected) c.accent.copy(alpha = if (c.isDark) 0.16f else 0.12f) else c.cardHigh)
                                .border(1.dp, if (selected) c.accent else Color.Transparent, RoundedCornerShape(14.dp))
                                .clickable { if (!selected) ThemeState.set(ctx, value) }
                                .padding(horizontal = 10.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.Center,
                        ) {
                            Icon(icon, null, tint = if (selected) c.accent else c.textSecondary, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(8.dp))
                            Text(
                                stringResource(labelRes),
                                color = if (selected) c.accent else c.textPrimary,
                                fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                                fontSize = 13.sp,
                                maxLines = 2,
                                softWrap = true,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                }
            }
        }
    }
}
