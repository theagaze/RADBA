package com.radba.remoto.data

import android.graphics.Bitmap
import com.radba.remoto.R
import com.radba.remoto.util.AppStrings

enum class Tab(val labelRes: Int) {
    HOME(R.string.nav_home),
    APPS(R.string.nav_apps),
    FILES(R.string.nav_files),
    PERF(R.string.nav_perf),
    LIFE(R.string.nav_life),
    DISPLAY(R.string.nav_display),
    SETTINGS(R.string.nav_settings),
    TERMINAL(R.string.nav_terminal),
}

enum class ConnectionState { CONNECTING, CONNECTED, DISCONNECTED }

enum class MirrorState { OFF, STARTING, ON }

data class MirrorStats(
    val fps: Int = 0,
    val pipeMs: Int = 0,
    val tier: Int = 0,
    val tierName: String = AppStrings.get(R.string.tier_auto),
)

enum class ToastKind { INFO, OK, ERROR }

data class ToastMessage(
    val text: String,
    val kind: ToastKind = ToastKind.INFO,
    val id: Long = System.nanoTime(),
)

data class Prefs(
    val host: String = "192.168.100.12:5555",
    val mirror: Boolean = true,
    val rootFixVideo: Boolean = true,
    val vBright: Int = 100,
    val vWarm: Int = 0,
    val vContrast: Int = 100,
    val vSaturation: Int = 100,
    val nightBright: Int = 35,
    val nightWarm: Int = 0,
    val nightContrast: Int = 100,
    val nightSaturation: Int = 100,
    val mirrorTierPin: Int = -1,
    val verboseErrors: Boolean = false,
    val ambientLight: Boolean = true,
    val uiBlur: Boolean = true,
    val themeStyle: String = "TONAL_SPOT",
    val themeSource: String = "WALLPAPER",
    val themeSeed: Int = 0xFF5EA9FF.toInt(),
    /** Separate heavy green-video fix: force software video decode (kept apart from the overlay fix). */
    val rootFixSoftwareDecode: Boolean = false,
    // Panel longevity (real LED backlight, kept separate from the virtual brightness filter).
    val lifeBacklightPct: Int = 100,
    val lifeThermalGuard: Boolean = false,
    val lifeThermalLimitC: Int = 90,
    val lifeCpuCapMhz: Int = 0,
    val lifeGovernor: String = "schedutil",
    val lifeAnimationsOff: Boolean = false,
    val panelSeconds: Int = 0,
    val panelWeightedSeconds: Int = 0,
    val panelHighSeconds: Int = 0,
    val scrcpySavedHost: String = "",
    val scrcpySavedEncoder: String = "",
    val scrcpySavedSoftware: Boolean = false,
    val scrcpySavedTierIndex: Int = 0,
)

data class TransferUiState(
    val label: String,
    val fraction: Float = -1f,
)

data class RootStatus(
    val available: Boolean? = null,
    val mode: String? = null,
    val detail: String = AppStrings.get(R.string.root_not_checked),
)

data class AppInfo(
    val packageName: String,
    val activity: String,
    val title: String,
    val running: Boolean = false,
    val icon: Bitmap? = null,
)

data class ProcessInfo(
    val pid: Int,
    val name: String,
    val cpuPct: Float = 0f,
    val memKb: Int = 0,
)

data class FileEntry(
    val name: String,
    val path: String,
    val isDir: Boolean,
    val size: Long,
)

data class VolumeInfo(val level: Int, val max: Int)

data class ScreenshotResult(val bytes: ByteArray? = null, val reason: String = "")

data class ErrorLogEntry(
    val time: String,
    val text: String,
    val count: Int = 1,
)

data class StorageStats(
    val total: Long = 0,
    val used: Long = 0,
    val avail: Long = 0,
    val pct: Float = 0f,
)

data class PerfStats(
    val cpuPct: Float = 0f,
    val ramTotal: Long = 0,
    val ramUsed: Long = 0,
    val ramAvail: Long = 0,
    val ramPct: Float = 0f,
    val swapTotal: Long = 0,
    val swapUsed: Long = 0,
    val tempC: Float? = null,
    val freqMhz: Int? = null,
    val load: String = "",
    val storage: StorageStats? = null,
)

data class DeviceInfo(
    val model: String = "",
    val name: String = "",
    val device: String = "",
    val brand: String = "",
    val manuf: String = "",
    val android: String = "",
    val sdk: String = "",
    val build: String = "",
    val abi: String = "",
    val kernel: String = "",
    val wmSize: String = "",
    val uptimeSeconds: Long = 0,
    val cores: String = "",
    val dataStorage: StorageStats? = null,
    val sdcardStorage: StorageStats? = null,
)

data class AppMeta(
    val label: String?,
    val iconBytes: ByteArray?,
)

enum class TerminalKind { COMMAND, OUTPUT, ERROR, OK, SUB }

data class TerminalLine(val text: String, val kind: TerminalKind = TerminalKind.OUTPUT)

data class SettingsNote(val text: String, val kind: ToastKind = ToastKind.INFO)
