package io.github.simon1uo.autopilot.ui

import androidx.activity.compose.BackHandler
import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Checklist
import androidx.compose.material.icons.outlined.History
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import io.github.simon1uo.autopilot.R
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.viewmodel.compose.viewModel
import io.github.simon1uo.autopilot.model.Task
import io.github.simon1uo.autopilot.ui.theme.LocalAutoColors
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

private enum class Screen { TASKS, HISTORY, SETTINGS, EDIT, PRIVACY, LICENSES }

@Composable
fun AutoPilotNav(vm: TaskViewModel = viewModel(), initialHistoryTaskId: Long? = null) {
    val colors = LocalAutoColors.current
    var screen by rememberSaveable { mutableStateOf(if (initialHistoryTaskId != null) Screen.HISTORY else Screen.TASKS) }
    var editSession by rememberSaveable { mutableIntStateOf(0) }
    var editingJson by rememberSaveable { mutableStateOf<String?>(null) }
    val editing = remember(editingJson) { editingJson?.let { Json.decodeFromString<Task>(it) } }
    var creating by rememberSaveable { mutableStateOf(false) }
    var taskFilter by rememberSaveable { mutableStateOf<Long?>(initialHistoryTaskId) }
    var filterRequest by rememberSaveable { mutableIntStateOf(if (initialHistoryTaskId != null) 1 else 0) }
    val stateHolder = rememberSaveableStateHolder()
    val snackbar = remember { SnackbarHostState() }
    val undoLabel = stringResource(R.string.action_undo)

    LifecycleResumeEffect(vm) {
        vm.reloadAll()
        onPauseOrDispose {}
    }
    LaunchedEffect(vm) {
        vm.messages.collect { message ->
            val result = snackbar.showSnackbar(
                message.text,
                actionLabel = if (message.undo.isNotEmpty()) undoLabel else null,
                withDismissAction = message.undo.isNotEmpty(),
                duration = if (message.undo.isNotEmpty()) SnackbarDuration.Long else SnackbarDuration.Short,
            )
            if (result == SnackbarResult.ActionPerformed) vm.restoreTasks(message.undo)
        }
    }

    BackHandler(enabled = screen != Screen.TASKS && screen != Screen.EDIT) {
        screen = when (screen) {
            Screen.PRIVACY, Screen.LICENSES -> Screen.SETTINGS
            else -> Screen.TASKS
        }
    }

    val tabs = listOf(
        Triple(Screen.TASKS, stringResource(R.string.nav_tasks), Icons.Outlined.Checklist),
        Triple(Screen.HISTORY, stringResource(R.string.nav_history), Icons.Outlined.History),
        Triple(Screen.SETTINGS, stringResource(R.string.nav_settings), Icons.Outlined.Settings),
    )
    Scaffold(
        containerColor = colors.bg,
        snackbarHost = { SnackbarHost(snackbar) },
        bottomBar = {
            if (tabs.any { it.first == screen }) {
                NavigationBar(containerColor = colors.card) {
                    tabs.forEach { (tab, label, icon) ->
                        NavigationBarItem(
                            selected = screen == tab,
                            onClick = { screen = tab },
                            icon = { Icon(icon, contentDescription = null) },
                            label = { Text(label) },
                            colors = NavigationBarItemDefaults.colors(
                                indicatorColor = colors.accent, selectedIconColor = colors.onAccent,
                                selectedTextColor = colors.textPrimary, unselectedIconColor = colors.textSecondary,
                                unselectedTextColor = colors.textSecondary,
                            ),
                        )
                    }
                }
            }
        },
    ) { padding ->
        Crossfade(screen, Modifier.fillMaxSize().padding(padding).consumeWindowInsets(padding),
            animationSpec = tween(180), label = "AutoPilot navigation") { page ->
            val stateKey = if (page == Screen.EDIT) "EDIT-$editSession" else page.name
            stateHolder.SaveableStateProvider(stateKey) {
                when (page) {
                    Screen.TASKS -> TaskListScreen(
                        vm, onNew = { editSession++; editingJson = Json.encodeToString(it); creating = true; screen = Screen.EDIT },
                        onEdit = { editSession++; editingJson = Json.encodeToString(it); creating = false; screen = Screen.EDIT },
                        onOpenSettings = { screen = Screen.SETTINGS },
                        onOpenHistory = { taskFilter = it; filterRequest++; screen = Screen.HISTORY },
                    )
                    Screen.EDIT -> editing?.let { initial ->
                        val closeEditor = {
                            stateHolder.removeState(stateKey)
                            screen = Screen.TASKS
                        }
                        TaskEditScreen(
                            initial, isNew = creating, active = screen == Screen.EDIT,
                            onSave = { task, finished -> vm.save(task, creating, closeEditor, finished) },
                            onCancel = closeEditor,
                        )
                    }
                    Screen.HISTORY -> HistoryScreen(vm, taskFilter, filterRequest) { taskFilter = null }
                    Screen.SETTINGS -> SettingsScreen(vm,
                        onShowPrivacy = { screen = Screen.PRIVACY },
                        onShowLicenses = { screen = Screen.LICENSES },
                    )
                    Screen.PRIVACY -> TextDocScreen(stringResource(R.string.doc_privacy_title), stringResource(R.string.doc_privacy_body)) { screen = Screen.SETTINGS }
                    Screen.LICENSES -> TextDocScreen(stringResource(R.string.doc_licenses_title), stringResource(R.string.doc_licenses_body)) { screen = Screen.SETTINGS }
                }
            }
        }
    }
}
