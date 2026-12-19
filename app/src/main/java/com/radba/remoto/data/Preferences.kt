package com.radba.remoto.data

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.MutablePreferences
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.core.stringSetPreferencesKey
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map

private val Context.radbaDataStore: DataStore<Preferences> by preferencesDataStore(name = "radba_prefs")

private object Keys {
    val HOST = stringPreferencesKey("host")
   val MIRROR = booleanPreferencesKey("mirror")
    val ROOT_FIX_VIDEO = booleanPreferencesKey("root_fix_video")
    val V_BRIGHT = intPreferencesKey("v_bright")
    val V_WARM = intPreferencesKey("v_warm")
    val V_CONTRAST = intPreferencesKey("v_contrast")
    val V_SATURATION = intPreferencesKey("v_saturation")
    val NIGHT_BRIGHT = intPreferencesKey("night_bright")
    val NIGHT_WARM = intPreferencesKey("night_warm")
    val NIGHT_CONTRAST = intPreferencesKey("night_contrast")
    val NIGHT_SATURATION = intPreferencesKey("night_saturation")
    val MIRROR_TIER_PIN = intPreferencesKey("mirror_tier_pin")
    val VERBOSE_ERRORS = booleanPreferencesKey("verbose_errors")
    val FAVORITES = stringSetPreferencesKey("favorites")
    val FAVORITES_ORDERED = stringPreferencesKey("favorites_ordered_v2")
    val RECENT_APPS = stringPreferencesKey("recent_apps_v1")
    val AMBIENT_LIGHT = booleanPreferencesKey("ambient_light")
    val UI_BLUR = booleanPreferencesKey("ui_blur")
    val THEME_STYLE = stringPreferencesKey("theme_style")
    val THEME_SOURCE = stringPreferencesKey("theme_source")
    val THEME_SEED = intPreferencesKey("theme_seed")
    val ROOT_FIX_SW_DECODE = booleanPreferencesKey("root_fix_sw_decode")
    val LIFE_BACKLIGHT = intPreferencesKey("life_backlight")
    val LIFE_THERMAL_GUARD = booleanPreferencesKey("life_thermal_guard")
    val LIFE_THERMAL_LIMIT = intPreferencesKey("life_thermal_limit")
    val LIFE_CPU_CAP = intPreferencesKey("life_cpu_cap")
    val LIFE_GOVERNOR = stringPreferencesKey("life_governor")
    val LIFE_ANIM_OFF = booleanPreferencesKey("life_anim_off")
    val PANEL_SECONDS = intPreferencesKey("panel_seconds")
    val PANEL_WEIGHTED_SECONDS = intPreferencesKey("panel_weighted_seconds")
    val PANEL_HIGH_SECONDS = intPreferencesKey("panel_high_seconds")
    val SCRCPY_SAVED_HOST = stringPreferencesKey("scrcpy_saved_host")
    val SCRCPY_SAVED_ENCODER = stringPreferencesKey("scrcpy_saved_encoder")
    val SCRCPY_SAVED_SOFTWARE = booleanPreferencesKey("scrcpy_saved_software")
    val SCRCPY_SAVED_TIER = intPreferencesKey("scrcpy_saved_tier")
}

/** Keys removed in RADB 0.2; they are dropped on the first write after migration. */
private object LegacyKeys {
    val VIDEO_ENCODER = stringPreferencesKey("video_encoder")
    val FPS_MODE = stringPreferencesKey("fps_mode")
    val RES_MODE = stringPreferencesKey("res_mode")
    val HW_ACCEL = booleanPreferencesKey("hwaccel")
    val AUDIO_PC = booleanPreferencesKey("audio_pc")
    val KB = booleanPreferencesKey("kb")
    val AGENT_CACHE = stringPreferencesKey("agent_cache_v1")
    val EQ_BANDS = stringPreferencesKey("eq_bands")
    val EQ_ENABLED = booleanPreferencesKey("eq_enabled")
    val BASE_BRIGHTNESS = intPreferencesKey("base_brightness")
    val BASE_CONTRAST = intPreferencesKey("base_contrast")
    val BASE_SATURATION = intPreferencesKey("base_saturation")
    val NIGHT_MODE = booleanPreferencesKey("night_mode")
    val KS_LT_X = intPreferencesKey("ks_lt_x")
    val KS_LT_Y = intPreferencesKey("ks_lt_y")
    val KS_RT_X = intPreferencesKey("ks_rt_x")
    val KS_RT_Y = intPreferencesKey("ks_rt_y")
    val KS_LB_X = intPreferencesKey("ks_lb_x")
    val KS_LB_Y = intPreferencesKey("ks_lb_y")
    val KS_RB_X = intPreferencesKey("ks_rb_x")
    val KS_RB_Y = intPreferencesKey("ks_rb_y")
    val KS_ZOOM = intPreferencesKey("ks_zoom")
    val CLEAN_SECONDS = intPreferencesKey("clean_seconds")
}

