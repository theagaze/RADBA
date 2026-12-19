package com.radba.remoto.adb

import com.radba.remoto.R
import com.radba.remoto.util.AppStrings
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Rect
import com.radba.remoto.data.AppInfo
import com.radba.remoto.data.AppMeta
import com.radba.remoto.data.DeviceInfo
import com.radba.remoto.data.FileEntry
import com.radba.remoto.data.PerfStats
import com.radba.remoto.data.ProcessInfo
import com.radba.remoto.data.ScreenshotResult
import com.radba.remoto.data.StorageStats
import com.radba.remoto.data.VolumeInfo
import com.radba.remoto.util.appTitle
import com.radba.remoto.util.clampInt
import com.radba.remoto.util.normalizeRemote
import com.radba.remoto.util.shellQuote
import com.radba.remoto.util.shellStripExitCode
import com.radba.remoto.util.trunc
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.charset.StandardCharsets
import java.util.Locale
import java.util.zip.GZIPInputStream
import kotlin.math.max

data class CpuLifeInfo(
    val frequenciesMhz: List<Int> = emptyList(),
    val governors: List<String> = emptyList(),
    val governor: String = "",
    val currentMhz: Int = 0,
    val maxMhz: Int = 0,
)

/** Device-level operations built on top of ADB shell commands. */
class DeviceServices(private val adb: AdbManager) {
    private val cpuMutex = Mutex()
    private var previousCpu: Pair<Long, Long>? = null

    suspend fun getVolume(): VolumeInfo? {
        val result = adb.shell("cmd media_session volume --stream 3 --get", 6_000)
        return parseVolume(result.stdout)
    }

    private fun parseVolume(text: String): VolumeInfo? {
        VOLUME_REGEX.find(text)?.let { match ->
            val level = match.groupValues[1].toIntOrNull()
            val max = match.groupValues[3].toIntOrNull()
            if (level != null && max != null) return VolumeInfo(level, max)
        }
        val level = VOLUME_LEVEL_REGEX.find(text)?.groupValues?.get(1)?.toIntOrNull()
            ?: return null
        val max = VOLUME_RANGE_REGEX.find(text)?.groupValues?.get(2)?.toIntOrNull()
            ?: VOLUME_MAX_REGEX.find(text)?.groupValues?.get(1)?.toIntOrNull()
            ?: 0
        return VolumeInfo(level, max)
    }

    suspend fun setVolume(level: Int): Boolean = setVolumeResult(level).ok

    suspend fun setVolumeResult(level: Int): ShellResult = adb.shell(
        "cmd media_session volume --stream 3 --set ${maxOf(0, level)}",
        6_000,
    )

    /**
     * Non-root brightness fallback. Deliberately does NOT touch
     * screen_brightness_mode: flipping the device to manual brightness
     * would be a permanent side effect of a transient root failure.
     */
    suspend fun applySystemBrightness(pct: Int): Result<Unit> {
        val value = (clampInt(pct, 10, 100) * 255 / 100).coerceIn(1, 255)
        return resultOf(adb.shell("settings put system screen_brightness $value", 6_000))
    }

    suspend fun applyVirtualBrightness(pct: Int, warmth: Int): Result<Unit> =
        applyVirtualDisplay(pct, warmth, contrastPct = 100, saturationPct = 100)

    /**
     * Applies brightness + warmth + contrast + saturation as one SurfaceFlinger
     * color matrix (1015), in the same mold as the night/madrugada filter:
     * saturation, then contrast (gain), then per-channel brightness/warmth.
     * Matrix is 4x4 column-major (16 floats), the format SurfaceFlinger expects.
     * Fully neutral resets the matrix and re-enables hardware overlays.
     */
    suspend fun applyVirtualDisplay(
        pct: Int,
        warmth: Int,
        contrastPct: Int = 100,
        saturationPct: Int = 100,
    ): Result<Unit> {
        val percent = clampInt(pct, 10, 100)
        val warm = clampInt(warmth, 0, 100)
        val contrast = clampInt(contrastPct, 50, 150)
        val saturation = clampInt(saturationPct, 0, 200)
        val command = if (percent >= 100 && warm == 0 && contrast == 100 && saturation == 100) {
            "service call SurfaceFlinger 1015 i32 0 && service call SurfaceFlinger 1008 i32 0"
        } else {
            val matrix = buildVirtualColorMatrix(percent, warm, contrast, saturation)
            val floats = matrix.joinToString(" ") { value -> String.format(Locale.US, "f %.4f", value) }
            "service call SurfaceFlinger 1008 i32 1 && " +
                "service call SurfaceFlinger 1015 i32 1 $floats"
        }
        return resultOf(adb.rootShell(command, 8_000))
    }

    /**
     * Undoes projector-side visual side effects of this app: resets the color
     * matrix and re-enables hardware overlays. It never restarts media/HAL;
     * software-decode changes are only applied by the explicit user toggle.
     */
    suspend fun restoreProjectorVideoState(): Result<Unit> = resultOf(
        adb.rootShell(
            "service call SurfaceFlinger 1015 i32 0 && service call SurfaceFlinger 1008 i32 0",
            8_000,
        ),
    )

    // ------------------------------------------- real LED backlight (aml-bl)

    /**
     * Real backlight: writes the vendor LED node directly (0..255). This is
     * physically distinct from the virtual brightness color filter: it lowers
     * LED power and therefore panel heat. Verified by read-back.
     */
    suspend fun applyRealBacklight(pct: Int): Result<Int> {
        val nodeValue = backlightNodeValue(pct)
        val result = adb.rootShell(
            "echo $nodeValue > /sys/class/backlight/aml-bl/brightness; " +
                "cat /sys/class/backlight/aml-bl/actual_brightness",
            8_000,
        )
        if (!result.ok) return Result.failure(IOException(AppStrings.get(R.string.life_backlight_no_response)))
        val actual = result.stdout.trim().substringBefore('\n').trim().toIntOrNull()
            ?: return Result.failure(IOException(AppStrings.get(R.string.life_backlight_no_reading)))
        return Result.success((actual * 100 + 127) / 255)
    }

