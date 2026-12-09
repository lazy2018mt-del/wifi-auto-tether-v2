package com.example.wifiautotether

import android.app.ActivityManager
import android.content.Context
import android.content.Intent
import android.service.quicksettings.Tile
import android.service.quicksettings.TileService
import androidx.core.content.ContextCompat

class MonitorTileService : TileService() {

    override fun onStartListening() {
        super.onStartListening()
        refreshTileState()
    }

    override fun onClick() {
        super.onClick()
        val currentlyRunning = isServiceRunning(WifiMonitorService::class.java)
        val serviceIntent = Intent(this, WifiMonitorService::class.java)

        if (currentlyRunning) {
            stopService(serviceIntent)
        } else {
            ContextCompat.startForegroundService(this, serviceIntent)
        }

        // 稍微等服务状态落位后再刷新磁贴外观
        qsTile?.let { tile ->
            tile.state = if (currentlyRunning) Tile.STATE_INACTIVE else Tile.STATE_ACTIVE
            tile.label = "Wi-Fi 热点监控"
            tile.subtitle = if (currentlyRunning) "已停止" else "监控中"
            tile.updateTile()
        }
    }

    private fun refreshTileState() {
        val tile = qsTile ?: return
        val running = isServiceRunning(WifiMonitorService::class.java)
        tile.state = if (running) Tile.STATE_ACTIVE else Tile.STATE_INACTIVE
        tile.label = "Wi-Fi 热点监控"
        tile.subtitle = if (running) "监控中" else "已停止"
        tile.updateTile()
    }

    @Suppress("DEPRECATION")
    private fun isServiceRunning(serviceClass: Class<*>): Boolean {
        val am = getSystemService(Context.ACTIVITY_SERVICE) as? ActivityManager ?: return false
        return am.getRunningServices(Int.MAX_VALUE).any { it.service.className == serviceClass.name }
    }
}
