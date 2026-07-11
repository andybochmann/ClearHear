package com.clearhear.app

import android.app.PendingIntent
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.graphics.drawable.Icon
import android.os.Build
import android.service.quicksettings.Tile
import android.service.quicksettings.TileService

/**
 * Quick Settings tile to start/stop the relay from the notification shade.
 *
 * Stopping happens directly. Starting opens the app first: Android 12+
 * delivers silence to microphones opened while the app is in the background,
 * so mic capture must begin from a foreground activity.
 */
class RelayTileService : TileService() {

    override fun onStartListening() {
        super.onStartListening()
        updateTile()
    }

    override fun onClick() {
        if (RelayController.state.value.isRunning) {
            startService(
                Intent(this, AudioRelayService::class.java).setAction(AudioRelayService.ACTION_STOP)
            )
        } else {
            val intent = Intent(this, MainActivity::class.java)
                .setAction(MainActivity.ACTION_AUTO_START)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
                startActivityAndCollapse(
                    PendingIntent.getActivity(
                        this,
                        2,
                        intent,
                        PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
                    )
                )
            } else {
                @Suppress("DEPRECATION", "StartActivityAndCollapseDeprecated")
                startActivityAndCollapse(intent)
            }
        }
        updateTile()
    }

    private fun updateTile() {
        val tile = qsTile ?: return
        val running = RelayController.state.value.isRunning
        tile.state = if (running) Tile.STATE_ACTIVE else Tile.STATE_INACTIVE
        tile.label = getString(R.string.app_name)
        tile.subtitle = getString(if (running) R.string.tile_on else R.string.tile_off)
        tile.icon = Icon.createWithResource(this, R.drawable.ic_mic)
        tile.updateTile()
    }

    companion object {
        /** Ask the system to rebind the tile so it reflects the current relay state. */
        fun requestUpdate(context: Context) {
            runCatching {
                requestListeningState(context, ComponentName(context, RelayTileService::class.java))
            }
        }
    }
}
