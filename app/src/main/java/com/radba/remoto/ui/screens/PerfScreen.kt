package com.radba.remoto.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.radba.remoto.MainViewModel
import com.radba.remoto.R
import com.radba.remoto.data.ConnectionState
import com.radba.remoto.data.ProcessInfo
import com.radba.remoto.ui.components.FitText
import com.radba.remoto.ui.components.MetricGraph
import com.radba.remoto.ui.components.RadbaButton
import com.radba.remoto.ui.components.RadbaButtonStyle
import com.radba.remoto.ui.components.RadbaCard
import com.radba.remoto.ui.components.RadbaSheet
import com.radba.remoto.ui.components.SectionHeader
import com.radba.remoto.ui.components.StatusChip
import com.radba.remoto.ui.components.StatusKind
import com.radba.remoto.ui.theme.LocalRadbaExtra
import com.radba.remoto.util.human
import java.util.Locale
import kotlin.math.roundToInt

@Composable
private fun usageColor(value: Float?, warnAt: Float, badAt: Float): Color {
    val colors = MaterialTheme.colorScheme
    val extra = LocalRadbaExtra.current
    return when {
        value == null -> colors.onSurfaceVariant
        value >= badAt -> colors.error
        value >= warnAt -> extra.warning
        else -> extra.success
    }
}

private fun pctText(value: Float?): String = if (value == null) "--%" else "${value.roundToInt()}%"