    suspend fun readRealBacklightPct(): Int? {
        val result = adb.shell("cat /sys/class/backlight/aml-bl/actual_brightness 2>/dev/null", 6_000)
        val value = result.stdout.trim().substringBefore('\n').trim().toIntOrNull() ?: return null
        return (value.coerceIn(0, 255) * 100 + 127) / 255
    }

    suspend fun readSocTempC(): Float? {
        val result = adb.shell("cat /sys/class/thermal/thermal_zone0/temp 2>/dev/null", 6_000)
        val milli = result.stdout.trim().toFloatOrNull() ?: return null
        return if (milli > 500f) milli / 1000f else milli
    }

    // ------------------------------------------------------- CPU life / heat

    suspend fun probeCpuLife(): CpuLifeInfo {
        val base = "/sys/devices/system/cpu/cpu0/cpufreq"
        val command = "cat $base/scaling_available_frequencies 2>/dev/null; echo __GOVS__; " +
            "cat $base/scaling_available_governors 2>/dev/null; echo __CURGOV__; " +
            "cat $base/scaling_governor 2>/dev/null; echo __CURF__; " +
            "cat $base/scaling_cur_freq 2>/dev/null; echo __MAXF__; " +
            "cat $base/scaling_max_freq 2>/dev/null"
        val result = adb.shell(command, 8_000)
        fun section(marker: String, next: String?): String {
            val after = result.stdout.substringAfter(marker, "")
            return if (next == null) after else after.substringBefore(next)
        }
        val freqs = section("", "__GOVS__").split(Regex("\\s+")).mapNotNull { it.toIntOrNull() }
        val govs = section("__GOVS__", "__CURGOV__").split(Regex("\\s+")).filter { it.isNotBlank() }
        // cpufreq nodes report kHz; the whole UI/ViewModel works in MHz.
        fun toMhz(khz: Int): Int = khz / 1000
        return CpuLifeInfo(
            frequenciesMhz = freqs.map { toMhz(it) }.filter { it > 0 }.distinct().sorted(),
            governors = govs,
            governor = section("__CURGOV__", "__CURF__").trim().substringBefore('\n').trim(),
            currentMhz = toMhz(section("__CURF__", "__MAXF__").trim().substringBefore('\n').trim().toIntOrNull() ?: 0),
            maxMhz = toMhz(section("__MAXF__", null).trim().substringBefore('\n').trim().toIntOrNull() ?: 0),
        )
    }

    /** Applies a frequency ceiling and governor to every cpufreq policy. capMhz<=0 restores stockMaxMhz. */
    suspend fun applyCpuLife(capMhz: Int, governor: String, stockMaxMhz: Int): Result<Unit> {
        val cap = if (capMhz > 0) capMhz else stockMaxMhz
        if (cap <= 0) return Result.failure(IOException(AppStrings.get(R.string.life_cpu_cap_unknown)))
        val gov = governor.takeIf { it.isNotBlank() } ?: "schedutil"
        // scaling_max_freq is in kHz even though the UI works in MHz.
        val capKhz = cap * 1000
        val command = "for p in /sys/devices/system/cpu/cpufreq/policy*; do " +
            "echo $gov > \$p/scaling_governor 2>/dev/null; " +
            "echo $capKhz > \$p/scaling_max_freq 2>/dev/null; done; echo ok"
        return resultOf(adb.rootShell(command, 10_000))
    }

    suspend fun setAnimationsOff(off: Boolean) {
        val value = if (off) "0.0" else "1.0"
        adb.shell(
            "settings put global window_animation_scale $value; " +
                "settings put global transition_animation_scale $value; " +
                "settings put global animator_duration_scale $value",
            8_000,
        )
    }

    // ------------------------------------------------------------ overlays

    /** True when SurfaceFlinger currently has forced GPU composition (1008) on. Parses the 1010 interrogate reply. */
    suspend fun overlaysDisabled(): Boolean? {
        val result = adb.shell("service call SurfaceFlinger 1010", 6_000)
        val words = Regex("[0-9a-fA-F]{8}").findAll(result.stdout).map { it.value.lowercase(Locale.ROOT) }.toList()
        if (words.size < 5) return null
        return words.last() == "00000001"
    }

    suspend fun isSoftwareDecodeOn(): Boolean? {
        val result = adb.shell("getprop vendor.media.c2.vdec.support", 6_000)
        return when (result.stdout.trim().lowercase(Locale.ROOT)) {
            "false" -> true
            "true" -> false
            else -> null
        }
    }

    // ------------------------------------------------------------ safe clean

    suspend fun foregroundPackage(): String? {
        val result = adb.shell(
            "dumpsys activity activities 2>/dev/null | grep -m 1 topResumedActivity",
            10_000,
        )
        val line = result.stdout
        val slash = line.indexOf('/')
        if (slash <= 0) return null
        val start = line.lastIndexOf(' ', slash) + 1
        if (start <= 0 || start >= slash) return null
        return line.substring(start, slash).trim().takeIf { it.contains('.') }
    }

    /**
     * Gentle cleanup: ask the system to drop cached background processes and
     * force-stop user background apps outside an allowlist (never the
     * foreground app, launcher, input, TV input or system components).
     * Returns how many apps were stopped.
     */
    suspend fun cleanBackgroundAppsSafe(): Int {
        val foreground = foregroundPackage()
        runCatching { adb.shell("am kill-all 2>/dev/null; echo ok", 10_000) }
        val allow = setOf(
            "com.android.systemui",
            "com.android.settings",
            "com.htc.htcsettings",
            "com.softwinner.tcorrection",
            "com.droidlogic.tvinput",
            "com.droidlogic.inputmethod.remote",
            "com.jm.jmlauncher",
            "com.htc.htclauncherhighenglishd08",
            "com.android.phone",
            "com.android.providers.media.module",
        )
        var stopped = 0
        val seen = HashSet<String>()
        for (proc in listProcesses()) {
            val pkg = proc.name.substringBefore(':')
            if (pkg == foreground || pkg in allow || !seen.add(pkg)) continue
            if (!pkg.startsWith("com.") && !pkg.startsWith("org.")) continue
            if (allow.any { pkg == it || pkg.startsWith("$it.") } ||
                pkg.contains("launcher", ignoreCase = true) ||
                pkg.contains("inputmethod", ignoreCase = true) ||
                pkg.contains("systemui", ignoreCase = true)
            ) continue
            val result = adb.shell("am force-stop ${shellQuote(pkg)} 2>/dev/null; echo ok", 8_000)
            if (result.ok) stopped++
        }
        return stopped
    }

