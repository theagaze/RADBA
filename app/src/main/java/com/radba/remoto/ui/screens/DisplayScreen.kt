package com.radba.remoto.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.radba.remoto.MainViewModel
import com.radba.remoto.R
import com.radba.remoto.ui.components.FitText
import com.radba.remoto.ui.components.RadbaButton
import com.radba.remoto.ui.components.RadbaButtonStyle
import com.radba.remoto.ui.components.RadbaCard
import com.radba.remoto.ui.components.SectionHeader
import com.radba.remoto.ui.theme.LocalRadbaExtra

@Composable
fun DisplayScreen(viewModel: MainViewModel, state: MainViewModel.UiState) {
    val colors = MaterialTheme.colorScheme
    val extra = LocalRadbaExtra.current
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(14.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        item {
            SectionHeader(
                title = stringResource(R.string.settings_brightness),
                subtitle = stringResource(R.string.settings_display_desc),
            )
            if (state.rootStatus.available != true) {
                Text(
                    text = stringResource(R.string.settings_requires_root_hint),
                    style = MaterialTheme.typography.bodySmall,
                    color = extra.warning,
                    modifier = Modifier.padding(bottom = 6.dp, start = 4.dp),
                )
            }
            RadbaCard(modifier = Modifier.fillMaxWidth()) {
                DisplaySliderRow(
                    title = stringResource(R.string.settings_brightness_virtual),
                    valuePct = state.brightnessPct,
                    range = 10f..100f,
                    trackColor = extra.warning,
                    minusDesc = stringResource(R.string.home_decrease_brightness),
                    plusDesc = stringResource(R.string.home_increase_brightness),
                    onMinus = { viewModel.setBrightness(state.brightnessPct - 5, null) },
                    onPlus = { viewModel.setBrightness(state.brightnessPct + 5, null) },
                    onChange = { value -> viewModel.setBrightness(value, null, true) },
                )
                DisplaySliderRow(
                    title = stringResource(R.string.settings_warm_filter),
                    valuePct = state.warmPct,
                    range = 0f..100f,
                    trackColor = colors.primary,
                    minusDesc = stringResource(R.string.home_decrease_brightness),
                    plusDesc = stringResource(R.string.home_increase_brightness),
                    onMinus = { viewModel.setBrightness(state.brightnessPct, state.warmPct - 5) },
                    onPlus = { viewModel.setBrightness(state.brightnessPct, state.warmPct + 5) },
                    onChange = { value -> viewModel.setBrightness(state.brightnessPct, value, true) },
                )
                DisplaySliderRow(
                    title = stringResource(R.string.settings_contrast),
                    valuePct = state.contrastPct,
                    range = 50f..150f,
                    trackColor = colors.secondary,
                    minusDesc = stringResource(R.string.settings_decrease_contrast),
                    plusDesc = stringResource(R.string.settings_increase_contrast),
                    onMinus = { viewModel.setDisplayParams(state.brightnessPct, state.warmPct, state.contrastPct - 5, null) },
                    onPlus = { viewModel.setDisplayParams(state.brightnessPct, state.warmPct, state.contrastPct + 5, null) },
                    onChange = { value -> viewModel.setDisplayParams(state.brightnessPct, state.warmPct, value, null) },
                )
                DisplaySliderRow(
                    title = stringResource(R.string.settings_saturation),
                    valuePct = state.saturationPct,
                    range = 0f..200f,
                    trackColor = colors.tertiary,
                    minusDesc = stringResource(R.string.settings_decrease_saturation),
                    plusDesc = stringResource(R.string.settings_increase_saturation),
                    onMinus = { viewModel.setDisplayParams(state.brightnessPct, state.warmPct, null, state.saturationPct - 5) },
                    onPlus = { viewModel.setDisplayParams(state.brightnessPct, state.warmPct, null, state.saturationPct + 5) },
                    onChange = { value -> viewModel.setDisplayParams(state.brightnessPct, state.warmPct, null, value) },
                )
                Row(
                    modifier = Modifier.fillMaxWidth().padding(top = 4.dp),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    for ((label, pct, warm) in listOf(
                        Triple(stringResource(R.string.settings_preset_normal), 100, 0),
                        Triple(stringResource(R.string.settings_preset_cinema), 65, 0),
                        Triple(stringResource(R.string.settings_preset_night), 35, 15),
                        Triple(stringResource(R.string.settings_preset_min), 15, 0),
                    )) {
                        FilterChip(
                            selected = state.brightnessPct == pct && state.warmPct == warm,
                            onClick = { viewModel.applyBrightnessPreset(pct, warm) },
                            label = { FitText(text = label) },
                            modifier = Modifier.weight(1f),
                        )
                    }
                }
                Row(
                    modifier = Modifier.fillMaxWidth().padding(top = 10.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    RadbaButton(
                        text = stringResource(R.string.life_daylight_apply),
                        onClick = { viewModel.applyDaylightPreset() },
                        modifier = Modifier.weight(1f),
                        style = RadbaButtonStyle.Filled,
                    )
                    RadbaButton(
                        text = stringResource(R.string.settings_reset_display),
                        onClick = { viewModel.resetDisplaySettings() },
                        modifier = Modifier.weight(1f),
                        style = RadbaButtonStyle.Tonal,
                    )
                }
                Text(
                    text = stringResource(R.string.settings_brightness_desc),
                    style = MaterialTheme.typography.bodySmall,
                    color = colors.onSurfaceVariant,
                    modifier = Modifier.padding(top = 8.dp),
                )
            }
        }

        item {
            SectionHeader(title = stringResource(R.string.settings_display_title))
            RadbaCard(modifier = Modifier.fillMaxWidth()) {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f).padding(end = 8.dp)) {
                        Text(stringResource(R.string.settings_ambient_light), style = MaterialTheme.typography.bodyLarge)
                        Text(
                            stringResource(R.string.settings_ambient_light_desc),
                            style = MaterialTheme.typography.bodySmall,
                            color = colors.onSurfaceVariant,
                        )
                    }
                    Switch(checked = state.prefs.ambientLight, onCheckedChange = { viewModel.setAmbientLight(it) })
                }
                Row(
                    Modifier.fillMaxWidth().padding(top = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(Modifier.weight(1f).padding(end = 8.dp)) {
                        Text(stringResource(R.string.settings_ui_blur), style = MaterialTheme.typography.bodyLarge)
                        Text(
                            stringResource(R.string.settings_ui_blur_desc),
                            style = MaterialTheme.typography.bodySmall,
                            color = colors.onSurfaceVariant,
                        )
                    }
                    Switch(checked = state.prefs.uiBlur, onCheckedChange = { viewModel.setUiBlur(it) })
                }
            }
        }

        item {
            SectionHeader(title = stringResource(R.string.settings_theme_style))
            RadbaCard(modifier = Modifier.fillMaxWidth()) {
                val styles = listOf(
                    "TONAL_SPOT" to R.string.theme_style_tonal_spot,
                    "VIBRANT" to R.string.theme_style_vibrant,
                    "EXPRESSIVE" to R.string.theme_style_expressive,
                    "NEUTRAL" to R.string.theme_style_neutral,
                    "MONOCHROME" to R.string.theme_style_monochrome,
                    "RAINBOW" to R.string.theme_style_rainbow,
                    "FRUIT_SALAD" to R.string.theme_style_fruit_salad,
                )
                FlowChips(styles, state.prefs.themeStyle) { viewModel.setThemeStyle(it) }
                Text(
                    stringResource(R.string.settings_theme_source),
                    style = MaterialTheme.typography.bodyLarge,
                    modifier = Modifier.padding(top = 12.dp, bottom = 6.dp),
                )
                val sources = listOf(
                    "WALLPAPER" to R.string.theme_source_wallpaper,
                    "PRIMARY" to R.string.theme_source_primary,
                    "SECONDARY" to R.string.theme_source_secondary,
                    "TERTIARY" to R.string.theme_source_tertiary,
                )
                FlowChips(sources, state.prefs.themeSource) { viewModel.setThemeSource(it) }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun FlowChips(options: List<Pair<String, Int>>, selected: String, onSelect: (String) -> Unit) {
    FlowRow(
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        options.forEach { (key, labelRes) ->
            FilterChip(
                selected = selected == key,
                onClick = { onSelect(key) },
                label = { FitText(text = stringResource(labelRes)) },
            )
        }
    }
}

@Composable
private fun DisplaySliderRow(
    title: String,
    valuePct: Int,
    range: ClosedFloatingPointRange<Float>,
    trackColor: Color,
    minusDesc: String,
    plusDesc: String,
    onMinus: () -> Unit,
    onPlus: () -> Unit,
    onChange: (Int) -> Unit,
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(text = title, style = MaterialTheme.typography.bodyLarge, modifier = Modifier.weight(1f))
        Text(text = "$valuePct%", style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold)
        IconButton(onClick = onMinus, modifier = Modifier.size(44.dp)) {
            Icon(painter = painterResource(R.drawable.ic_remove), contentDescription = minusDesc, modifier = Modifier.size(22.dp))
        }
        IconButton(onClick = onPlus, modifier = Modifier.size(44.dp)) {
            Icon(painter = painterResource(R.drawable.ic_add), contentDescription = plusDesc, modifier = Modifier.size(22.dp))
        }
    }
    Slider(
        value = valuePct.toFloat(),
        onValueChange = { value -> onChange(value.toInt()) },
        modifier = Modifier.fillMaxWidth().semantics { stateDescription = "$valuePct%" },
        valueRange = range,
        colors = SliderDefaults.colors(activeTrackColor = trackColor),
    )
}
