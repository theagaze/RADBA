package com.radba.remoto.ui.screens

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.filled.List
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import com.radba.remoto.MainViewModel
import com.radba.remoto.R
import com.radba.remoto.data.FileEntry
import com.radba.remoto.ui.components.EmptyState
import com.radba.remoto.ui.components.FitText
import com.radba.remoto.ui.components.RadbaButton
import com.radba.remoto.ui.components.RadbaButtonStyle
import com.radba.remoto.ui.components.RadbaCard
import com.radba.remoto.ui.components.RadbaSheet
import com.radba.remoto.util.human
import com.radba.remoto.util.palette
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically

private enum class TextOpKind { RENAME, COPY, MOVE }

private data class TextOp(val kind: TextOpKind, val entry: FileEntry)

@Composable
fun FilesScreen(viewModel: MainViewModel, state: MainViewModel.UiState) {
    val uploadLauncher = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri ->
        if (uri != null) viewModel.uploadFile(uri)
    }
    val apkLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) viewModel.installApk(uri)
    }
    var downloadTarget by remember { mutableStateOf<FileEntry?>(null) }
    val downloadLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("*/*"),
    ) { uri ->
        if (uri != null) downloadTarget?.let { viewModel.downloadFile(it, uri) }
        downloadTarget = null
    }

    var pathDraft by remember { mutableStateOf(state.filesPath) }
    LaunchedEffect(state.filesPath) { pathDraft = state.filesPath }

    var sheetEntry by remember { mutableStateOf<FileEntry?>(null) }
    var deleteTarget by remember { mutableStateOf<FileEntry?>(null) }
    var newFolderDialog by remember { mutableStateOf(false) }
    var textOp by remember { mutableStateOf<TextOp?>(null) }
    var textDraft by remember { mutableStateOf("") }

    Column(modifier = Modifier.fillMaxSize().padding(horizontal = 12.dp)) {
        OutlinedTextField(
            value = pathDraft,
            onValueChange = { pathDraft = it },
            modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp),
            singleLine = true,
            textStyle = MaterialTheme.typography.bodyMedium,
            shape = RoundedCornerShape(28.dp),
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Go),
            keyboardActions = KeyboardActions(
                onGo = { viewModel.setFilesPath(pathDraft) },
            ),
        )
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            RadbaButton(
                text = stringResource(R.string.files_go),
                onClick = { viewModel.setFilesPath(pathDraft) },
                modifier = Modifier.weight(1f),
                style = RadbaButtonStyle.Tonal,
            )
            RadbaButton(
                text = stringResource(R.string.files_up),
                onClick = { viewModel.filesParent() },
                modifier = Modifier.weight(1f),
                style = RadbaButtonStyle.Outlined,
            )
            RadbaButton(
                text = stringResource(R.string.files_update),
                onClick = { viewModel.reloadFiles() },
                modifier = Modifier.weight(1f),
                style = RadbaButtonStyle.Outlined,
            )
        }

        Text(
            text = state.filesPath,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            style = MaterialTheme.typography.bodySmall,
            modifier = Modifier.padding(vertical = 6.dp),
        )

        state.transfer?.let { transfer ->
            RadbaCard(
                modifier = Modifier.fillMaxWidth().padding(bottom = 8.dp),
                corner = 16.dp,
                contentPadding = PaddingValues(10.dp),
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        FitText(
                            text = transfer.label,
                            style = MaterialTheme.typography.bodyMedium,
                        )
                        if (transfer.fraction >= 0f) {
                            LinearProgressIndicator(
                                progress = { transfer.fraction },
                                modifier = Modifier.fillMaxWidth().padding(top = 6.dp),
                            )
                        } else {
                            LinearProgressIndicator(
                                modifier = Modifier.fillMaxWidth().padding(top = 6.dp),
                            )
                        }
                    }
                    TextButton(
                        onClick = { viewModel.cancelTransfer() },
                        modifier = Modifier.heightIn(min = 48.dp),
                    ) {
                        Text(text = stringResource(R.string.transfer_cancel))
                    }
                }
            }
        }

        if (state.files.isEmpty()) {
            AnimatedVisibility(
                visible = true,
                modifier = Modifier.weight(1f),
                enter = fadeIn(tween(220)) + expandVertically(tween(220)),
                exit = fadeOut(tween(160)) + shrinkVertically(tween(160)),
            ) {
                if (!state.filesLoaded) {
                    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        CircularProgressIndicator()
                    }
                } else {
                    EmptyState(
                        icon = Icons.AutoMirrored.Filled.List,
                        title = stringResource(R.string.files_empty_title),
                        message = state.filesPath,
                    )
                }
            }
        } else {
            LazyColumn(
                modifier = Modifier.weight(1f),
                contentPadding = PaddingValues(vertical = 4.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                items(state.files, key = { it.path }) { entry ->
                    FileRow(entry) {
                        if (entry.isDir) viewModel.setFilesPath(entry.path) else sheetEntry = entry
                    }
                }
            }
        }

        Row(
            modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            RadbaButton(
                text = stringResource(R.string.files_send),
                onClick = { uploadLauncher.launch("*/*") },
                modifier = Modifier.weight(1f),
                style = RadbaButtonStyle.Filled,
            )
            RadbaButton(
                text = stringResource(R.string.files_new_folder),
                onClick = {
                    textDraft = ""
                    newFolderDialog = true
                },
                modifier = Modifier.weight(1f),
                style = RadbaButtonStyle.Tonal,
            )
            RadbaButton(
                text = stringResource(R.string.files_install_apk),
                onClick = {
                    apkLauncher.launch(arrayOf("application/vnd.android.package-archive"))
                },
                modifier = Modifier.weight(1f),
                style = RadbaButtonStyle.Outlined,
            )
        }
    }

    sheetEntry?.let { entry ->
        RadbaSheet(
            title = entry.name,
            subtitle = if (entry.isDir) stringResource(R.string.files_folder) else human(entry.size),
            onDismiss = { sheetEntry = null },
        ) {
            RadbaButton(
                text = stringResource(R.string.files_download_to_phone),
                onClick = {
                    downloadTarget = entry
                    runCatching { downloadLauncher.launch(entry.name) }
                    sheetEntry = null
                },
                modifier = Modifier.fillMaxWidth().padding(bottom = 8.dp),
                style = RadbaButtonStyle.Filled,
            )
            RadbaButton(
                text = stringResource(R.string.files_rename),
                onClick = {
                    textDraft = entry.name
                    textOp = TextOp(TextOpKind.RENAME, entry)
                    sheetEntry = null
                },
                modifier = Modifier.fillMaxWidth().padding(bottom = 8.dp),
                style = RadbaButtonStyle.Tonal,
            )
            RadbaButton(
                text = stringResource(R.string.files_copy_to),
                onClick = {
                    textDraft = state.filesPath
                    textOp = TextOp(TextOpKind.COPY, entry)
                    sheetEntry = null
                },
                modifier = Modifier.fillMaxWidth().padding(bottom = 8.dp),
                style = RadbaButtonStyle.Tonal,
            )
            RadbaButton(
                text = stringResource(R.string.files_move_to),
                onClick = {
                    textDraft = state.filesPath
                    textOp = TextOp(TextOpKind.MOVE, entry)
                    sheetEntry = null
                },
                modifier = Modifier.fillMaxWidth().padding(bottom = 8.dp),
                style = RadbaButtonStyle.Tonal,
            )
            RadbaButton(
                text = stringResource(R.string.files_delete),
                onClick = {
                    deleteTarget = entry
                    sheetEntry = null
                },
                modifier = Modifier.fillMaxWidth(),
                style = RadbaButtonStyle.Danger,
            )
        }
    }

    deleteTarget?.let { entry ->
        AlertDialog(
            onDismissRequest = { deleteTarget = null },
            title = {
                Text(
                    text = stringResource(R.string.files_delete),
                    color = MaterialTheme.colorScheme.onSurface,
                )
            },
            text = {
                Text(
                    text = stringResource(R.string.files_delete_message, entry.name),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        viewModel.deleteFile(entry)
                        deleteTarget = null
                    },
                    modifier = Modifier.heightIn(min = 48.dp),
                ) {
                    Text(
                        text = stringResource(R.string.files_delete),
                        color = MaterialTheme.colorScheme.error,
                    )
                }
            },
            dismissButton = {
                TextButton(
                    onClick = { deleteTarget = null },
                    modifier = Modifier.heightIn(min = 48.dp),
                ) {
                    Text(
                        text = stringResource(R.string.common_cancel),
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            },
        )
    }

    if (newFolderDialog) {
        AlertDialog(
            onDismissRequest = { newFolderDialog = false },
            title = {
                Text(
                    text = stringResource(R.string.files_new_folder),
                    color = MaterialTheme.colorScheme.onSurface,
                )
            },
            text = {
                OutlinedTextField(
                    value = textDraft,
                    onValueChange = { textDraft = it },
                    modifier = Modifier.fillMaxWidth(),
                    singleLine = true,
                    label = { Text(text = stringResource(R.string.files_name_label)) },
                    shape = RoundedCornerShape(16.dp),
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        viewModel.newFolder(textDraft.trim())
                        newFolderDialog = false
                    },
                    modifier = Modifier.heightIn(min = 48.dp),
                ) {
                    Text(
                        text = stringResource(R.string.files_create),
                        color = MaterialTheme.colorScheme.primary,
                    )
                }
            },
            dismissButton = {
                TextButton(
                    onClick = { newFolderDialog = false },
                    modifier = Modifier.heightIn(min = 48.dp),
                ) {
                    Text(
                        text = stringResource(R.string.common_cancel),
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            },
        )
    }

    textOp?.let { op ->
        val title = when (op.kind) {
            TextOpKind.RENAME -> stringResource(R.string.files_rename)
            TextOpKind.COPY -> stringResource(R.string.files_copy_to)
            TextOpKind.MOVE -> stringResource(R.string.files_move_to)
        }
        val fieldLabel = if (op.kind == TextOpKind.RENAME) {
            stringResource(R.string.files_new_name_label)
        } else {
            stringResource(R.string.files_dest_folder_label)
        }
        AlertDialog(
            onDismissRequest = { textOp = null },
            title = {
                Text(
                    text = title,
                    color = MaterialTheme.colorScheme.onSurface,
                )
            },
            text = {
                OutlinedTextField(
                    value = textDraft,
                    onValueChange = { textDraft = it },
                    modifier = Modifier.fillMaxWidth(),
                    singleLine = true,
                    label = { Text(text = fieldLabel) },
                    shape = RoundedCornerShape(16.dp),
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        when (op.kind) {
                            TextOpKind.RENAME -> viewModel.renameFile(op.entry, textDraft.trim())
                            TextOpKind.COPY -> viewModel.copyFile(op.entry, textDraft.trim())
                            TextOpKind.MOVE -> viewModel.moveFile(op.entry, textDraft.trim())
                        }
                        textOp = null
                    },
                    modifier = Modifier.heightIn(min = 48.dp),
                ) {
                    Text(
                        text = stringResource(R.string.files_confirm),
                        color = MaterialTheme.colorScheme.primary,
                    )
                }
            },
            dismissButton = {
                TextButton(
                    onClick = { textOp = null },
                    modifier = Modifier.heightIn(min = 48.dp),
                ) {
                    Text(
                        text = stringResource(R.string.common_cancel),
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            },
        )
    }
}

@Composable
private fun FileRow(entry: FileEntry, onClick: () -> Unit) {
    val sub = if (entry.isDir) stringResource(R.string.files_folder) else human(entry.size)
    val fallback = stringResource(R.string.files_file_fallback)
    val letter = if ('.' in entry.name) {
        entry.name.substringAfterLast('.').take(3).uppercase().ifBlank { fallback }
    } else {
        fallback
    }
    RadbaCard(
        onClick = onClick,
        corner = 16.dp,
        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 10.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(
                modifier = Modifier
                    .size(40.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(
                        if (entry.isDir) {
                            MaterialTheme.colorScheme.secondaryContainer
                        } else {
                            Color(palette(entry.name))
                        },
                    ),
                contentAlignment = Alignment.Center,
            ) {
                if (entry.isDir) {
                    Icon(
                        painter = painterResource(R.drawable.ic_tab_files),
                        contentDescription = null,
                        modifier = Modifier.size(20.dp),
                        tint = MaterialTheme.colorScheme.onSecondaryContainer,
                    )
                } else {
                    Text(
                        text = letter,
                        color = MaterialTheme.colorScheme.onPrimary,
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.Bold,
                    )
                }
            }
            Column(modifier = Modifier.weight(1f).padding(horizontal = 12.dp)) {
                FitText(
                    text = entry.name,
                    color = MaterialTheme.colorScheme.onSurface,
                    style = MaterialTheme.typography.bodyLarge,
                )
                Text(
                    text = sub,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    style = MaterialTheme.typography.bodySmall,
                )
            }
            Icon(
                imageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}