    /** Best-effort kill of any scrcpy server left running on the device. */
    suspend fun killScrcpyServers(): ShellResult = adb.shell(
        "pkill -f 'com.genymobile.scrcpy.Serve[r].* video=true' 2>/dev/null; " +
            "pkill -f 'com.genymobile.scrcpy.Serve[r].* video=false' 2>/dev/null; echo ok",
        8_000,
    )

    suspend fun setHwOverlays(disable: Boolean): Result<Unit> {
        val value = if (disable) 1 else 0
        val result = adb.rootShell("service call SurfaceFlinger 1008 i32 $value", 12_000)
        return resultOf(result)
    }

    suspend fun setSoftwareVideoDecode(enable: Boolean): Result<Unit> {
        val target = if (enable) "false" else "true"
        val current = adb.shell("getprop vendor.media.c2.vdec.support", 6_000)
            .stdout.trim().lowercase(Locale.ROOT)
        if (current == target) return Result.success(Unit)

        val command = "setprop vendor.media.c2.vdec.support $target && " +
            "setprop ctl.restart android-hardware-media-c2-hal-1-2 && " +
            "setprop ctl.restart media"
        val result = adb.rootShell(command, 15_000)
        val checked = resultOf(result)
        if (checked.isSuccess) delay(1_500)
        return checked
    }

    suspend fun applyVideoFix(disable: Boolean): Result<Unit> = setHwOverlays(disable)

    suspend fun listLaunchableApps(): List<AppInfo> {
        val apps = LinkedHashMap<String, AppInfo>()
        for (category in listOf("LAUNCHER", "LEANBACK_LAUNCHER")) {
            val command = "cmd package query-activities --brief -a android.intent.action.MAIN " +
                "-c android.intent.category.$category"
            val result = adb.shell(command, 30_000)
            for (rawLine in result.stdout.lineSequence()) {
                val line = rawLine.trim()
                if (line.isEmpty() || '/' !in line || ' ' in line) continue
                if (line.startsWith("Activity") || line.startsWith("priority") || line.startsWith("cmd:")) continue
                val packageName = line.substringBefore('/')
                if (packageName.isEmpty() || apps.containsKey(packageName)) continue
                apps[packageName] = AppInfo(
                    packageName = packageName,
                    activity = line,
                    title = appTitle(packageName),
                )
            }
        }
        return apps.values.sortedBy { it.packageName }
    }

    suspend fun listProcesses(): List<ProcessInfo> {
        val top = adb.shell("top -b -n 1 2>/dev/null | head -n 120", 30_000)
        val processes = mutableListOf<ProcessInfo>()
        if (top.ok && top.stdout.isNotBlank()) {
            // Column indices from the header line: toybox defaults are
            // PID USER PR NI VIRT RES SHR S %CPU %MEM TIME+ ARGS (cpu=8,
            // mem=5); the other common layout is PID PR CPU% S ... RSS ...
            // (cpu=2, mem=6). Map by header name instead of assuming.
            var cpuIdx = 8
            var memIdx = 5
            for (line in top.stdout.lines()) {
                val t = line.trim()
                if (t.isEmpty()) continue
                val parts = t.split(Regex("\\s+"))
                if (parts.firstOrNull().equals("PID", ignoreCase = true)) {
                    val upper = parts.map { it.uppercase(Locale.ROOT) }
                    upper.indexOfFirst { it.contains("CPU") }.takeIf { it >= 0 }?.let { cpuIdx = it }
                    listOf("RES", "RSS", "%MEM", "MEM").firstNotNullOfOrNull { upper.indexOf(it).takeIf { i -> i >= 0 } }?.let { memIdx = it }
                    continue
                }
                if (t.startsWith("User", true) || t.startsWith("Tasks", true) ||
                    t.startsWith("%Cpu", true) || t.startsWith("MiB", true) ||
                    t.startsWith("Mem:", true)
                ) continue
                if (parts.size < 5) continue
                val pid = parts[0].toIntOrNull() ?: continue
                val name = parts.last().trim()
                if (name.isBlank() || name.startsWith("[")) continue
                val lower = name.lowercase(Locale.ROOT)
                if (lower == "top" || lower == "ps" || lower == "sh") continue
                val cpuPct = parts.getOrNull(cpuIdx)?.replace(",", ".")?.toFloatOrNull() ?: 0f
                val memRaw = parts.getOrNull(memIdx).orEmpty()
                val memKb = when {
                    memRaw.endsWith("G", true) -> ((memRaw.dropLast(1).replace(",", ".").toFloatOrNull() ?: 0f) * 1024 * 1024).toInt()
                    memRaw.endsWith("M", true) -> ((memRaw.dropLast(1).replace(",", ".").toFloatOrNull() ?: 0f) * 1024).toInt()
                    memRaw.endsWith("K", true) -> (memRaw.dropLast(1).replace(",", ".").toFloatOrNull() ?: 0f).toInt()
                    memRaw.all { it.isDigit() } -> memRaw.toIntOrNull() ?: 0
                    else -> 0
                }
                processes.add(ProcessInfo(pid, name, cpuPct.coerceAtLeast(0f), memKb.coerceAtLeast(0)))
            }
        }
        if (processes.isEmpty()) {
            val ps = adb.shell("ps -A -o PID,NAME 2>/dev/null || ps -A 2>/dev/null || ps", 30_000)
            for (line in ps.stdout.lineSequence()) {
                val parts = line.trim().split(Regex("\\s+")).filter { it.isNotEmpty() }
                if (parts.size < 2) continue
                val pid = parts[0].toIntOrNull() ?: continue
                val name = parts.last()
                if (name == "NAME" || name == "CMD" || name.startsWith("[")) continue
                processes.add(ProcessInfo(pid, name))
            }
        }
        return processes
            .groupBy { it.pid }
            .mapNotNull { (_, v) -> v.maxByOrNull { it.cpuPct + it.memKb / 1024f } }
            .sortedByDescending { it.cpuPct }
    }