class AppPreferences(context: Context) {
    private val dataStore = context.applicationContext.radbaDataStore

    val prefs: Flow<Prefs> = dataStore.data.map { p -> read(p) }
    val favorites: Flow<List<String>> = dataStore.data.map { p ->
        val ordered = p[Keys.FAVORITES_ORDERED]
        if (!ordered.isNullOrBlank()) {
            ordered.split(',').map { it.trim() }.filter { it.isNotEmpty() }.distinct()
        } else {
            (p[Keys.FAVORITES] ?: emptySet()).sorted()
        }
    }
    val recentApps: Flow<List<String>> = dataStore.data.map { p ->
        (p[Keys.RECENT_APPS] ?: "").split(',').map { it.trim() }.filter { it.isNotEmpty() }.distinct()
    }

    suspend fun current(): Prefs = prefs.first()

    suspend fun currentFavorites(): List<String> = favorites.first()

    /** Removes obsolete keys once at startup, even if the user never changes a setting. */
    suspend fun migrate() {
        dataStore.edit { p ->
            dropLegacy(p)
            if (p[Keys.FAVORITES_ORDERED] == null) {
                val legacy = p[Keys.FAVORITES]
                if (!legacy.isNullOrEmpty()) {
                    p[Keys.FAVORITES_ORDERED] = legacy.sorted().joinToString(",")
                }
                p.remove(Keys.FAVORITES)
            }
        }
    }

    suspend fun update(transform: (Prefs) -> Prefs) {
        dataStore.edit { p -> write(p, transform(read(p)).validated()) }
    }

    suspend fun setFavorites(values: List<String>) {
        dataStore.edit {
            it[Keys.FAVORITES_ORDERED] = values.distinct().joinToString(",")
            it.remove(Keys.FAVORITES)
            dropLegacy(it)
        }
    }

    suspend fun setRecentApps(values: List<String>) {
        dataStore.edit {
            it[Keys.RECENT_APPS] = values.distinct().take(50).joinToString(",")
            dropLegacy(it)
        }
    }

