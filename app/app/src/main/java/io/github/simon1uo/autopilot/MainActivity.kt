package io.github.simon1uo.autopilot

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import io.github.simon1uo.autopilot.control.HttpServerService
import io.github.simon1uo.autopilot.data.AppLocale
import io.github.simon1uo.autopilot.data.SettingsStore
import io.github.simon1uo.autopilot.data.TaskRepository
import io.github.simon1uo.autopilot.engine.AppUpdater
import io.github.simon1uo.autopilot.engine.EventMonitorService
import io.github.simon1uo.autopilot.model.TriggerType
import io.github.simon1uo.autopilot.engine.UpdateChecker
import io.github.simon1uo.autopilot.ui.AutoPilotNav
import io.github.simon1uo.autopilot.ui.theme.AutoPilotTheme
import io.github.simon1uo.autopilot.ui.theme.ThemeState
import kotlinx.coroutines.launch

class MainActivity : ComponentActivity() {
    companion object {
        const val EXTRA_OPEN_HISTORY_TASK_ID = "open_history_task_id"
    }

    override fun attachBaseContext(newBase: Context) {
        super.attachBaseContext(AppLocale.wrap(newBase))
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // 应用在前台时启动内嵌 HTTP 控制服务（后台启动会被系统拒绝）
        runCatching { if (SettingsStore(this).httpAutoStart) io.github.simon1uo.autopilot.control.HttpServerService.start(this) }
        runCatching {
            if (SettingsStore(this).eventMonitorEnabled &&
                TaskRepository(this).load().any { it.triggerType == TriggerType.EVENT }
            ) EventMonitorService.start(this) else EventMonitorService.stop(this)
        }
        ThemeState.init(this)
        val openTask = intent?.getLongExtra(EXTRA_OPEN_HISTORY_TASK_ID, 0L)?.takeIf { it > 0 }
        setContent {
            AutoPilotTheme(mode = ThemeState.mode) {
                Surface(modifier = Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
                    AutoPilotNav(initialHistoryTaskId = openTask)
                    StartupUpdateCheck()
                }
            }
        }
    }
}

/** 启动时自动检查更新（可在设置里关闭）。direct 版支持应用内下载安装；foss 版不检查。 */
@Composable
private fun StartupUpdateCheck() {
    val ctx = LocalContext.current
    val store = remember { SettingsStore(ctx) }
    val scope = rememberCoroutineScope()
    var update by remember { mutableStateOf<UpdateChecker.Result?>(null) }
    var shown by remember { mutableStateOf(false) }
    var downloading by remember { mutableStateOf(false) }
    var progress by remember { mutableStateOf(0) }

    LaunchedEffect(Unit) {
        if (!BuildConfig.SELF_UPDATE) return@LaunchedEffect
        if (!store.autoCheckUpdate) return@LaunchedEffect
        val r = UpdateChecker.check()
        if (r.hasUpdate && r.latestVersion != store.lastCheckedUpdateVersion) {
            update = r; shown = true
            store.lastCheckedUpdateVersion = r.latestVersion
        }
    }

    update?.let { r ->
        if (shown) AlertDialog(
            onDismissRequest = { if (!downloading) shown = false },
            title = { Text(if (downloading) stringResource(R.string.mn_updating) else stringResource(R.string.mn_update_found)) },
            text = {
                Text(
                    if (downloading) stringResource(R.string.mn_downloading, r.latestVersion, progress)
                    else stringResource(R.string.mn_update_available, r.latestVersion, r.currentVersion)
                )
            },
            confirmButton = {
                TextButton(enabled = !downloading, onClick = {
                    val canSelfUpdate = BuildConfig.SELF_UPDATE && r.apkUrl.isNotBlank()
                    if (canSelfUpdate) {
                        if (!AppUpdater.canInstall(ctx)) {
                            AppUpdater.openInstallPermission(ctx)
                            android.widget.Toast.makeText(ctx, ctx.getString(R.string.mn_install_permission), android.widget.Toast.LENGTH_LONG).show()
                        } else {
                            downloading = true
                            scope.launch {
                                runCatching { AppUpdater.downloadAndInstall(ctx, r.apkUrl, r.apkSha256) { progress = it } }
                                    .onFailure { android.widget.Toast.makeText(ctx, ctx.getString(R.string.mn_update_failed, it.message ?: ""), android.widget.Toast.LENGTH_LONG).show() }
                                downloading = false
                                shown = false
                            }
                        }
                    } else {
                        shown = false
                        runCatching {
                            ctx.startActivity(Intent(Intent.ACTION_VIEW,
                                Uri.parse(if (r.releaseUrl.isNotBlank()) r.releaseUrl else "https://github.com/simon1uo/AutoPilot/releases")).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                        }
                    }
                }) { Text(if (BuildConfig.SELF_UPDATE && r.apkUrl.isNotBlank()) stringResource(R.string.mn_update_now) else stringResource(R.string.mn_go_download)) }
            },
            dismissButton = { if (!downloading) TextButton(onClick = { shown = false }) { Text(stringResource(R.string.mn_later)) } },
        )
    }
}