    suspend fun cleanupMemory(): String {
        val cmds = listOf(
            "am kill-all 2>/dev/null || true",
            "cmd activity kill-all 2>/dev/null || true",
            "for p in $(ps -A -o PID,NAME 2>/dev/null | awk '{print \$1\":\"\$2}'); do pid=\${p%%:*}; name=\${p#*:}; case \"\$name\" in *com.radba.remoto*|*adbd*|*system_server*|*zygote*|*zygote64*|*surfaceflinger*|*servicemanager*|*android.system*|*com.android.systemui*|*com.android.settings*|*inputflinger*|*audioserver*) ;; com.*|org.*|app.*) kill -9 \$pid 2>/dev/null || true ;; esac; done",
            "sync 2>/dev/null || true",
        )
        for (c in cmds) runCatching { adb.shell(c, 20_000) }
        return AppStrings.get(R.string.vm_cleanup_requested)
    }

    suspend fun listDir(path: String): List<FileEntry> {
        val normalized = normalizeRemote(path) ?: return emptyList()
        val directory = if (normalized.endsWith("/")) normalized else "$normalized/"
        val result = adb.shell("ls -la ${shellQuote(directory)} 2>&1", 60_000)
        val lsError = result.stdout.lineSequence()
            .firstOrNull { it.trimStart().startsWith("ls:") }?.trim()
        if (!result.ok || lsError != null) {
            throw IOException(lsError ?: result.stderr.ifBlank { AppStrings.get(R.string.ls_failed, result.exitCode) }.trim())
        }
        val entries = mutableListOf<FileEntry>()
        for (rawLine in result.stdout.lineSequence()) {
            val line = rawLine.trimEnd('\r')
            if (line.isEmpty() || line.startsWith("total ") || line.startsWith("ls:")) continue
            val parts = line.trim().split(Regex("\\s+"), limit = 8)
            if (parts.size < 8) continue
            val mode = parts[0]
            val size = parts[4].toLongOrNull() ?: 0L
            val rawName = parts[7]
            val name = rawName.substringBefore(" -> ").trim()
            if (name.isEmpty() || name == "." || name == "..") continue
            val fullPath = normalized.trimEnd('/') + "/" + name
            entries.add(FileEntry(name, fullPath, mode.startsWith("d"), size))
        }
        return entries.sortedWith(compareBy<FileEntry> { !it.isDir }.thenBy { it.name.lowercase(Locale.ROOT) })
    }

    suspend fun deviceFullInfo(): DeviceInfo {
        val command = buildString {
            append("echo MODEL=$(getprop ro.product.model);")
            append("echo NAME=$(getprop ro.product.name);")
            append("echo DEVICE=$(getprop ro.product.device);")
            append("echo BRAND=$(getprop ro.product.brand);")
            append("echo MANUF=$(getprop ro.product.manufacturer);")
            append("echo ANDROID=$(getprop ro.build.version.release);")
            append("echo SDK=$(getprop ro.build.version.sdk);")
            append("echo BUILD=$(getprop ro.build.display.id);")
            append("echo ABI=$(getprop ro.product.cpu.abi);")
            append("echo KERNEL=$(uname -r);")
            append("echo WMSIZE=$(wm size 2>/dev/null | tail -n 1);")
            append("echo UPTIME=$(cat /proc/uptime 2>/dev/null);")
            append("echo CORES=$(grep -c ^processor /proc/cpuinfo 2>/dev/null);")
            append("echo DFDATA=$(df -k /data 2>/dev/null | tail -n 1);")
            append("echo DFSD=$(df -k /sdcard 2>/dev/null | tail -n 1)")
        }
        val result = adb.shell(command, 15_000)
        val values = HashMap<String, String>()
        for (line in result.stdout.lineSequence()) {
            val index = line.indexOf('=')
            if (index < 0) continue
            values[line.substring(0, index).trim()] = line.substring(index + 1).trim()
        }
        fun field(key: String): String = values[key]?.trim()?.takeIf { it.isNotEmpty() } ?: "?"
        val rawWmSize = values["WMSIZE"].orEmpty().trim()
        val cleanWmSize = rawWmSize.substringAfterLast(' ', rawWmSize).ifEmpty { "?" }
        return DeviceInfo(
            model = field("MODEL"),
            name = field("NAME"),
            device = field("DEVICE"),
            brand = field("BRAND"),
            manuf = field("MANUF"),
            android = field("ANDROID"),
            sdk = field("SDK"),
            build = field("BUILD"),
            abi = field("ABI"),
            kernel = field("KERNEL"),
            wmSize = cleanWmSize,
            uptimeSeconds = values["UPTIME"]?.split(Regex("\\s+"))?.firstOrNull()
                ?.toDoubleOrNull()?.toLong() ?: 0L,
            cores = field("CORES"),
            dataStorage = parseDfKb(values["DFDATA"].orEmpty()),
            sdcardStorage = parseDfKb(values["DFSD"].orEmpty()),
        )
    }

