package com.radba.remoto.util

import androidx.annotation.StringRes
import com.radba.remoto.R
import java.util.Locale
import kotlin.math.roundToInt

val ALLOWED_ROOTS = listOf("/sdcard", "/storage/emulated/0", "/mnt/sdcard")

fun clampInt(value: Int, low: Int = 0, high: Int = 100): Int = value.coerceIn(low, high)

fun trunc(value: String?, max: Int): String {
    val s = value ?: return ""
    return if (s.length <= max) s else s.take(max - 1) + "…"
}

fun human(bytes: Number): String {
    var n = bytes.toDouble()
    val units = arrayOf("B", "KB", "MB", "GB")
    var index = 0
    while (n >= 1024 && index < units.lastIndex) {
        n /= 1024.0
        index++
    }
    return if (index == 0) String.format(Locale.US, "%.0f B", n)
    else String.format(Locale.US, "%.1f %s", n, units[index])
}

fun shellQuote(value: Any?): String = "'" + value.toString().replace("'", "'\\''") + "'"

fun inputTextCommand(text: String): String = "input text ${shellQuote(text.replace(" ", "%s"))}"

fun normalizeRemote(path: String?): String? {
    if (path.isNullOrBlank()) return null
    val parts = path.trim().split("/").filter { it.isNotEmpty() && it != "." }
    val stack = ArrayDeque<String>()
    for (part in parts) {
        if (part == "..") {
            if (stack.isEmpty()) return null
            stack.removeLast()
        } else {
            stack.addLast(part)
        }
    }
    val result = "/" + stack.joinToString("/")
    if (!ALLOWED_ROOTS.any { result == it || result.startsWith("$it/") }) return null
    return result
}

fun isInternalRoot(path: String): Boolean = ALLOWED_ROOTS.any { path.trimEnd('/') == it }

val HOST_REGEX = Regex("^[A-Za-z0-9._-]+(:\\d{1,5})?$")

fun sanitizeHost(raw: String): String? {
    var host = raw.trim()
    if (host.isEmpty()) return null
    if (!HOST_REGEX.matches(host)) return null
    if (!host.contains(":")) {
        host += ":5555"
    } else {
        val port = host.substringAfterLast(':').toIntOrNull() ?: return null
        if (port !in 1..65535) return null
    }
    return host
}

fun splitHost(input: String): Pair<String, Int> {
    val idx = input.lastIndexOf(':')
    if (idx <= 0) return input to 5555
    val port = input.substring(idx + 1).toIntOrNull()?.takeIf { it in 1..65535 } ?: 5555
    return input.substring(0, idx) to port
}

data class VideoTier(
    @StringRes val nameRes: Int,
    val maxSize: Int,
    val maxFps: Int,
    val bitrate: Int,
    val outMaxWidth: Int,
    val outMaxHeight: Int,
)

val VIDEO_TIERS: List<VideoTier> = listOf(
    VideoTier(R.string.tier_fast, 960, 60, 4_000_000, 960, 540),
    VideoTier(R.string.tier_balanced, 854, 50, 3_000_000, 854, 480),
    VideoTier(R.string.tier_network, 800, 40, 2_200_000, 800, 450),
    VideoTier(R.string.tier_stable, 720, 30, 1_600_000, 720, 404),
)

/**
 * Background "warm" tier: kept running while another tab is shown so returning
 * to Home is faster than a cold start, at a fraction of the encoder load a
 * full tier puts on the projector while a video is playing there.
 */
val WARM_TIER = VideoTier(R.string.tier_background, 480, 15, 600_000, 480, 270)

/** The new version always tries the default encoder first, then software fallbacks. */
fun encoderPlan(): List<Pair<String?, Boolean>> = listOf(
    null to false,
    "c2.android.avc.encoder" to true,
    "OMX.google.h264.encoder" to true,
)

fun palette(key: String): Long {
    val colors = longArrayOf(
        0xFF7DA7FF, 0xFF5FE3A6, 0xFFFFB86B, 0xFFFF6B7A,
        0xFFB98CFF, 0xFF6FD6FF, 0xFFFFD95A, 0xFF8E97FF,
    )
    return colors[kotlin.math.abs(key.sumOf { it.code }) % colors.size]
}

fun appTitle(packageName: String): String =
    packageName.substringAfterLast('.').replace('_', ' ').replaceFirstChar {
        if (it.isLowerCase()) it.titlecase(Locale.getDefault()) else it.toString()
    }

fun shellStripExitCode(raw: ByteArray): ShellDecoded {
    if (raw.size >= 2 && raw[raw.size - 2] == 1.toByte()) {
        val code = raw[raw.size - 1].toInt() and 0x7F
        return ShellDecoded(raw.copyOf(raw.size - 2), code)
    }
    return ShellDecoded(raw, 0)
}

data class ShellDecoded(val data: ByteArray, val exitCode: Int)

fun volumeLevel(pct: Int, max: Int): Int =
    (clampInt(pct) / 100f * (if (max > 0) max else 15)).roundToInt()
