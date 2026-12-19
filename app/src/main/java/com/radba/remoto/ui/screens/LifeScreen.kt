package com.radba.remoto.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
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
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.dp
import com.radba.remoto.MainViewModel
import com.radba.remoto.R
import com.radba.remoto.data.ConnectionState
import com.radba.remoto.data.Tab
import com.radba.remoto.ui.components.FitText
import com.radba.remoto.ui.components.RadbaButton
import com.radba.remoto.ui.components.RadbaButtonStyle
import com.radba.remoto.ui.components.RadbaCard
import com.radba.remoto.ui.components.SectionHeader
import com.radba.remoto.ui.theme.LocalRadbaExtra
import java.util.Locale
import kotlin.math.roundToInt

private fun lifeHours(seconds: Int): String = String.format(Locale.US, "%.1f h", seconds / 3600.0)

/**
 * Vida útil: protecao do hardware optico do projetor (painel LCD, polarizadores
 * e backlight LED), nao do sistema. O controle principal e o backlight real
 * do LED, separado do filtro de brilho virtual da aba Imagem.
 */
@Composable
fun LifeScreen(viewModel: MainViewModel, state: MainViewModel.UiState) {
    val colors = MaterialTheme.colorScheme
    val extra = LocalRadbaExtra.current
    LaunchedEffect(Unit) { viewModel.refreshLifeState() }
    val offline = state.connection == ConnectionState.DISCONNECTED
    val stockMax = state.cpuStockMaxMhz.takeIf { it > 0 } ?: (state.cpuFreqsMhz.maxOrNull() ?: 1464)
    val freqMin = state.cpuFreqsMhz.minOrNull() ?: 100
    val displayCap = if (state.cpuCapMhz > 0) state.cpuCapMhz else stockMax
    var capDraft by remember(state.cpuCapMhz, stockMax) { mutableFloatStateOf(displayCap.toFloat()) }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(12.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item {
            SectionHeader(
                title = stringResource(R.string.life_title),
                subtitle = stringResource(R.string.life_subtitle),
            )
            if (state.rootStatus.available != true) {
                Text(
                    text = stringResource(R.string.life_requires_root_hint),
                    style = MaterialTheme.typography.bodySmall,
                    color = extra.warning,
                    modifier = Modifier.padding(bottom = 6.dp),
                )
            }
            RadbaCard(modifier = Modifier.fillMaxWidth()) {
                Text(
                    text = stringResource(R.string.life_status),
                    style = MaterialTheme.typography.titleMedium,
                )
                val tempText = state.socTempC?.let { String.format(Locale.US, "%.1f °C", it) } ?: "-- °C"
                val govText = state.cpuGovernor.ifBlank { "schedutil" }
                Text(
                    text = stringResource(R.string.life_soc_temp, tempText),
                    style = MaterialTheme.typography.bodyLarge,
                    modifier = Modifier.padding(top = 6.dp),
                )
                Text(
                    text = stringResource(R.string.life_backlight_now, state.realBacklightPct),
                    style = MaterialTheme.typography.bodyMedium,
                    color = colors.onSurfaceVariant,
                )
                Text(
                    text = stringResource(R.string.life_cpu_now, state.cpuCurrentMhz / 1000, govText),
                    style = MaterialTheme.typography.bodyMedium,
                    color = colors.onSurfaceVariant,
                )
                if (offline) {
                    Text(
                        text = stringResource(R.string.life_offline_hint),
                        style = MaterialTheme.typography.bodySmall,
                        color = colors.onSurfaceVariant,
                        modifier = Modifier.padding(top = 4.dp),
                    )
                }
            }
        }

        item {
            SectionHeader(title = stringResource(R.string.life_backlight_title))
            RadbaCard(modifier = Modifier.fillMaxWidth()) {
                LifeSliderRow(
                    title = stringResource(R.string.life_backlight_title),
                    value = state.lifeBacklightPct,
                    range = 10f..100f,
                    valueSuffix = "%",
                    trackColor = extra.warning,
                    onChange = { viewModel.setRealBacklight(it) },
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    for (pct in listOf(100, 85, 70, 50)) {
                        FilterChip(
                            selected = state.lifeBacklightPct == pct,
                            onClick = { viewModel.setRealBacklight(pct) },
                            label = { FitText(text = "$pct%") },
                            modifier = Modifier.weight(1f),
                        )
                    }
                }
                Text(
                    text = stringResource(R.string.life_backlight_desc),
                    style = MaterialTheme.typography.bodySmall,
                    color = colors.onSurfaceVariant,
                    modifier = Modifier.padding(top = 6.dp),
                )
                Text(
                    text = stringResource(R.string.life_backlight_separate_note),
                    style = MaterialTheme.typography.bodySmall,
                    color = colors.onSurfaceVariant,
                    modifier = Modifier.padding(top = 2.dp),
                )
            }
        }

        item {
            SectionHeader(title = stringResource(R.string.life_guard_title))
            RadbaCard(modifier = Modifier.fillMaxWidth()) {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(stringResource(R.string.life_guard_title), style = MaterialTheme.typography.bodyLarge)
                        Text(
                            stringResource(R.string.life_guard_desc),
                            style = MaterialTheme.typography.bodySmall,
                            color = colors.onSurfaceVariant,
                        )
                    }
                    Switch(
                        checked = state.prefs.lifeThermalGuard,
                        onCheckedChange = { viewModel.setLifeThermalGuard(it) },
                        modifier = Modifier.heightIn(min = 48.dp),
                    )
                }
                LifeSliderRow(
                    title = stringResource(R.string.life_guard_limit),
                    value = state.prefs.lifeThermalLimitC,
                    range = 75f..100f,
                    valueSuffix = " °C",
                    trackColor = colors.error,
                    onChange = { viewModel.setLifeThermalLimit(it) },
                )
            }
        }

        item {
            SectionHeader(title = stringResource(R.string.life_heat_title))
            RadbaCard(modifier = Modifier.fillMaxWidth()) {
                Text(
                    stringResource(R.string.life_heat_desc),
                    style = MaterialTheme.typography.bodySmall,
                    color = colors.onSurfaceVariant,
                )
                Row(
                    Modifier.fillMaxWidth().padding(top = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        stringResource(R.string.life_cpu_cap),
                        style = MaterialTheme.typography.bodyLarge,
                        modifier = Modifier.weight(1f),
                    )
                    Text(
                        text = if (state.cpuCapMhz > 0) "${state.cpuCapMhz / 1000} MHz" else stringResource(R.string.life_cpu_stock),
                        style = MaterialTheme.typography.labelLarge,
                    )
                }
                Slider(
                    value = capDraft.coerceIn(freqMin.toFloat(), stockMax.toFloat()),
                    onValueChange = { capDraft = it },
                    onValueChangeFinished = { viewModel.setCpuCap(capDraft.roundToInt()) },
                    valueRange = freqMin.toFloat()..stockMax.toFloat(),
                    colors = SliderDefaults.colors(activeTrackColor = colors.secondary),
                    modifier = Modifier.fillMaxWidth().semantics {
                        stateDescription = "${capDraft.roundToInt() / 1000} MHz"
                    },
                )
                Text(
                    stringResource(R.string.life_governor),
                    style = MaterialTheme.typography.bodyLarge,
                    modifier = Modifier.padding(top = 6.dp),
                )
                Row(
                    modifier = Modifier.fillMaxWidth().padding(top = 4.dp),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    val governors = state.cpuGovernors.ifEmpty { listOf("schedutil", "powersave") }
                    governors.take(4).forEach { gov ->
                        FilterChip(
                            selected = state.cpuGovernor == gov,
                            onClick = { viewModel.setCpuGovernor(gov) },
                            label = { FitText(text = gov) },
                            modifier = Modifier.weight(1f),
                        )
                    }
                }
                Row(
                    Modifier.fillMaxWidth().padding(top = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(Modifier.weight(1f)) {
                        Text(stringResource(R.string.life_anim_off), style = MaterialTheme.typography.bodyLarge)
                        Text(
                            stringResource(R.string.life_anim_desc),
                            style = MaterialTheme.typography.bodySmall,
                            color = colors.onSurfaceVariant,
                        )
                    }
                    Switch(
                        checked = state.prefs.lifeAnimationsOff,
                        onCheckedChange = { viewModel.setLifeAnimationsOff(it) },
                        modifier = Modifier.heightIn(min = 48.dp),
                    )
                }
            }
        }

        item {
            SectionHeader(title = stringResource(R.string.life_daylight_title))
            RadbaCard(modifier = Modifier.fillMaxWidth()) {
                RadbaButton(
                    text = stringResource(R.string.life_saver_apply),
                    onClick = { viewModel.applyPanelSaverPreset() },
                    modifier = Modifier.fillMaxWidth(),
                    style = RadbaButtonStyle.Tonal,
                )
            }
        }

        item {
            SectionHeader(title = stringResource(R.string.life_panel_title))
            RadbaCard(modifier = Modifier.fillMaxWidth()) {
                Text(
                    stringResource(R.string.life_panel_hours, lifeHours(state.panelSeconds)),
                    style = MaterialTheme.typography.bodyLarge,
                )
                Text(
                    stringResource(R.string.life_panel_weighted, lifeHours(state.panelWeightedSeconds)),
                    style = MaterialTheme.typography.bodyMedium,
                    color = colors.onSurfaceVariant,
                )
                Text(
                    stringResource(R.string.life_panel_high, lifeHours(state.panelHighSeconds)),
                    style = MaterialTheme.typography.bodyMedium,
                    color = colors.onSurfaceVariant,
                )
            }
        }

        item {
            SectionHeader(title = stringResource(R.string.life_memory_title))
            RadbaCard(modifier = Modifier.fillMaxWidth()) {
                Text(
                    stringResource(R.string.life_memory_desc),
                    style = MaterialTheme.typography.bodySmall,
                    color = colors.onSurfaceVariant,
                )
                RadbaButton(
                    text = if (state.lifeBusy) stringResource(R.string.life_clean_busy) else stringResource(R.string.life_clean_button),
                    onClick = { viewModel.cleanBackgroundApps() },
                    modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
                    style = RadbaButtonStyle.Filled,
                )
                RadbaButton(
                    text = stringResource(R.string.life_processes_button),
                    onClick = { viewModel.selectTab(Tab.PERF) },
                    modifier = Modifier.fillMaxWidth().padding(top = 6.dp),
                    style = RadbaButtonStyle.Tonal,
                )
            }
        }

        item {
            RadbaCard(modifier = Modifier.fillMaxWidth()) {
                RadbaButton(
                    text = stringResource(R.string.life_reset),
                    onClick = { viewModel.resetLifeSettings() },
                    modifier = Modifier.fillMaxWidth(),
                    style = RadbaButtonStyle.Danger,
                )
                Text(
                    stringResource(R.string.life_reset_desc),
                    style = MaterialTheme.typography.bodySmall,
                    color = colors.onSurfaceVariant,
                    modifier = Modifier.padding(top = 4.dp),
                )
            }
        }
    }
}