    suspend fun devicePerfStats(): PerfStats? {
        val command = buildString {
            append("head -n 1 /proc/stat;")
            append("echo __MEM__; cat /proc/meminfo;")
            append("echo __LOAD__; cat /proc/loadavg 2>/dev/null;")
            append("echo __TEMP__; cat /sys/class/thermal/thermal_zone0/temp 2>/dev/null;")
            append("echo __FREQ__; cat /sys/devices/system/cpu/cpu0/cpufreq/scaling_cur_freq 2>/dev/null;")
            append("echo __DF__; df -k /sdcard 2>/dev/null | tail -n 1")
        }
        val result = adb.shell(command, 12_000)
        if (!result.ok && result.stdout.isEmpty()) return null

        val (statPart, afterMem) = splitOnce(result.stdout, "__MEM__")
        val (memPart, afterLoad) = splitOnce(afterMem, "__LOAD__")
        val (loadPart, afterTemp) = splitOnce(afterLoad, "__TEMP__")
        val (tempPart, afterFreq) = splitOnce(afterTemp, "__FREQ__")
        val (freqPart, dfPart) = splitOnce(afterFreq, "__DF__")

        var cpuPct = 0f
        for (line in statPart.lineSequence()) {
            if (!line.startsWith("cpu ")) continue
            val numbers = line.split(Regex("\\s+")).drop(1).mapNotNull { it.toLongOrNull() }
            if (numbers.size >= 4) {
                val idle = numbers[3] + numbers.getOrElse(4) { 0L }
                val total = numbers.sum()
                val previous = cpuMutex.withLock {
                    val current = previousCpu
                    previousCpu = total to idle
                    current
                }
                if (previous != null && total > previous.first) {
                    val deltaTotal = total - previous.first
                    val deltaIdle = idle - previous.second
                    cpuPct = ((deltaTotal - deltaIdle) * 100f / deltaTotal).coerceIn(0f, 100f)
                }
            }
            break
        }

        val memory = HashMap<String, Long>()
        for (match in MEMORY_REGEX.findAll(memPart)) {
            val key = match.groupValues[1]
            val value = match.groupValues[2].toLongOrNull() ?: continue
            memory[key] = value * 1024L
        }
        val ramTotal = memory["MemTotal"] ?: 0L
        val ramAvailable = memory["MemAvailable"] ?: ((memory["MemFree"] ?: 0L) + (memory["Cached"] ?: 0L))
        val ramUsed = max(0L, ramTotal - ramAvailable)
        val ramPct = if (ramTotal > 0L) ramUsed * 100f / ramTotal else 0f
        val swapTotal = memory["SwapTotal"] ?: 0L
        val swapUsed = max(0L, swapTotal - (memory["SwapFree"] ?: 0L))

        val tempC = tempPart.lineSequence().firstOrNull()?.trim()?.toFloatOrNull()?.let { raw ->
            if (raw > 200f) raw / 1_000f else raw
        }
        val freqMhz = freqPart.lineSequence().firstOrNull()?.trim()?.toIntOrNull()?.div(1_000)
        val load = loadPart.trim().split(Regex("\\s+")).filter { it.isNotEmpty() }.take(3).joinToString(" ")
        val storage = dfPart.lineSequence().lastOrNull { it.isNotBlank() }?.let { parseDfKb(it) }

        return PerfStats(
            cpuPct = cpuPct,
            ramTotal = ramTotal,
            ramUsed = ramUsed,
            ramAvail = ramAvailable,
            ramPct = ramPct,
            swapTotal = swapTotal,
            swapUsed = swapUsed,
            tempC = tempC,
            freqMhz = freqMhz,
            load = load,
            storage = storage,
        )
    }

    suspend fun extractAppMeta(packageName: String): AppMeta =
        withContext(Dispatchers.IO) { extractAppMetaInternal(packageName) }

    private suspend fun extractAppMetaInternal(packageName: String): AppMeta {
        val apkPaths = resolveApkPaths(packageName)
        if (apkPaths.isEmpty()) return AppMeta(null, null)

        var best = AppMeta(null, null)
        for (apk in apkPaths) {
            val streamed = extractWithReader { entry ->
                unzipEntryStreaming(apk, entry, entryTimeoutMs(entry))
            }
            best = mergeMeta(best, streamed.first)
            if (best.iconBytes != null) return best

            // If the transport was readable but icon bytes still missing, or if
            // the transport failed outright, pull the APK via sync and read it
            // locally (most reliable; handles missing unzip/base64/exec-out quirks).
            val pulled = pullAndExtract(apk)
            best = mergeMeta(best, pulled.first)
            if (best.iconBytes != null) return best
            // If we at least got a label from a readable transport, keep trying
            // remaining split APKs only for a missing icon.
            if (streamed.second && best.label != null && apkPaths.size == 1) return best
        }
        return best
    }

    private fun mergeMeta(current: AppMeta, next: AppMeta): AppMeta = AppMeta(
        label = current.label ?: next.label,
        iconBytes = current.iconBytes ?: next.iconBytes,
    )

    private suspend fun resolveApkPaths(packageName: String): List<String> {
        val commands = listOf(
            "pm path ${shellQuote(packageName)}",
            "cmd package path ${shellQuote(packageName)}",
        )
        for (command in commands) {
            val result = runCatching { adb.shell(command, 10_000) }.getOrNull() ?: continue
            val paths = result.stdout.lineSequence()
                .map { it.trim() }
                .filter { it.isNotEmpty() }
                .map { line -> line.substringAfter(':', line).trim() }
                .filter { it.startsWith("/") }
                .distinct()
                .toList()
            if (paths.isNotEmpty()) return paths
        }
        return emptyList()
    }

    private suspend fun pullAndExtract(apk: String): Pair<AppMeta, Boolean> {
        val size = apkSizeBytes(apk)
        if (size != null && (size <= 0L || size > MAX_PULL_APK_BYTES)) {
            return AppMeta(null, null) to false
        }
        var temp: java.io.File? = null
        return try {
            val file = java.io.File.createTempFile("radba_apk_", ".apk")
            temp = file
            AdbSync.pull(adb, apk, file)
            if (file.length() <= 0L) return AppMeta(null, null) to false
            java.util.zip.ZipFile(file).use { zip ->
                extractWithReader { entry ->
                    withContext(Dispatchers.IO) {
                        zip.getEntry(entry)?.let { zip.getInputStream(it).readBytes() }
                    }
                }
            }
        } catch (_: Throwable) {
            AppMeta(null, null) to false
        } finally {
            temp?.delete()
        }
    }

    private suspend fun apkSizeBytes(apk: String): Long? {
        val stat = runCatching { AdbSync.stat(adb, apk)?.size }.getOrNull()
        if (stat != null && stat > 0L) return stat
        val shell = runCatching {
            adb.shell("toybox stat -c %s ${shellQuote(apk)} 2>/dev/null || stat -c %s ${shellQuote(apk)} 2>/dev/null", 8_000)
        }.getOrNull() ?: return null
        return shell.stdout.lineSequence()
            .map { it.trim() }
            .firstNotNullOfOrNull { it.toLongOrNull() }
    }