@OptIn(ExperimentalLayoutApi::class, ExperimentalMaterial3Api::class)
@Composable
fun PerfScreen(viewModel: MainViewModel, state: MainViewModel.UiState) {
    var processesSheet by remember { mutableStateOf(false) }
    var sortCpu by rememberSaveable { mutableStateOf(true) }
    var pendingKill by remember { mutableStateOf<ProcessInfo?>(null) }

    LaunchedEffect(Unit) {
        viewModel.refreshPerf()
        viewModel.refreshSettings()
    }

    val perf = state.perf
    val offline = state.connection == ConnectionState.DISCONNECTED
    val device = state.deviceInfo
    val colors = MaterialTheme.colorScheme

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(12.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item {
            RadbaCard(modifier = Modifier.fillMaxWidth()) {
                Text(
                    text = stringResource(R.string.perf_monitoring),
                    style = MaterialTheme.typography.titleLarge,
                )
                if (offline) {
                    StatusChip(
                        text = stringResource(R.string.perf_disconnected),
                        kind = StatusKind.Disconnected,
                        modifier = Modifier.padding(top = 8.dp),
                    )
                    Text(
                        text = stringResource(R.string.perf_disconnected_hint),
                        style = MaterialTheme.typography.bodySmall,
                        color = colors.onSurfaceVariant,
                        modifier = Modifier.padding(top = 6.dp),
                    )
                }
                FlowRow(
                    modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    RadbaButton(
                        text = stringResource(R.string.perf_view_processes),
                        onClick = {
                            viewModel.refreshProcesses()
                            processesSheet = true
                        },
                        modifier = Modifier.widthIn(min = 112.dp),
                        style = RadbaButtonStyle.Tonal,
                    )
                    RadbaButton(
                        text = stringResource(R.string.perf_wake_screen),
                        onClick = { viewModel.wakeScreen() },
                        modifier = Modifier.widthIn(min = 112.dp),
                        style = RadbaButtonStyle.Filled,
                    )
                    RadbaButton(
                        text = stringResource(R.string.perf_update),
                        onClick = {
                            viewModel.refreshPerf()
                            viewModel.refreshSettings()
                        },
                        modifier = Modifier.widthIn(min = 112.dp),
                        style = RadbaButtonStyle.Tonal,
                    )
                }
            }
        }

        item {
            val cpuPct = perf?.cpuPct
            val cpuColor = usageColor(cpuPct, 60f, 85f)
            val cpuDetail = if (perf != null) {
                val freq = perf.freqMhz?.let { "$it MHz" } ?: "—"
                val temp = perf.tempC?.let { String.format(Locale.US, "%.1f°C", it) } ?: "—"
                if (perf.load.isBlank()) {
                    stringResource(R.string.perf_cpu_meta_noload, freq, temp)
                } else {
                    stringResource(R.string.perf_cpu_meta, freq, temp, perf.load)
                }
            } else {
                null
            }
            RadbaCard(modifier = Modifier.fillMaxWidth()) {
                Text(
                    text = stringResource(R.string.perf_cpu_title),
                    style = MaterialTheme.typography.titleMedium,
                )
                Text(
                    text = pctText(cpuPct),
                    style = MaterialTheme.typography.displaySmall,
                    color = cpuColor,
                    modifier = Modifier.padding(top = 6.dp),
                )
                Text(
                    text = cpuDetail ?: stringResource(R.string.perf_waiting_data),
                    style = MaterialTheme.typography.bodyMedium,
                    color = colors.onSurfaceVariant,
                )
                MetricGraph(
                    value = cpuPct,
                    history = state.cpuHistory,
                    accent = cpuColor,
                    modifier = Modifier.padding(top = 10.dp),
                )
            }
        }

        item {
            val ramPct = perf?.ramPct
            val ramColor = usageColor(ramPct, 70f, 88f)
            val ramDetail = if (perf != null) {
                val usedLine = stringResource(R.string.perf_ram_used, human(perf.ramUsed), human(perf.ramTotal))
                val availLine = stringResource(
                    R.string.perf_ram_avail,
                    human(perf.ramAvail),
                    human(perf.swapUsed),
                    human(perf.swapTotal),
                )
                "$usedLine\n$availLine"
            } else {
                null
            }
            RadbaCard(modifier = Modifier.fillMaxWidth()) {
                Text(
                    text = stringResource(R.string.perf_ram_title),
                    style = MaterialTheme.typography.titleMedium,
                )
                Text(
                    text = pctText(ramPct),
                    style = MaterialTheme.typography.displaySmall,
                    color = ramColor,
                    modifier = Modifier.padding(top = 6.dp),
                )
                Text(
                    text = ramDetail ?: stringResource(R.string.perf_waiting_data),
                    style = MaterialTheme.typography.bodyMedium,
                    color = colors.onSurfaceVariant,
                )
                MetricGraph(
                    value = ramPct,
                    history = state.ramHistory,
                    accent = ramColor,
                    modifier = Modifier.padding(top = 10.dp),
                )
                RadbaButton(
                    text = stringResource(R.string.perf_clean_memory),
                    onClick = { viewModel.cleanupMemory() },
                    style = RadbaButtonStyle.Outlined,
                    modifier = Modifier.padding(top = 10.dp),
                )
            }
        }

        item {
            val storage = perf?.storage
            val storagePct = storage?.pct
            val storageColor = usageColor(storagePct, 75f, 90f)
            val storageDetail = if (storage != null) {
                val usedLine = stringResource(R.string.perf_storage_used, human(storage.used), human(storage.total))
                val freeLine = stringResource(R.string.perf_storage_free, human(storage.avail))
                "$usedLine\n$freeLine"
            } else {
                null
            }
            RadbaCard(modifier = Modifier.fillMaxWidth()) {
                Text(
                    text = stringResource(R.string.perf_storage_title),
                    style = MaterialTheme.typography.titleMedium,
                )
                Text(
                    text = pctText(storagePct),
                    style = MaterialTheme.typography.displaySmall,
                    color = storageColor,
                    modifier = Modifier.padding(top = 6.dp),
                )
                Text(
                    text = storageDetail ?: stringResource(R.string.perf_waiting_data),
                    style = MaterialTheme.typography.bodyMedium,
                    color = colors.onSurfaceVariant,
                )
                MetricGraph(
                    value = storagePct,
                    history = emptyList(),
                    accent = storageColor,
                    modifier = Modifier.padding(top = 10.dp),
                )
            }
        }

        item {
            RadbaCard(modifier = Modifier.fillMaxWidth()) {
                SectionHeader(title = stringResource(R.string.perf_about))
                val hours = device.uptimeSeconds / 3600
                val minutes = (device.uptimeSeconds % 3600) / 60
                val uptime = "${hours}h ${minutes.toString().padStart(2, '0')}m"
                val root = state.rootStatus
                val rootLine = when (root.available) {
                    null -> stringResource(R.string.perf_root_checking)
                    true -> stringResource(R.string.perf_root_active, root.detail)
                    false -> stringResource(R.string.perf_root_line, root.detail)
                }
                val lines = listOf(
                    stringResource(R.string.perf_about_name, device.name, device.device),
                    stringResource(R.string.perf_about_model, device.model),
                    stringResource(R.string.perf_about_brand, device.manuf, device.brand),
                    stringResource(R.string.perf_about_android, device.android, device.sdk),
                    stringResource(R.string.perf_about_build, device.build),
                    stringResource(R.string.perf_about_cpu, device.abi, device.cores),
                    stringResource(R.string.perf_about_resolution, device.wmSize),
                    stringResource(R.string.perf_about_kernel, device.kernel),
                    stringResource(R.string.perf_about_uptime, uptime),
                    stringResource(R.string.perf_about_adb, state.prefs.host),
                    rootLine,
                )
                Column(modifier = Modifier.fillMaxWidth()) {
                    SelectionContainer {
                        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            for (line in lines) {
                                Text(
                                    text = line,
                                    style = MaterialTheme.typography.bodyMedium,
                                )
                            }
                        }
                    }
                }
            }
        }
    }

    if (processesSheet) {
        RadbaSheet(
            title = stringResource(R.string.perf_processes),
            subtitle = stringResource(R.string.perf_processes_count, state.processes.size),
            onDismiss = { processesSheet = false },
        ) {
            val processes = state.processes
            if (processes.isEmpty()) {
                Text(
                    text = stringResource(R.string.perf_processes_empty),
                    style = MaterialTheme.typography.bodyMedium,
                    modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp),
                )
            } else {
                SingleChoiceSegmentedButtonRow(
                    modifier = Modifier.fillMaxWidth().padding(bottom = 8.dp),
                ) {
                    SegmentedButton(
                        shape = SegmentedButtonDefaults.itemShape(index = 0, count = 2),
                        selected = sortCpu,
                        onClick = { sortCpu = true },
                        icon = {},
                    ) {
                        FitText(text = stringResource(R.string.perf_sort_cpu))
                    }
                    SegmentedButton(
                        shape = SegmentedButtonDefaults.itemShape(index = 1, count = 2),
                        selected = !sortCpu,
                        onClick = { sortCpu = false },
                        icon = {},
                    ) {
                        FitText(text = stringResource(R.string.perf_sort_ram))
                    }
                }
                val ordenados = (
                    if (sortCpu) {
                        processes.sortedByDescending { it.cpuPct }
                    } else {
                        processes.sortedByDescending { it.memKb }
                    }
                    ).take(80)
                LazyColumn(modifier = Modifier.fillMaxWidth().heightIn(max = 380.dp)) {
                    items(ordenados, key = { it.pid }) { p ->
                        Row(
                            modifier = Modifier.fillMaxWidth().padding(vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                FitText(
                                    text = p.name,
                                    style = MaterialTheme.typography.bodyLarge,
                                )
                                Text(
                                    text = stringResource(
                                        R.string.perf_process_meta,
                                        p.pid,
                                        String.format(Locale.US, "%.1f", p.cpuPct),
                                        human(p.memKb * 1024L),
                                    ),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                            IconButton(
                                onClick = { pendingKill = p },
                                modifier = Modifier.size(48.dp),
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.Delete,
                                    contentDescription = stringResource(R.string.perf_kill_process),
                                )
                            }
                        }
                    }
                }
            }
        }
    }

    pendingKill?.let { target ->
        AlertDialog(
            onDismissRequest = { pendingKill = null },
            title = { Text(stringResource(R.string.perf_kill_process)) },
            text = { Text(stringResource(R.string.perf_kill_confirm, target.name, target.pid)) },
            confirmButton = {
                TextButton(
                    onClick = {
                        viewModel.killProcess(target.pid)
                        pendingKill = null
                    },
                ) {
                    Text(stringResource(R.string.perf_kill_process))
                }
            },
            dismissButton = {
                TextButton(onClick = { pendingKill = null }) {
                    Text(stringResource(R.string.common_cancel))
                }
            },
        )
    }
}
