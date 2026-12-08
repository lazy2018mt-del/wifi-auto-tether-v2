package com.example.wifiautotether

import android.util.Log
import java.io.DataOutputStream

object RootHelper {
    private const val TAG = "RootHelper"
    private const val DEFAULT_CLASH_PKG = "com.follow.clash"
    private const val DEFAULT_CLASH_TILE = "com.follow.clash/com.follow.clash.TileService"
    private const val WEB3_PKG = "com.web3jsq.web3jsq"
    private const val WEB3_TILE = "com.web3jsq.web3jsq/com.web3jsq.VpnTileService"

    fun execRoot(vararg commands: String): String {
        val output = StringBuilder()
        try {
            val process = Runtime.getRuntime().exec("su")
            val os = DataOutputStream(process.outputStream)
            for (cmd in commands) {
                os.writeBytes("$cmd\n")
            }
            os.writeBytes("exit\n")
            os.flush()
            process.waitFor()
            output.append(process.inputStream.bufferedReader().readText())
            val err = process.errorStream.bufferedReader().readText()
            if (output.isNotEmpty()) Log.d(TAG, "Root stdout: $output")
            if (err.isNotEmpty()) Log.w(TAG, "Root stderr: $err")
        } catch (e: Exception) {
            Log.e(TAG, "Root exec failed", e)
        }
        return output.toString().trim()
    }

    fun getCurrentWifiSsid(): String? {
        val status = execRoot("cmd wifi status")
        val regex = Regex("""connected to "([^"]+)"""")
        val match = regex.find(status)
        if (match != null) {
            return match.groupValues[1]
        }
        val dump = execRoot("dumpsys wifi | grep -E 'mWifiInfo SSID:|SSID:'")
        val dumpRegex = Regex("""SSID:\s*"?([^",\n]+)"?""")
        val dumpMatch = dumpRegex.find(dump)
        val ssid = dumpMatch?.groupValues?.get(1)
        return if (ssid.isNullOrBlank() || ssid == "<unknown ssid>") null else ssid
    }

    fun isVpnActive(): Boolean {
        val ifconfig = execRoot("ip addr show")
        return ifconfig.contains("tun0:") || ifconfig.contains("wg0:")
    }

    fun isHotspotActive(): Boolean {
        val status = execRoot("cmd wifi status")
        if (status.contains("SoftAp", ignoreCase = true) || status.contains("tethered", ignoreCase = true)) {
            return true
        }
        val ifaddr = execRoot("ip addr show")
        return ifaddr.contains("wlan1:") || ifaddr.contains("ap0:") || ifaddr.contains("swlan0:")
    }

    /**
     * 按传入的热点名称和密码开启热点（WPA2 密码至少 8 位），指定 5GHz 频段，并尽量关闭无设备自动休眠
     */
    fun setHotspotEnabled(enable: Boolean, ssid: String = "AP", password: String = "12345678") {
        if (enable) {
            val cleanSsid = ssid.trim().ifEmpty { "AP" }
            val cleanPass = password.trim().let { if (it.length >= 8) it else "12345678" }
            execRoot(
                "settings put global soft_ap_timeout_enabled 0 2>/dev/null || true",
                "settings put system soft_ap_timeout_enabled 0 2>/dev/null || true",
                "cmd wifi force-softap-band enabled 5 2>/dev/null || true",
                "cmd wifi start-softap $cleanSsid wpa2 $cleanPass -b 5 || cmd wifi start-softap $cleanSsid wpa2 $cleanPass"
            )
        } else {
            execRoot(
                "cmd wifi stop-softap",
                "cmd wifi force-softap-band disabled 2>/dev/null || true"
            )
        }
    }

    /**
     * 如果热点被系统自动关掉，重新拉起
     */
    fun ensureHotspotAlive(ssid: String, password: String) {
        if (!isHotspotActive()) {
            setHotspotEnabled(true, ssid, password)
        }
    }

    fun setVpnEnabled(enable: Boolean, vpnPackage: String, tileComponent: String) {
        val targetPkg = vpnPackage.ifBlank { DEFAULT_CLASH_PKG }
        val targetTile = when {
            tileComponent.isNotBlank() -> tileComponent.trim()
            targetPkg == WEB3_PKG -> WEB3_TILE
            targetPkg == DEFAULT_CLASH_PKG -> DEFAULT_CLASH_TILE
            else -> "$targetPkg/$targetPkg.TileService"
        }
        val active = isVpnActive()

        if (enable) {
            if (active) return
            execRoot("cmd statusbar click-tile $targetTile")
        } else {
            if (!active) return
            execRoot("cmd statusbar click-tile $targetTile")
            Thread.sleep(1200)
            if (isVpnActive()) {
                execRoot("am force-stop $targetPkg")
            }
        }
    }

    fun getInstalledVpnTiles(): List<Pair<String, String>> {
        val result = mutableListOf<Pair<String, String>>()
        val raw = execRoot("pm query-services -a android.service.quicksettings.action.QS_TILE")
        val regex = Regex("""([a-zA-Z0-9_.]+)/([a-zA-Z0-9_.$]+)""")
        regex.findAll(raw).forEach { match ->
            val pkg = match.groupValues[1]
            val cls = match.groupValues[2]
            if (!pkg.startsWith("com.android.") && !pkg.startsWith("android")) {
                result.add(pkg to "$pkg/$cls")
            }
        }
        return result.distinct()
    }
}