    private fun entryTimeoutMs(entry: String): Long = when (entry) {
        "AndroidManifest.xml" -> 12_000L
        "resources.arsc" -> 25_000L
        else -> 12_000L
    }

    /**
     * Extracts label + icon bytes using [read] for APK entries. The returned
     * boolean is false only on transport failure (manifest/arsc unreadable),
     * which tells the caller to retry over a pulled APK.
     */
    private suspend fun extractWithReader(
        read: suspend (String) -> ByteArray?,
    ): Pair<AppMeta, Boolean> {
        val manifest = read("AndroidManifest.xml")
        if (manifest == null || manifest.isEmpty()) return AppMeta(null, null) to false
        val axml = ApkMetaParser.parseAppMeta(manifest)
        var arsc: ByteArray? = null
        val targetIds = buildSet {
            axml.iconRes?.let { add(it) }
            axml.labelRes?.let { add(it) }
        }
        val resolved = if (targetIds.isNotEmpty()) {
            arsc = read("resources.arsc")
            if (arsc == null || arsc.isEmpty()) return AppMeta(axml.label, null) to false
            ApkMetaParser.parseArsc(arsc, targetIds)
        } else {
            emptyMap()
        }

        val label = axml.label ?: axml.labelRes?.let { resolved[it]?.firstOrNull() }
        val candidates = axml.iconRes?.let { resolved[it].orEmpty() }.orEmpty()
        val imagePaths = candidates.filterNot { it.endsWith(".xml", ignoreCase = true) }.toMutableList()

        if (imagePaths.isEmpty() && candidates.isNotEmpty() && arsc != null) {
            for (xmlPath in candidates.filter { it.endsWith(".xml", ignoreCase = true) }) {
                val xml = read(xmlPath) ?: continue
                val adaptive = ApkMetaParser.parseAdaptive(xml)
                val fgId = adaptive.foreground ?: continue
                val fgPath = pickImagePath(
                    ApkMetaParser.parseArsc(arsc, setOf(fgId))[fgId].orEmpty()
                        .filterNot { it.endsWith(".xml", ignoreCase = true) }
                ) ?: continue
                val fgBytes = read(fgPath)
                    ?.takeIf { ApkMetaParser.isImage(it) } ?: continue
                val bgPath = adaptive.background?.let { bgId ->
                    pickImagePath(
                        ApkMetaParser.parseArsc(arsc, setOf(bgId))[bgId].orEmpty()
                            .filterNot { it.endsWith(".xml", ignoreCase = true) }
                    )
                }
                val bgBytes = bgPath?.let { read(it) }
                    ?.takeIf { ApkMetaParser.isImage(it) }
                val bgColor = if (bgBytes == null) {
                    adaptive.background?.let { bgId ->
                        ApkMetaParser.parseArscColors(arsc, setOf(bgId))[bgId]
                    }
                } else {
                    null
                }
                val composed = composeAdaptiveIcon(bgBytes, fgBytes, bgColor)
                return AppMeta(label, composed ?: fgBytes) to true
            }
        }

        for (path in rankedImagePaths(imagePaths)) {
            val bytes = read(path) ?: continue
            if (ApkMetaParser.isImage(bytes)) return AppMeta(label, bytes) to true
        }
        return AppMeta(label, null) to true
    }

    private fun densityRank(path: String): Int = when {
        "xxxhdpi" in path -> 0
        "xxhdpi" in path -> 1
        "xhdpi" in path -> 2
        "hdpi" in path -> 3
        "mdpi" in path -> 4
        else -> 5
    }

    private fun rankedImagePaths(paths: List<String>): List<String> =
        paths.sortedBy { densityRank(it) }

    private fun pickImagePath(paths: List<String>): String? = rankedImagePaths(paths).firstOrNull()

    private fun composeAdaptiveIcon(bgBytes: ByteArray?, fgBytes: ByteArray, bgColor: Int? = null): ByteArray? {
        val foreground = BitmapFactory.decodeByteArray(fgBytes, 0, fgBytes.size) ?: return null
        val background = bgBytes?.let { BitmapFactory.decodeByteArray(it, 0, it.size) }
        val size = 192
        val out = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(out)
        if (bgColor != null) canvas.drawColor(bgColor)
        fun drawCenterCrop(src: Bitmap) {
            val scale = maxOf(size.toFloat() / src.width, size.toFloat() / src.height)
            val scaledW = (src.width * scale).toInt().coerceAtLeast(1)
            val scaledH = (src.height * scale).toInt().coerceAtLeast(1)
            val left = (size - scaledW) / 2
            val top = (size - scaledH) / 2
            canvas.drawBitmap(src, null, Rect(left, top, left + scaledW, top + scaledH), null)
        }
        background?.let { drawCenterCrop(it) }
        drawCenterCrop(foreground)
        val bytes = ByteArrayOutputStream().use { stream ->
            out.compress(Bitmap.CompressFormat.PNG, 90, stream)
            stream.toByteArray()
        }
        out.recycle()
        foreground.recycle()
        background?.recycle()
        return bytes
    }

    /**
     * Reads one APK entry with the first transport that works on this device:
     * raw `exec-out` unzip (several applet names), then a gzipped shell
     * pipeline, then base64 over a plain shell stream. Devices differ in toybox
     * applets and exec-out parsing, and icons must not depend on a single one.
     */
    private suspend fun unzipEntryStreaming(apk: String, entry: String, timeoutMs: Long): ByteArray? {
        if (apk.isExecOutSafe() && entry.isExecOutSafe()) {
            for (bin in UNZIP_BINS) {
                val raw = readStreamToBytes(adb, "exec-out:$bin -p $apk $entry", timeoutMs)
                if (raw != null && raw.isNotEmpty() && !raw.looksLikeCommandError()) return raw
            }
        }
        for (bin in UNZIP_BINS) {
            val gzipped = unzipEntryViaGzip(bin, apk, entry, timeoutMs)
            if (gzipped != null && gzipped.isNotEmpty()) return gzipped
        }
        for (bin in UNZIP_BINS) {
            val shellResult = runCatching {
                adb.shell(
                    "$bin -p ${shellQuote(apk)} ${shellQuote(entry)} 2>/dev/null | base64 2>/dev/null",
                    timeoutMs,
                )
            }.getOrNull() ?: continue
            if (shellResult.ok && !shellResult.truncated && shellResult.stdout.isNotBlank()) {
                val decoded = runCatching {
                    android.util.Base64.decode(shellResult.stdout, android.util.Base64.DEFAULT)
                }.getOrNull()
                if (decoded != null && decoded.isNotEmpty()) return decoded
            }
        }
        return null
    }

