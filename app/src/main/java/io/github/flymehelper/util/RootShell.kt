package io.github.flymehelper.util

import android.content.SharedPreferences
import io.github.flymehelper.config.PrefsKeys
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

object RootShell {

    data class ShellResult(
        val exitCode: Int,
        val stdout: String,
        val stderr: String,
    ) {
        val isSuccess: Boolean get() = exitCode == 0
    }

    suspend fun execSu(command: String): ShellResult = withContext(Dispatchers.IO) {
        runCatching {
            val process = ProcessBuilder("su", "-c", command).start()
            val stdout = process.inputStream.bufferedReader().use { it.readText() }.trim()
            val stderr = process.errorStream.bufferedReader().use { it.readText() }.trim()
            val code = process.waitFor()
            ShellResult(code, stdout, stderr)
        }.getOrElse { e ->
            ShellResult(-1, "", e.message ?: "su failed")
        }
    }

    suspend fun hasRoot(): Boolean {
        return execSu("id").let { it.isSuccess && it.stdout.contains("uid=0") }
    }

    suspend fun syncIconBlacklist(prefs: SharedPreferences): ShellResult {
        val hiddenIcons = buildList {
            add("rotate")
            add("headset")
            if (prefs.getBoolean(PrefsKeys.HIDE_ICON_LOCATION, false)) add("location")
            if (prefs.getBoolean(PrefsKeys.HIDE_ICON_BLUETOOTH, false)) add("bluetooth")
            if (prefs.getBoolean(PrefsKeys.HIDE_ICON_WIFI, false)) {
                add("wifi")
                add("dual_wifi")
            }
            if (prefs.getBoolean(PrefsKeys.HIDE_ICON_BATTERY, false)) add("battery")
            if (prefs.getBoolean(PrefsKeys.HIDE_ICON_CLOCK, false)) add("clock")
            if (prefs.getBoolean(PrefsKeys.HIDE_ICON_HOTSPOT, false)) add("hotspot")
            if (prefs.getBoolean(PrefsKeys.HIDE_ICON_VPN, false)) add("vpn")
        }
        val value = hiddenIcons.joinToString(",")
        return execSu("settings put secure icon_blacklist $value")
    }

    suspend fun syncClockSeconds(enabled: Boolean): ShellResult {
        val flag = if (enabled) "1" else "0"
        return execSu("settings put secure clock_seconds $flag")
    }

    suspend fun restartSystemUI(): ShellResult = execSu("pkill -f com.android.systemui || killall com.android.systemui")

    suspend fun restartLauncher(): ShellResult = execSu("am force-stop com.meizu.flyme.launcher")

    suspend fun forceStopPackage(pkg: String): ShellResult = execSu("am force-stop $pkg")

    suspend fun setPackageEnabled(pkg: String, enable: Boolean): ShellResult {
        val cmd = if (enable) "pm enable $pkg" else "pm disable-user --user 0 $pkg"
        return execSu(cmd)
    }
}
