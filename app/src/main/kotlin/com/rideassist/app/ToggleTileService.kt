package com.rideassist.app

import android.service.quicksettings.Tile
import android.service.quicksettings.TileService

/** Quick-settings tile = the same master switch as the one in the app. */
class ToggleTileService : TileService() {
    override fun onStartListening() = render()

    override fun onClick() {
        val store = Store(this)
        store.master = !store.master
        render()
    }

    private fun render() {
        val tile = qsTile ?: return
        tile.state = if (Store(this).master) Tile.STATE_ACTIVE else Tile.STATE_INACTIVE
        tile.updateTile()
    }
}
