package com.radba.remoto.util

import android.graphics.Bitmap
import androidx.compose.material3.ColorScheme
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.toArgb
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

data class AppShortcutColors(
    val container: Color,
    val content: Color,
)

fun appShortcutColors(icon: Bitmap?, scheme: ColorScheme, dark: Boolean): AppShortcutColors {
    val base = dominantIconColor(icon)
    val fallback = AppShortcutColors(
        container = scheme.secondaryContainer,
        content = scheme.onSecondaryContainer,
    )
    val seed = base ?: return fallback
    val mix = if (dark) 0.42f else 0.22f
    val container = blend(seed, scheme.primaryContainer, mix)
    val content = if (contrastRatio(scheme.onPrimaryContainer, container) >= 4.5) {
        scheme.onPrimaryContainer
    } else if (contrastRatio(scheme.onSurface, container) >= 4.5) {
        scheme.onSurface
    } else {
        if (container.luminance() > 0.45f) Color(0xFF102018) else Color(0xFFF4FFF9)
    }
    return AppShortcutColors(container = container, content = content)
}

private fun dominantIconColor(icon: Bitmap?): Color? {
    val bmp = icon ?: return null
    val w = bmp.width
    val h = bmp.height
    if (w <= 0 || h <= 0) return null
    val step = max(1, min(w, h) / 24)
    var bestScore = -1f
    var bestColor: Int? = null
    var rSum = 0f
    var gSum = 0f
    var bSum = 0f
    var count = 0
    var y = 0
    while (y < h) {
        var x = 0
        while (x < w) {
            val c = bmp.getPixel(x, y)
            val a = (c ushr 24) and 0xFF
            if (a >= 180) {
                val r = (c ushr 16) and 0xFF
                val g = (c ushr 8) and 0xFF
                val b = c and 0xFF
                val rf = r / 255f
                val gf = g / 255f
                val bf = b / 255f
                val maxC = max(rf, max(gf, bf))
                val minC = min(rf, min(gf, bf))
                val sat = if (maxC == 0f) 0f else (maxC - minC) / maxC
                val lum = (0.2126f * rf + 0.7152f * gf + 0.0722f * bf)
                val vivid = sat > 0.18f && lum > 0.08f && lum < 0.92f
                val score = sat * 0.75f + (1f - abs(lum - 0.5f)) * 0.25f
                if (vivid && score > bestScore) {
                    bestScore = score
                    bestColor = c
                }
                if (lum > 0.05f && lum < 0.97f) {
                    rSum += r; gSum += g; bSum += b; count++
                }
            }
            x += step
        }
        y += step
    }
    val chosen = bestColor ?: if (count > 0) {
        android.graphics.Color.rgb((rSum / count).roundToInt(), (gSum / count).roundToInt(), (bSum / count).roundToInt())
    } else {
        return null
    }
    return Color(chosen)
}

private fun blend(a: Color, b: Color, t: Float): Color {
    val clamped = t.coerceIn(0f, 1f)
    return Color(
        red = a.red + (b.red - a.red) * clamped,
        green = a.green + (b.green - a.green) * clamped,
        blue = a.blue + (b.blue - a.blue) * clamped,
        alpha = 1f,
    )
}

private fun contrastRatio(fg: Color, bg: Color): Double {
    val l1 = fg.luminance().toDouble() + 0.05
    val l2 = bg.luminance().toDouble() + 0.05
    return if (l1 >= l2) l1 / l2 else l2 / l1
}
