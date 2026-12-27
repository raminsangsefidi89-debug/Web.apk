package com.ramin.modemglass.data

import android.content.Intent
import android.graphics.drawable.Icon
import android.service.quicksettings.Tile
import android.service.quicksettings.TileService
import com.ramin.modemglass.MainActivity
import com.ramin.modemglass.R

/** کاشی تنظیمات سریع برای باز کردن سریع پنل مودم */
class RouterTileService : TileService() {

    override fun onStartListening() {
        super.onStartListening()
        try {
            val tile = qsTile ?: return
            tile.label = getString(R.string.tile_label)
            tile.state = Tile.STATE_INACTIVE
            tile.icon = Icon.createWithResource(this, R.drawable.ic_tile)
            tile.updateTile()
        } catch (_: Throwable) {
        }
    }

    override fun onClick() {
        super.onClick()
        try {
            val intent = Intent(this, MainActivity::class.java).apply {
                putExtra("screen", "router")
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            startActivityAndCollapse(intent)
        } catch (_: Throwable) {
            try {
                @Suppress("DEPRECATION")
                startActivityAndCollapse(Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            } catch (_: Throwable) {
            }
        }
    }
}