    private fun read(p: Preferences): Prefs = Prefs(
        host = p[Keys.HOST] ?: Prefs().host,
       mirror = p[Keys.MIRROR] ?: Prefs().mirror,
        rootFixVideo = p[Keys.ROOT_FIX_VIDEO] ?: Prefs().rootFixVideo,
        vBright = p[Keys.V_BRIGHT] ?: Prefs().vBright,
        vWarm = p[Keys.V_WARM] ?: Prefs().vWarm,
        vContrast = p[Keys.V_CONTRAST] ?: Prefs().vContrast,
        vSaturation = p[Keys.V_SATURATION] ?: Prefs().vSaturation,
        nightBright = p[Keys.NIGHT_BRIGHT] ?: Prefs().nightBright,
        nightWarm = p[Keys.NIGHT_WARM] ?: Prefs().nightWarm,
        nightContrast = p[Keys.NIGHT_CONTRAST] ?: Prefs().nightContrast,
        nightSaturation = p[Keys.NIGHT_SATURATION] ?: Prefs().nightSaturation,
        mirrorTierPin = p[Keys.MIRROR_TIER_PIN] ?: Prefs().mirrorTierPin,
        verboseErrors = p[Keys.VERBOSE_ERRORS] ?: Prefs().verboseErrors,
        ambientLight = p[Keys.AMBIENT_LIGHT] ?: Prefs().ambientLight,
        uiBlur = p[Keys.UI_BLUR] ?: Prefs().uiBlur,
        themeStyle = p[Keys.THEME_STYLE] ?: Prefs().themeStyle,
        themeSource = p[Keys.THEME_SOURCE] ?: Prefs().themeSource,
        themeSeed = p[Keys.THEME_SEED] ?: Prefs().themeSeed,
        rootFixSoftwareDecode = p[Keys.ROOT_FIX_SW_DECODE] ?: Prefs().rootFixSoftwareDecode,
        lifeBacklightPct = p[Keys.LIFE_BACKLIGHT] ?: Prefs().lifeBacklightPct,
        lifeThermalGuard = p[Keys.LIFE_THERMAL_GUARD] ?: Prefs().lifeThermalGuard,
        lifeThermalLimitC = p[Keys.LIFE_THERMAL_LIMIT] ?: Prefs().lifeThermalLimitC,
        lifeCpuCapMhz = p[Keys.LIFE_CPU_CAP] ?: Prefs().lifeCpuCapMhz,
        lifeGovernor = p[Keys.LIFE_GOVERNOR] ?: Prefs().lifeGovernor,
        lifeAnimationsOff = p[Keys.LIFE_ANIM_OFF] ?: Prefs().lifeAnimationsOff,
        panelSeconds = p[Keys.PANEL_SECONDS] ?: Prefs().panelSeconds,
        panelWeightedSeconds = p[Keys.PANEL_WEIGHTED_SECONDS] ?: Prefs().panelWeightedSeconds,
        panelHighSeconds = p[Keys.PANEL_HIGH_SECONDS] ?: Prefs().panelHighSeconds,
        scrcpySavedHost = p[Keys.SCRCPY_SAVED_HOST] ?: Prefs().scrcpySavedHost,
        scrcpySavedEncoder = p[Keys.SCRCPY_SAVED_ENCODER] ?: Prefs().scrcpySavedEncoder,
        scrcpySavedSoftware = p[Keys.SCRCPY_SAVED_SOFTWARE] ?: Prefs().scrcpySavedSoftware,
        scrcpySavedTierIndex = p[Keys.SCRCPY_SAVED_TIER] ?: Prefs().scrcpySavedTierIndex,
    ).validated()

    private fun write(p: MutablePreferences, prefs: Prefs) {
        p[Keys.HOST] = prefs.host
       p[Keys.MIRROR] = prefs.mirror
        p[Keys.ROOT_FIX_VIDEO] = prefs.rootFixVideo
        p[Keys.V_BRIGHT] = prefs.vBright
        p[Keys.V_WARM] = prefs.vWarm
        p[Keys.V_CONTRAST] = prefs.vContrast
        p[Keys.V_SATURATION] = prefs.vSaturation
        p[Keys.NIGHT_BRIGHT] = prefs.nightBright
        p[Keys.NIGHT_WARM] = prefs.nightWarm
        p[Keys.NIGHT_CONTRAST] = prefs.nightContrast
        p[Keys.NIGHT_SATURATION] = prefs.nightSaturation
        p[Keys.MIRROR_TIER_PIN] = prefs.mirrorTierPin
        p[Keys.VERBOSE_ERRORS] = prefs.verboseErrors
        p[Keys.AMBIENT_LIGHT] = prefs.ambientLight
        p[Keys.UI_BLUR] = prefs.uiBlur
        p[Keys.THEME_STYLE] = prefs.themeStyle
        p[Keys.THEME_SOURCE] = prefs.themeSource
        p[Keys.THEME_SEED] = prefs.themeSeed
        p[Keys.ROOT_FIX_SW_DECODE] = prefs.rootFixSoftwareDecode
        p[Keys.LIFE_BACKLIGHT] = prefs.lifeBacklightPct
        p[Keys.LIFE_THERMAL_GUARD] = prefs.lifeThermalGuard
        p[Keys.LIFE_THERMAL_LIMIT] = prefs.lifeThermalLimitC
        p[Keys.LIFE_CPU_CAP] = prefs.lifeCpuCapMhz
        p[Keys.LIFE_GOVERNOR] = prefs.lifeGovernor
        p[Keys.LIFE_ANIM_OFF] = prefs.lifeAnimationsOff
        p[Keys.PANEL_SECONDS] = prefs.panelSeconds
        p[Keys.PANEL_WEIGHTED_SECONDS] = prefs.panelWeightedSeconds
        p[Keys.PANEL_HIGH_SECONDS] = prefs.panelHighSeconds
        p[Keys.SCRCPY_SAVED_HOST] = prefs.scrcpySavedHost
        p[Keys.SCRCPY_SAVED_ENCODER] = prefs.scrcpySavedEncoder
        p[Keys.SCRCPY_SAVED_SOFTWARE] = prefs.scrcpySavedSoftware
        p[Keys.SCRCPY_SAVED_TIER] = prefs.scrcpySavedTierIndex
        dropLegacy(p)
    }