    private fun ByteArray.looksLikeCommandError(): Boolean {
        val head = take(96).toByteArray().toString(Charsets.UTF_8).lowercase(Locale.ROOT)
        return head.startsWith("error:") || head.startsWith("/system/bin/sh:") ||
            head.contains("not found") || head.contains("no such file")
    }

    private fun String.isExecOutSafe(): Boolean =
        isNotEmpty() && all { it.isLetterOrDigit() || it in "_./~+@=-" }

    private suspend fun unzipEntryViaGzip(bin: String, apk: String, entry: String, timeoutMs: Long): ByteArray? {
        val command = "$bin -p ${shellQuote(apk)} ${shellQuote(entry)} 2>/dev/null | gzip -1 2>/dev/null"
        val compressed = readStreamToBytes(adb, "exec-out:sh -c ${shellQuote(command)}", timeoutMs)
            ?: return null
        if (compressed.isEmpty()) return null
        return try {
            val output = ByteArrayOutputStream()
            GZIPInputStream(compressed.inputStream()).use { gzip ->
                val buffer = ByteArray(16 * 1024)
                while (true) {
                    val count = gzip.read(buffer)
                    if (count < 0) break
                    if (output.size() + count > MAX_UNZIP_BYTES) return null
                    output.write(buffer, 0, count)
                }
            }
            output.toByteArray()
        } catch (_: IOException) {
            null
        }
    }

    suspend fun screenshot(): ScreenshotResult {
        val direct = readStreamToBytes(adb, "exec-out:screencap -p", 25_000)
        extractPng(direct)?.let { return ScreenshotResult(it) }
        direct.screenshotFailureReason()?.let { return ScreenshotResult(null, it) }

        val shellRaw = readStreamToBytes(adb, "shell:screencap -p", 25_000)
            ?: return ScreenshotResult(null, direct.screenshotFailureReason() ?: AppStrings.get(R.string.screencap_no_response))
        extractPng(shellRaw)?.let { return ScreenshotResult(it) }

        val reason = shellRaw.screenshotFailureReason(includeGeneric = true)
            ?: if (shellRaw.isEmpty()) AppStrings.get(R.string.screencap_empty) else AppStrings.get(R.string.screencap_invalid)
        return ScreenshotResult(null, reason)
    }

    private fun resultOf(result: ShellResult): Result<Unit> {
        if (result.ok && sfOk(result)) return Result.success(Unit)
        return Result.failure(IOException(sfError(result)))
    }

    private fun sfOk(result: ShellResult): Boolean {
        if (!result.ok) return false
        val text = (result.stdout + " " + result.stderr).lowercase(Locale.ROOT)
        val hardFailures = listOf(
            "permission denial", "permission denied", "exception",
            "can't find service", "cannot find service", "invalid argument",
        )
        if (hardFailures.any { text.contains(it) }) return false
        // A successful `service call` prints a Result parcel; soft keywords
        // like "error" only count as failure when no parcel came back.
        if (text.contains("result:")) return true
        return listOf("permission", "denied", "error", "not found", "failed")
            .none { text.contains(it) }
    }

    private fun sfError(result: ShellResult): String {
        val message = result.stderr.ifEmpty { result.stdout }.trim()
        return if (message.isNotEmpty()) trunc(message, 100) else AppStrings.get(R.string.shell_exit_code, result.exitCode)
    }

    private companion object {
        const val MAX_UNZIP_BYTES = 12 * 1024 * 1024
        const val MAX_PULL_APK_BYTES = 150L * 1024 * 1024
        val UNZIP_BINS = listOf("unzip", "toybox unzip", "busybox unzip")
        val VOLUME_REGEX = Regex("""volume is (\d+) in range \[(\d+)\.\.(\d+)\]""")
        val VOLUME_LEVEL_REGEX = Regex("""(?:volume is|volume:|current volume|level)\s*[:=]?\s*(\d+)""", RegexOption.IGNORE_CASE)
        val VOLUME_RANGE_REGEX = Regex("""\[?\s*(\d+)\s*\.\.\s*(\d+)\s*\]?""")
        val VOLUME_MAX_REGEX = Regex("""max(?:imum)?(?:\s*volume)?\s*(?:is|:|=)?\s*(\d+)""", RegexOption.IGNORE_CASE)
        val MEMORY_REGEX = Regex("""^(\w+):\s+(\d+)\s+kB""", RegexOption.MULTILINE)
    }
}

/**
 * Builds a 4x4 SurfaceFlinger color matrix (column-major, 16 floats) for
 * brightness/warmth/contrast/saturation percentages. Pure so it can be unit
 * tested. SurfaceFlinger 1015 reads a column-major mat4 (OpenGL layout), so
 * element (row, col) is stored at index col*4 + row. Saturation blends toward
 * luma (0% = true grayscale). Contrast is a gain multiplier (a 4x4 mat4 has no
 * affine offset column). Brightness/warmth scale each RGB row. Neutral =
 * identity.
 */
