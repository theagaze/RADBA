package com.radba.remoto.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.radba.remoto.MainViewModel
import com.radba.remoto.R
import com.radba.remoto.data.ToastKind
import com.radba.remoto.ui.components.RadbaButton
import com.radba.remoto.ui.components.RadbaButtonStyle
import com.radba.remoto.ui.components.RadbaCard
import com.radba.remoto.ui.components.SectionHeader
import com.radba.remoto.ui.components.StatusChip
import com.radba.remoto.ui.components.StatusKind
import com.radba.remoto.ui.theme.LocalRadbaExtra

@Composable
fun SettingsScreen(viewModel: MainViewModel, state: MainViewModel.UiState) {
    val prefs = state.prefs
    var hostDraft by remember { mutableStateOf(prefs.host) }
    LaunchedEffect(prefs.host) { hostDraft = prefs.host }

    var pairDialog by remember { mutableStateOf(false) }
    var pairAddress by remember { mutableStateOf(prefs.host.substringBefore(":") + ":") }
    var pairCode by remember { mutableStateOf("") }

    val colors = MaterialTheme.colorScheme
    val extra = LocalRadbaExtra.current

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(12.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item {
            SectionHeader(title = stringResource(R.string.settings_connection))
            RadbaCard(modifier = Modifier.fillMaxWidth()) {
                OutlinedTextField(
                    value = hostDraft,
                    onValueChange = { hostDraft = it },
                    modifier = Modifier.fillMaxWidth(),
                    singleLine = true,
                    shape = RoundedCornerShape(16.dp),
                    keyboardOptions = KeyboardOptions(
                        keyboardType = KeyboardType.Uri,
                        imeAction = ImeAction.Done,
                    ),
                )
                Row(
                    modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    RadbaButton(
                        text = stringResource(R.string.settings_save),
                        onClick = { viewModel.setHost(hostDraft) },
                        modifier = Modifier.weight(1f),
                        style = RadbaButtonStyle.Filled,
                    )
                    RadbaButton(
                        text = stringResource(R.string.settings_reconnect),
                        onClick = { viewModel.reconnect() },
                        modifier = Modifier.weight(1f),
                        style = RadbaButtonStyle.Tonal,
                    )
                }
                Text(
                    text = stringResource(R.string.settings_connection_status, state.connectionText),
                    style = MaterialTheme.typography.bodySmall,
                    color = colors.onSurfaceVariant,
                    modifier = Modifier.padding(top = 8.dp),
                )
                Text(
                    text = stringResource(R.string.settings_address, prefs.host),
                    style = MaterialTheme.typography.bodySmall,
                    color = colors.onSurfaceVariant,
                )
                state.settingsNote?.let { note ->
                    val noteContainer = when (note.kind) {
                        ToastKind.OK -> extra.successContainer
                        ToastKind.ERROR -> colors.errorContainer
                        ToastKind.INFO -> colors.secondaryContainer
                    }
                    val noteContent = when (note.kind) {
                        ToastKind.OK -> extra.onSuccessContainer
                        ToastKind.ERROR -> colors.onErrorContainer
                        ToastKind.INFO -> colors.onSecondaryContainer
                    }
                    Surface(
                        shape = RoundedCornerShape(999.dp),
                        color = noteContainer,
                        contentColor = noteContent,
                        modifier = Modifier.padding(top = 8.dp),
                    ) {
                        Text(
                            text = note.text,
                            style = MaterialTheme.typography.labelMedium,
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                        )
                    }
                }
                RadbaButton(
                    text = stringResource(R.string.settings_pair_android11),
                    onClick = {
                        pairAddress = prefs.host.substringBefore(":") + ":"
                        pairCode = ""
                        pairDialog = true
                    },
                    modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
                    style = RadbaButtonStyle.Tonal,
                )
                RadbaButton(
                    text = stringResource(R.string.settings_persistent_port),
                    onClick = { viewModel.setPersistentAdbPort() },
                    modifier = Modifier.fillMaxWidth().padding(top = 6.dp),
                    style = RadbaButtonStyle.Filled,
                )
                Text(
                    text = stringResource(R.string.settings_persistent_port_desc),
                    style = MaterialTheme.typography.bodySmall,
                    color = colors.onSurfaceVariant,
                    modifier = Modifier.padding(top = 6.dp),
                )
                SelectionContainer {
                    Text(
                        text = stringResource(R.string.settings_persistent_port_cmd),
                        style = MaterialTheme.typography.labelSmall.copy(fontFamily = FontFamily.Monospace),
                        color = colors.onSurfaceVariant,
                        modifier = Modifier.padding(top = 4.dp),
                    )
                }
            }
        }

        item {
            SectionHeader(title = stringResource(R.string.settings_transmission))
            RadbaCard(modifier = Modifier.fillMaxWidth()) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = stringResource(R.string.settings_live_mirror),
                            style = MaterialTheme.typography.bodyLarge,
                        )
                        Text(
                            text = stringResource(R.string.settings_live_mirror_desc),
                            style = MaterialTheme.typography.bodySmall,
                            color = colors.onSurfaceVariant,
                        )
                    }
                    Switch(
                        checked = prefs.mirror,
                        onCheckedChange = { viewModel.setMirrorEnabled(it) },
                        modifier = Modifier.heightIn(min = 48.dp),
                    )
                }
                Text(
                    text = stringResource(
                        R.string.settings_active_profile,
                        state.mirrorTier,
                        state.mirrorFps,
                        state.mirrorLatencyMs,
                    ),
                    style = MaterialTheme.typography.bodySmall,
                    color = colors.primary,
                    modifier = Modifier.padding(top = 6.dp),
                )
                RadbaButton(
                    text = stringResource(R.string.settings_restart_video),
                    onClick = { viewModel.startMirror() },
                    modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
                    style = RadbaButtonStyle.Filled,
                )
            }
        }

        item {
            SectionHeader(title = stringResource(R.string.settings_root))
            RadbaCard(modifier = Modifier.fillMaxWidth()) {
                val root = state.rootStatus
                val rootLabel = when (root.available) {
                    null -> stringResource(R.string.settings_root_checking)
                    true -> stringResource(R.string.settings_root_available, root.detail.ifBlank { "uid=0" })
                    false -> stringResource(R.string.settings_root_unavailable, root.detail.ifBlank { stringResource(R.string.common_unavailable) })
                }
                val rootKind = when (root.available) {
                    true -> StatusKind.Ok
                    false -> StatusKind.Error
                    null -> StatusKind.Neutral
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = stringResource(R.string.settings_root),
                        style = MaterialTheme.typography.bodyLarge,
                        modifier = Modifier.weight(1f),
                    )
                    StatusChip(text = rootLabel, kind = rootKind)
                }
                Row(
                    modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = stringResource(R.string.settings_root_fix),
                        style = MaterialTheme.typography.bodyLarge,
                        modifier = Modifier.weight(1f),
                    )
                    Switch(
                        checked = prefs.rootFixVideo,
                        onCheckedChange = { viewModel.setRootFix(it) },
                        modifier = Modifier.heightIn(min = 48.dp),
                    )
                }
                Text(
                    text = stringResource(R.string.settings_root_fix_desc),
                    style = MaterialTheme.typography.bodySmall,
                    color = colors.onSurfaceVariant,
                    modifier = Modifier.padding(top = 6.dp),
                )
            }
        }

        item {
            SectionHeader(title = stringResource(R.string.settings_audio))
            RadbaCard(modifier = Modifier.fillMaxWidth()) {
                Text(
                    text = stringResource(R.string.settings_audio_desc),
                    style = MaterialTheme.typography.bodySmall,
                    color = colors.onSurfaceVariant,
                )
                Text(
                    text = state.audioEqStatus,
                    style = MaterialTheme.typography.bodySmall,
                    color = colors.onSurfaceVariant,
                    modifier = Modifier.padding(top = 6.dp),
                )
                RadbaButton(
                    text = stringResource(R.string.settings_audio_apply),
                    onClick = { viewModel.applyDialogueAudioPreset() },
                    modifier = Modifier.fillMaxWidth().padding(top = 10.dp),
                    style = RadbaButtonStyle.Tonal,
                )
                RadbaButton(
                    text = stringResource(R.string.settings_audio_reset),
                    onClick = { viewModel.resetAudioEqualizer() },
                    modifier = Modifier.fillMaxWidth().padding(top = 6.dp),
                    style = RadbaButtonStyle.Outlined,
                )
            }
        }

        item {
            SectionHeader(title = stringResource(R.string.settings_brightness))
            if (state.rootStatus.available != true) {
                Text(
                    text = stringResource(R.string.settings_requires_root_hint),
                    style = MaterialTheme.typography.bodySmall,
                    color = LocalRadbaExtra.current.warning,
                    modifier = Modifier.padding(bottom = 6.dp),
                )
            }
            RadbaCard(modifier = Modifier.fillMaxWidth()) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = stringResource(R.string.settings_brightness_virtual),
                        style = MaterialTheme.typography.bodyLarge,
                        modifier = Modifier.weight(1f),
                    )
                    Text(
                        text = "${state.brightnessPct}%",
                        style = MaterialTheme.typography.labelLarge,
                    )
                }
                Slider(
                    value = state.brightnessPct.toFloat(),
                    onValueChange = { value -> viewModel.setBrightness(value.toInt(), null, true) },
                    modifier = Modifier.fillMaxWidth(),
                    valueRange = 10f..100f,
                    colors = SliderDefaults.colors(activeTrackColor = extra.warning),
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = stringResource(R.string.settings_warm_filter),
                        style = MaterialTheme.typography.bodyLarge,
                        modifier = Modifier.weight(1f),
                    )
                    Text(
                        text = "${state.warmPct}%",
                        style = MaterialTheme.typography.labelLarge,
                    )
                }
                Slider(
                    value = state.warmPct.toFloat(),
                    onValueChange = { value -> viewModel.setBrightness(state.brightnessPct, value.toInt(), true) },
                    modifier = Modifier.fillMaxWidth(),
                    valueRange = 0f..100f,
                    colors = SliderDefaults.colors(activeTrackColor = colors.primary),
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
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
                            label = { Text(text = label) },
                            modifier = Modifier.weight(1f),
                        )
                    }
                }
                Text(
                    text = stringResource(R.string.settings_brightness_desc),
                    style = MaterialTheme.typography.bodySmall,
                    color = colors.onSurfaceVariant,
                    modifier = Modifier.padding(top = 6.dp),
                )
            }
        }

        item {
            SectionHeader(title = stringResource(R.string.settings_diagnostics))
            RadbaCard(modifier = Modifier.fillMaxWidth()) {
                val verboseErrors = prefs.verboseErrors
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = stringResource(R.string.settings_diag_toggle),
                        style = MaterialTheme.typography.bodyLarge,
                        modifier = Modifier.weight(1f),
                    )
                    Switch(
                        checked = verboseErrors,
                        onCheckedChange = { viewModel.setVerboseErrors(it) },
                        colors = SwitchDefaults.colors(
                            checkedTrackColor = colors.error,
                            checkedThumbColor = colors.onError,
                        ),
                    )
                }
                Text(
                    text = stringResource(R.string.settings_diag_desc),
                    style = MaterialTheme.typography.bodySmall,
                    color = colors.onSurfaceVariant,
                    modifier = Modifier.padding(top = 6.dp),
                )
                if (verboseErrors) {
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = stringResource(R.string.settings_diag_events, state.errorLog.size),
                            style = MaterialTheme.typography.bodySmall,
                            color = colors.onSurfaceVariant,
                            modifier = Modifier.weight(1f),
                        )
                        RadbaButton(
                            text = stringResource(R.string.settings_diag_clear),
                            onClick = { viewModel.clearErrorLog() },
                            style = RadbaButtonStyle.Danger,
                        )
                    }
                    Surface(
                        shape = RoundedCornerShape(16.dp),
                        color = colors.surfaceContainerLow,
                        modifier = Modifier.fillMaxWidth().padding(top = 6.dp),
                    ) {
                        SelectionContainer {
                            androidx.compose.foundation.lazy.LazyColumn(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .heightIn(max = 240.dp)
                                    .padding(10.dp),
                                verticalArrangement = Arrangement.spacedBy(4.dp),
                            ) {
                                if (state.errorLog.isEmpty()) {
                                    item {
                                        Text(
                                            text = stringResource(R.string.settings_diag_empty),
                                            style = MaterialTheme.typography.bodySmall,
                                            color = colors.onSurfaceVariant,
                                        )
                                    }
                                } else {
                                    items(state.errorLog) { e ->
                                        val c = if (e.count > 1) " ×${e.count}" else ""
                                        Text(
                                            text = "${e.time}$c · ${e.text}",
                                            style = MaterialTheme.typography.labelMedium,
                                            color = colors.error,
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    if (pairDialog) {
        AlertDialog(
            onDismissRequest = { pairDialog = false },
            title = { Text(text = stringResource(R.string.settings_pair_title)) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = pairAddress,
                        onValueChange = { pairAddress = it },
                        modifier = Modifier.fillMaxWidth(),
                        singleLine = true,
                        label = { Text(text = stringResource(R.string.settings_pair_address)) },
                        shape = RoundedCornerShape(16.dp),
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri),
                    )
                    OutlinedTextField(
                        value = pairCode,
                        onValueChange = { pairCode = it },
                        modifier = Modifier.fillMaxWidth(),
                        singleLine = true,
                        label = { Text(text = stringResource(R.string.settings_pair_code)) },
                        shape = RoundedCornerShape(16.dp),
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
                    )
                }
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        viewModel.pair(pairAddress.trim(), pairCode.trim())
                        pairDialog = false
                    },
                    modifier = Modifier.heightIn(min = 48.dp),
                ) {
                    Text(text = stringResource(R.string.settings_pair_action))
                }
            },
            dismissButton = {
                TextButton(
                    onClick = { pairDialog = false },
                    modifier = Modifier.heightIn(min = 48.dp),
                ) {
                    Text(text = stringResource(R.string.common_cancel))
                }
            },
        )
    }
}
