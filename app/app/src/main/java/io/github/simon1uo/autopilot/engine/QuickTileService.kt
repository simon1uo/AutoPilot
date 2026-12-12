package io.github.simon1uo.autopilot.engine

import android.service.quicksettings.Tile
import android.service.quicksettings.TileService
import io.github.simon1uo.autopilot.data.SettingsStore
import io.github.simon1uo.autopilot.data.TaskRepository

/**
 * 快捷设置磁贴：一键触发 SettingsStore.tileTaskId 指定的任务。
 * 未选择任务（id <= 0）或任务不存在时不执行任何操作。
 */
class QuickTileService : TileService() {
    override fun onStartListening() {
        super.onStartListening()
        try {
            val id = SettingsStore(this).tileTaskId
            val name = if (id > 0) {
                runCatching { TaskRepository(this).load().firstOrNull { it.id == id }?.name }.getOrNull()
            } else null
            val tile = qsTile ?: return
            tile.label = name ?: "AutoPilot"
            tile.state = if (name != null) Tile.STATE_ACTIVE else Tile.STATE_INACTIVE
            tile.updateTile()
        } catch (e: Exception) {
            // 磁贴状态更新失败不应崩溃
        }
    }

    override fun onClick() {
        super.onClick()
        try {
            val id = SettingsStore(this).tileTaskId
            if (id > 0 && TaskRepository(this).load().any { it.id == id }) {
                TaskRunnerService.enqueue(this, id, "TILE")
            }
        } catch (e: Exception) {
            // 触发失败不应崩溃
        }
    }
}
