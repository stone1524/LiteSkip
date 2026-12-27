package com.litejump.app.engine

import android.os.Build
import android.service.quicksettings.Tile
import android.service.quicksettings.TileService
import com.litejump.app.R
import com.litejump.app.rules.RuleRepository
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

/** 下拉快捷栏里的总开关磁贴, 长按可编辑快捷栏把它拖出来 */
class SkipTileService : TileService() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var listening: Job? = null

    override fun onStartListening() {
        super.onStartListening()
        listening?.cancel()
        listening = scope.launch {
            RuleRepository.ready.first { it }
            combine(RuleRepository.masterEnabled, SkipService.connection) { master, connected ->
                master to connected
            }.collect { (master, connected) -> render(master, connected) }
        }
    }

    override fun onStopListening() {
        listening?.cancel()
        listening = null
        super.onStopListening()
    }

    override fun onDestroy() {
        scope.cancel()
        super.onDestroy()
    }

    override fun onClick() {
        super.onClick()
        RuleRepository.toggleMaster()
    }

    private fun render(master: Boolean, connected: Boolean) {
        val tile = qsTile ?: return
        val status = getString(when {
            !master -> R.string.master_off
            !connected -> R.string.master_waiting
            else -> R.string.master_on
        })
        val description = getString(R.string.app_name) + " · " + status
        tile.state = if (master && connected) Tile.STATE_ACTIVE else Tile.STATE_INACTIVE
        tile.contentDescription = description
        if (Build.VERSION.SDK_INT >= 29) tile.subtitle = status else tile.label = description
        tile.updateTile()
    }
}
