package com.radba.remoto.ui.screens

import android.view.KeyEvent
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.input.key.isCtrlPressed
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.radba.remoto.MainViewModel
import com.radba.remoto.R
import com.radba.remoto.data.ConnectionState
import com.radba.remoto.data.TerminalKind
import com.radba.remoto.data.TerminalLine
import com.radba.remoto.ui.theme.LocalRadbaExtra

private val Mono = FontFamily.Monospace

/**
 * Console style terminal: the command is typed directly on the prompt line, the
 * output scrolls above it and native text selection handles copying.
 */
@Composable
fun TerminalScreen(viewModel: MainViewModel, state: MainViewModel.UiState) {
    val connected = state.connection == ConnectionState.CONNECTED
    val listState = rememberLazyListState()
    val extra = LocalRadbaExtra.current
    val colors = MaterialTheme.colorScheme
    val promptColor = if (connected) extra.success else colors.error
    val prompt = if (connected) {
        "adb@${state.prefs.host}:~\$ "
    } else {
        "adb@offline:~\$ "
    }

    LaunchedEffect(state.terminalLines.size) {
        // Follow the tail of the output, but only when the user is already at
        // the bottom: otherwise don't yank them back from history they scrolled to.
        if (state.terminalLines.isNotEmpty() &&
            listState.firstVisibleItemIndex + listState.layoutInfo.visibleItemsInfo.size >= state.terminalLines.size - 1
        ) {
            listState.scrollToItem(state.terminalLines.lastIndex)
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(colors.background)
            .imePadding()
            .padding(horizontal = 12.dp, vertical = 8.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(bottom = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = if (connected) {
                    stringResource(R.string.terminal_host_connected, state.prefs.host)
                } else {
                    stringResource(R.string.terminal_host_offline)
                },
                color = colors.onSurfaceVariant,
                fontFamily = Mono,
                style = MaterialTheme.typography.labelSmall,
                modifier = Modifier.weight(1f),
            )
            Text(
                text = if (state.terminalBusy) {
                    stringResource(R.string.terminal_running)
                } else {
                    stringResource(R.string.terminal_ready)
                },
                color = if (state.terminalBusy) extra.warning else colors.onSurfaceVariant,
                fontFamily = Mono,
                style = MaterialTheme.typography.labelSmall,
            )
            IconButton(
                onClick = { viewModel.clearTerminal() },
                modifier = Modifier.size(48.dp),
            ) {
                Icon(
                    imageVector = Icons.Filled.Delete,
                    contentDescription = stringResource(R.string.terminal_clear_desc),
                )
            }
        }

        SelectionContainer {
            LazyColumn(
                state = listState,
                modifier = Modifier.weight(1f).fillMaxWidth(),
            ) {
                items(state.terminalLines) { line ->
                    TerminalLineView(line)
                }
            }
        }

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = prompt,
                color = promptColor,
                fontFamily = Mono,
                style = MaterialTheme.typography.bodyLarge,
            )
            BasicTextField(
                value = state.terminalDraft,
                onValueChange = { viewModel.setTerminalDraft(it) },
                singleLine = true,
                textStyle = TextStyle(
                    color = colors.onSurface,
                    fontFamily = Mono,
                    fontSize = 13.sp,
                ),
                cursorBrush = SolidColor(extra.success),
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Send),
                keyboardActions = KeyboardActions(
                    onSend = { viewModel.runTerminal(state.terminalDraft) },
                ),
                modifier = Modifier
                    .weight(1f)
                    .padding(vertical = 14.dp)
                    .onKeyEvent { event ->
                        if (event.nativeKeyEvent.keyCode == KeyEvent.KEYCODE_C && event.isCtrlPressed) {
                            viewModel.cancelTerminal()
                            return@onKeyEvent true
                        }
                        when (event.nativeKeyEvent.keyCode) {
                            KeyEvent.KEYCODE_ENTER, KeyEvent.KEYCODE_NUMPAD_ENTER -> {
                                viewModel.runTerminal(state.terminalDraft)
                                true
                            }
                            KeyEvent.KEYCODE_DPAD_UP -> {
                                viewModel.terminalHistoryUp()
                                true
                            }
                            KeyEvent.KEYCODE_DPAD_DOWN -> {
                                viewModel.terminalHistoryDown()
                                true
                            }
                            else -> false
                        }
                    },
            )
        }
    }
}

@Composable
private fun TerminalLineView(line: TerminalLine) {
    val extra = LocalRadbaExtra.current
    val colors = MaterialTheme.colorScheme
    val (prefix, color) = when (line.kind) {
        TerminalKind.COMMAND -> "$ " to extra.success
        TerminalKind.ERROR -> "! " to colors.error
        TerminalKind.OK -> "✓ " to extra.success
        TerminalKind.SUB -> "^C " to extra.warning
        TerminalKind.OUTPUT -> "" to colors.onSurface
    }
    Text(
        text = prefix + line.text,
        color = color,
        style = TextStyle(fontFamily = Mono, fontSize = 13.sp, lineHeight = 20.sp),
    )
}
