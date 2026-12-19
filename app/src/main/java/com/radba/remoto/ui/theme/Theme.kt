package com.radba.remoto.ui.theme

import android.app.WallpaperManager
import android.os.Build
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.MaterialExpressiveTheme
import androidx.compose.material3.MotionScheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalContext
import com.radba.remoto.data.Prefs
import com.radba.remoto.ui.components.LocalUiBlur

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun RadbaTheme(
    prefs: Prefs = Prefs(),
    onSeedResolved: ((Int) -> Unit)? = null,
    content: @Composable () -> Unit,
) {
    val darkTheme = isSystemInDarkTheme()
    val context = LocalContext.current
    // WallpaperManager is a binder call: never re-resolve it on every emission.
    val seed = remember(context, prefs.themeSource, prefs.themeSeed) {
        resolveSeed(context, prefs)
    }
    LaunchedEffect(seed) { if (seed != 0 && seed != prefs.themeSeed) onSeedResolved?.invoke(seed) }

    val dynamic = Build.VERSION.SDK_INT >= Build.VERSION_CODES.S
    val base = remember(dynamic, darkTheme, seed, prefs.themeStyle) {
        when {
            dynamic -> {
                val d = if (darkTheme) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
                applyStyle(d, prefs.themeStyle, darkTheme)
            }
            else -> seedScheme(seed, darkTheme, prefs.themeStyle)
        }
    }

    val extraColors = if (darkTheme) DarkExtra else LightExtra
    CompositionLocalProvider(
        LocalRadbaExtra provides extraColors,
        LocalUiBlur provides prefs.uiBlur,
    ) {
        MaterialExpressiveTheme(
            colorScheme = base,
            motionScheme = MotionScheme.expressive(),
            typography = RadbaTypography,
            shapes = RadbaShapes,
            content = content,
        )
    }
}

private fun resolveSeed(context: android.content.Context, prefs: Prefs): Int {
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O_MR1) {
        runCatching {
            val wm = WallpaperManager.getInstance(context)
            val colors = wm.getWallpaperColors(WallpaperManager.FLAG_SYSTEM) ?: wm.getWallpaperColors(WallpaperManager.FLAG_LOCK)
            if (colors != null) {
                val c = when (prefs.themeSource) {
                    "SECONDARY" -> colors.secondaryColor?.toArgb() ?: colors.primaryColor.toArgb()
                    "TERTIARY" -> colors.tertiaryColor?.toArgb() ?: colors.primaryColor.toArgb()
                    else -> colors.primaryColor.toArgb()
                }
                return c
            }
        }
    }
    return prefs.themeSeed
}

private fun seedScheme(seed: Int, dark: Boolean, style: String): ColorScheme {
    val base = if (dark) darkColorScheme() else lightColorScheme()
    val p = Color(seed)
    return applyStyle(base.copy(
        primary = p,
        secondary = lerp(p, if (dark) Color.White else Color.Black, 0.25f),
        tertiary = lerp(p, if (dark) Color(0xFFB0C6FF) else Color(0xFF6750A4), 0.45f),
        primaryContainer = lerp(p, if (dark) Color(0xFF102030) else Color(0xFFDCEBFF), if (dark) 0.55f else 0.78f),
        onPrimaryContainer = if (dark) Color(0xFFDCEBFF) else Color(0xFF082040),
    ), style, dark)
}

private fun applyStyle(base: ColorScheme, style: String, dark: Boolean): ColorScheme {
    return when (style) {
        "VIBRANT" -> base.copy(
            primary = boost(base.primary, 1.25f),
            secondary = boost(base.secondary, 1.15f),
            tertiary = boost(base.tertiary, 1.2f),
            primaryContainer = boost(base.primaryContainer, 1.1f),
        )
        "EXPRESSIVE" -> base.copy(
            primary = rotate(base.primary, 18f),
            tertiary = rotate(base.tertiary, -24f),
            secondary = boost(base.secondary, 1.15f),
        )
        "NEUTRAL" -> base.copy(
            primary = desaturate(base.primary, 0.45f),
            secondary = desaturate(base.secondary, 0.55f),
            tertiary = desaturate(base.tertiary, 0.55f),
            primaryContainer = desaturate(base.primaryContainer, 0.35f),
            secondaryContainer = desaturate(base.secondaryContainer, 0.35f),
        )
        "MONOCHROME" -> base.copy(
            primary = desaturate(base.primary, 1f),
            secondary = desaturate(base.secondary, 1f),
            tertiary = desaturate(base.tertiary, 1f),
            primaryContainer = desaturate(base.primaryContainer, 1f),
            secondaryContainer = desaturate(base.secondaryContainer, 1f),
            tertiaryContainer = desaturate(base.tertiaryContainer, 1f),
        )
        "RAINBOW" -> base.copy(
            secondary = rotate(base.primary, 60f),
            tertiary = rotate(base.primary, 140f),
            secondaryContainer = rotate(base.primaryContainer, 50f),
            tertiaryContainer = rotate(base.primaryContainer, 130f),
        )
        "FRUIT_SALAD" -> base.copy(
            primary = rotate(base.primary, -30f),
            secondary = rotate(base.secondary, 40f),
            tertiary = rotate(base.tertiary, 90f),
        )
        else -> base
    }
}

private fun boost(c: Color, amount: Float): Color {
    val (h, s, l) = toHsl(c)
    return fromHsl(h, (s * amount).coerceIn(0f, 1f), l)
}

private fun desaturate(c: Color, amount: Float): Color {
    val (h, s, l) = toHsl(c)
    return fromHsl(h, (s * (1f - amount)).coerceIn(0f, 1f), l)
}

private fun rotate(c: Color, degrees: Float): Color {
    val (h, s, l) = toHsl(c)
    val nh = (h + degrees + 360f) % 360f
    return fromHsl(nh, s, l)
}

private fun toHsl(c: Color): FloatArray {
    val r = c.red; val g = c.green; val b = c.blue
    val max = maxOf(r, g, b); val min = minOf(r, g, b)
    val l = (max + min) / 2f
    if (max == min) return floatArrayOf(0f, 0f, l)
    val d = max - min
    val s = if (l > 0.5f) d / (2f - max - min) else d / (max + min)
    val h = when (max) {
        r -> ((g - b) / d + (if (g < b) 6f else 0f)) * 60f
        g -> ((b - r) / d + 2f) * 60f
        else -> ((r - g) / d + 4f) * 60f
    }
    return floatArrayOf(h, s.coerceIn(0f,1f), l.coerceIn(0f,1f))
}

private fun fromHsl(h: Float, s: Float, l: Float): Color {
    if (s == 0f) return Color(l, l, l, 1f)
    val q = if (l < 0.5f) l * (1 + s) else l + s - l * s
    val p = 2 * l - q
    fun hue(t: Float): Float {
        var tt = t
        if (tt < 0f) tt += 1f
        if (tt > 1f) tt -= 1f
        return when {
            tt < 1f/6f -> p + (q - p) * 6f * tt
            tt < 1f/2f -> q
            tt < 2f/3f -> p + (q - p) * (2f/3f - tt) * 6f
            else -> p
        }
    }
    val hk = h / 360f
    return Color(hue(hk + 1f/3f).coerceIn(0f,1f), hue(hk).coerceIn(0f,1f), hue(hk - 1f/3f).coerceIn(0f,1f), 1f)
}