@Composable
private fun LifeSliderRow(
    title: String,
    value: Int,
    range: ClosedFloatingPointRange<Float>,
    valueSuffix: String,
    trackColor: Color,
    onChange: (Int) -> Unit,
) {
    Row(
        modifier = Modifier.fillMaxWidth().padding(top = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(text = title, style = MaterialTheme.typography.bodyLarge, modifier = Modifier.weight(1f))
        Text(text = "$value$valueSuffix", style = MaterialTheme.typography.labelLarge)
        IconButton(
            onClick = { onChange(value - 5) },
            modifier = Modifier.size(48.dp),
        ) {
            Icon(
                painter = painterResource(R.drawable.ic_remove),
                contentDescription = stringResource(R.string.life_decrease),
                modifier = Modifier.size(24.dp),
            )
        }
        IconButton(
            onClick = { onChange(value + 5) },
            modifier = Modifier.size(48.dp),
        ) {
            Icon(
                painter = painterResource(R.drawable.ic_add),
                contentDescription = stringResource(R.string.life_increase),
                modifier = Modifier.size(24.dp),
            )
        }
    }
    Slider(
        value = value.toFloat().coerceIn(range),
        onValueChange = { onChange(it.roundToInt()) },
        modifier = Modifier.fillMaxWidth().semantics { stateDescription = "$value$valueSuffix" },
        valueRange = range,
        colors = SliderDefaults.colors(activeTrackColor = trackColor),
    )
}
