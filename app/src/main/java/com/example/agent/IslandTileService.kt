package com.example.agent

import android.service.quicksettings.Tile
import android.service.quicksettings.TileService

/** Pull-down Quick Settings tile: one tap toggles the ULTRON Dynamic Island anywhere. */
class IslandTileService : TileService() {
    override fun onStartListening() {
        update()
    }

    override fun onClick() {
        val on = !DynamicIslandService.enabled(applicationContext)
        DynamicIslandService.setEnabled(applicationContext, on)
        update()
    }

    private fun update() {
        val tile = qsTile ?: return
        val on = DynamicIslandService.enabled(applicationContext)
        tile.state = if (on) Tile.STATE_ACTIVE else Tile.STATE_INACTIVE
        tile.subtitle = if (on) "Island ON — ek tap mein ULTRON" else "Island OFF"
        tile.updateTile()
    }
}