internal fun buildVirtualColorMatrix(
    brightnessPct: Int,
    warmthPct: Int,
    contrastPct: Int,
    saturationPct: Int,
): FloatArray {
    val ratio = clampInt(brightnessPct, 10, 100) / 100.0
    val w = clampInt(warmthPct, 0, 100) / 100.0
    val channelScale = doubleArrayOf(
        ratio,
        ratio * (1.0 - 0.14 * w),
        ratio * (1.0 - 0.36 * w),
    )
    val c = clampInt(contrastPct, 50, 150) / 100.0
    val s = clampInt(saturationPct, 0, 200) / 100.0
    val lr = 0.213
    val lg = 0.715
    val lb = 0.072
    // Row-major saturation coefficients (row = output channel, col = input channel).
    val satRows = arrayOf(
        doubleArrayOf(s + (1.0 - s) * lr, (1.0 - s) * lg, (1.0 - s) * lb),
        doubleArrayOf((1.0 - s) * lr, s + (1.0 - s) * lg, (1.0 - s) * lb),
        doubleArrayOf((1.0 - s) * lr, (1.0 - s) * lg, s + (1.0 - s) * lb),
    )
    val matrix = FloatArray(16)
    for (row in 0 until 3) {
        val scale = channelScale[row] * c
        for (col in 0 until 3) {
            // column-major: (row, col) -> col * 4 + row
            matrix[col * 4 + row] = (satRows[row][col] * scale).toFloat()
        }
        matrix[3 * 4 + row] = 0f
    }
    // alpha row/col identity
    matrix[0 * 4 + 3] = 0f
    matrix[1 * 4 + 3] = 0f
    matrix[2 * 4 + 3] = 0f
    matrix[3 * 4 + 3] = 1f
    return matrix
}

/** Real LED backlight node value (0..255) for a percent, with a safety floor so the image never vanishes. */
internal fun backlightNodeValue(pct: Int): Int =
    (clampInt(pct, 10, 100) * 255 / 100).coerceIn(26, 255)

/**
 * Snaps a requested CPU ceiling to the largest advertised frequency at or
 * below it. Returns 0 (stock/unlimited) when unset or at/above the maximum.
 */
internal fun snapCpuCapMhz(requestedMhz: Int, availableMhz: List<Int>): Int {
    val freqs = availableMhz.filter { it > 0 }.distinct().sorted()
    if (requestedMhz <= 0 || freqs.isEmpty()) return 0
    val max = freqs.last()
    if (requestedMhz >= max) return 0
    return freqs.lastOrNull { it <= requestedMhz } ?: freqs.first()
}

private fun splitOnce(text: String, marker: String): Pair<String, String> {
    val index = text.indexOf(marker)
    return if (index < 0) text to "" else text.substring(0, index) to text.substring(index + marker.length)
}

private fun parseDfKb(raw: String): StorageStats? {
    var result: StorageStats? = null
    for (line in raw.lineSequence()) {
        result = parseDfKbLine(line) ?: continue
    }
    return result
}

private fun parseDfKbLine(line: String): StorageStats? {
    val parts = line.trim().split(Regex("\\s+")).filter { it.isNotEmpty() }
    if (parts.size < 5) return null
    val total = parts[1].toLongOrNull() ?: return null
    val used = parts[2].toLongOrNull() ?: return null
    val available = parts[3].toLongOrNull() ?: return null
    val percent = parts[4].removeSuffix("%").toFloatOrNull() ?: return null
    return StorageStats(total * 1024L, used * 1024L, available * 1024L, percent)
}

private val PNG_MAGIC = byteArrayOf(
    0x89.toByte(), 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A,
)

private fun ByteArray?.isPng(): Boolean {
    if (this == null || size < PNG_MAGIC.size) return false
    for (index in PNG_MAGIC.indices) {
        if (this[index] != PNG_MAGIC[index]) return false
    }
    return true
}

private fun ByteArray?.screenshotFailureReason(includeGeneric: Boolean = false): String? {
    if (this == null || isEmpty()) return null
    val sample = take(240).toByteArray()
    if (sample.any { it == 0.toByte() }) return null
    val text = String(sample, StandardCharsets.UTF_8).trim()
    if (text.isEmpty()) return null
    val low = text.lowercase(Locale.ROOT)
    val known = when {
        low.contains("permission") || low.contains("denied") ->
            AppStrings.get(R.string.permission_denied_device)
        low.contains("secure") || low.contains("blocked") ->
            AppStrings.get(R.string.protected_content)
        else -> null
    }
    if (known != null) return known
    return if (includeGeneric) {
        AppStrings.get(R.string.screencap_invalid_detail, trunc(text, 80))
    } else {
        null
    }
}

/**
 * Extracts a PNG from raw ADB output without touching the payload. Normalizing
 * CRLF here would corrupt the PNG signature because it contains 0D 0A.
 */
private fun extractPng(raw: ByteArray?): ByteArray? {
    if (raw == null || raw.isEmpty()) return null
    if (raw.isPng()) return raw

    val stripped = shellStripExitCode(raw).data
    if (stripped.isPng()) return stripped
    unprefixPng(raw)?.let { return it }
    unprefixPng(stripped)?.let { return it }

    val start = indexOfMagic(raw, PNG_MAGIC, 4_096)
    if (start > 0) {
        val fromMagic = raw.copyOfRange(start, raw.size)
        if (fromMagic.isPng()) return fromMagic
        val fromMagicStripped = shellStripExitCode(fromMagic).data
        if (fromMagicStripped.isPng()) return fromMagicStripped
    }
    return null
}

private fun unprefixPng(data: ByteArray): ByteArray? {
    if (data.size <= 4) return null
    val body = data.copyOfRange(4, data.size)
    val big = ByteBuffer.wrap(data, 0, 4).order(ByteOrder.BIG_ENDIAN).int
    val little = ByteBuffer.wrap(data, 0, 4).order(ByteOrder.LITTLE_ENDIAN).int
    if (big > 0 && big == body.size && body.isPng()) return body
    if (little > 0 && little == body.size && body.isPng()) return body
    return null
}

private fun indexOfMagic(data: ByteArray, magic: ByteArray, limit: Int): Int {
    val last = minOf(data.size - magic.size, limit)
    for (index in 0..last) {
        var matched = true
        for (offset in magic.indices) {
            if (data[index + offset] != magic[offset]) {
                matched = false
                break
            }
        }
        if (matched) return index
    }
    return -1
}