    private fun dropLegacy(p: MutablePreferences) {
        p.remove(LegacyKeys.VIDEO_ENCODER)
        p.remove(LegacyKeys.FPS_MODE)
        p.remove(LegacyKeys.RES_MODE)
        p.remove(LegacyKeys.HW_ACCEL)
        p.remove(LegacyKeys.AUDIO_PC)
        p.remove(LegacyKeys.KB)
        p.remove(LegacyKeys.AGENT_CACHE)
        p.remove(LegacyKeys.EQ_BANDS)
        p.remove(LegacyKeys.EQ_ENABLED)
        p.remove(LegacyKeys.BASE_BRIGHTNESS)
        p.remove(LegacyKeys.BASE_CONTRAST)
        p.remove(LegacyKeys.BASE_SATURATION)
        p.remove(LegacyKeys.NIGHT_MODE)
        p.remove(LegacyKeys.KS_LT_X)
        p.remove(LegacyKeys.KS_LT_Y)
        p.remove(LegacyKeys.KS_RT_X)
        p.remove(LegacyKeys.KS_RT_Y)
        p.remove(LegacyKeys.KS_LB_X)
        p.remove(LegacyKeys.KS_LB_Y)
        p.remove(LegacyKeys.KS_RB_X)
        p.remove(LegacyKeys.KS_RB_Y)
        p.remove(LegacyKeys.KS_ZOOM)
        p.remove(LegacyKeys.CLEAN_SECONDS)
    }

    private fun Prefs.validated(): Prefs = copy(
        vBright = vBright.coerceIn(10, 100),
        vWarm = vWarm.coerceIn(0, 100),
        vContrast = vContrast.coerceIn(50, 150),
        vSaturation = vSaturation.coerceIn(0, 200),
        nightBright = nightBright.coerceIn(10, 99),
        nightWarm = nightWarm.coerceIn(0, 100),
        nightContrast = nightContrast.coerceIn(50, 150),
        nightSaturation = nightSaturation.coerceIn(0, 200),
        mirrorTierPin = mirrorTierPin.coerceIn(-1, 3),
        themeStyle = themeStyle.takeIf { it in THEME_STYLES } ?: Prefs().themeStyle,
        themeSource = themeSource.takeIf { it in THEME_SOURCES } ?: Prefs().themeSource,
        lifeBacklightPct = lifeBacklightPct.coerceIn(10, 100),
        lifeThermalLimitC = lifeThermalLimitC.coerceIn(75, 100),
        lifeCpuCapMhz = lifeCpuCapMhz.coerceIn(0, 2500),
        lifeGovernor = lifeGovernor.takeIf { it.isNotBlank() && it.length <= 24 } ?: Prefs().lifeGovernor,
        panelSeconds = panelSeconds.coerceAtLeast(0),
        panelWeightedSeconds = panelWeightedSeconds.coerceAtLeast(0),
        panelHighSeconds = panelHighSeconds.coerceAtLeast(0),
        scrcpySavedTierIndex = scrcpySavedTierIndex.coerceIn(0, 3),
    )
}

val THEME_STYLES = listOf("TONAL_SPOT", "VIBRANT", "EXPRESSIVE", "NEUTRAL", "MONOCHROME", "RAINBOW", "FRUIT_SALAD")
val THEME_SOURCES = listOf("WALLPAPER", "PRIMARY", "SECONDARY", "TERTIARY")
