package com.radba.remoto.ui.screens

import android.graphics.Bitmap
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.filled.List
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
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
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.radba.remoto.MainViewModel
import com.radba.remoto.R
import com.radba.remoto.data.AppInfo
import com.radba.remoto.ui.components.EmptyState
import com.radba.remoto.ui.components.FitText
import com.radba.remoto.ui.components.RadbaButton
import com.radba.remoto.ui.components.RadbaButtonStyle
import com.radba.remoto.ui.components.RadbaCard
import com.radba.remoto.ui.components.RadbaSheet
import com.radba.remoto.ui.components.SectionHeader
import com.radba.remoto.ui.components.StatusChip
import com.radba.remoto.ui.components.StatusKind
import com.radba.remoto.ui.theme.LocalRadbaExtra
import com.radba.remoto.util.palette
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically

private data class ConfirmOp(val app: AppInfo, val uninstall: Boolean)

@Composable
fun AppsScreen(viewModel: MainViewModel, state: MainViewModel.UiState) {
    val query = state.appsQuery.trim().lowercase()
    val openCount = state.apps.count { it.running }
    val favoriteCount = state.apps.count { it.packageName in state.favorites }
    val visible = remember(state.apps, state.appsQuery, state.favorites, state.recentApps) {
        state.apps
            .filter { app ->
                query.isEmpty() || query in app.title.lowercase() || query in app.packageName.lowercase()
            }
            .sortedWith(
                compareBy<AppInfo>(
                    { !(it.running || it.packageName in state.favorites) },
                    { !(it.running && it.packageName in state.favorites) },
                    { !it.running },
                    { state.favorites.indexOf(it.packageName).takeIf { idx -> idx >= 0 } ?: Int.MAX_VALUE },
                    { recentIndex(state.recentApps, it.packageName) },
                    { it.title.lowercase() },
                ),
            )
    }

    var sheetApp by remember { mutableStateOf<AppInfo?>(null) }
    var confirm by remember { mutableStateOf<ConfirmOp?>(null) }

    LaunchedEffect(Unit) { viewModel.appsShown() }

    Column(modifier = Modifier.fillMaxSize().padding(horizontal = 12.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            OutlinedTextField(
                value = state.appsQuery,
                onValueChange = { viewModel.setAppsQuery(it) },
                modifier = Modifier.weight(1f),
                singleLine = true,
                placeholder = { Text(text = stringResource(R.string.apps_search_placeholder)) },
                leadingIcon = {
                    Icon(imageVector = Icons.Filled.Search, contentDescription = null)
                },
                shape = RoundedCornerShape(28.dp),
            )
            RadbaButton(
                text = stringResource(R.string.apps_update),
                onClick = { viewModel.loadApps(forceIcons = true) },
                style = RadbaButtonStyle.Tonal,
            )
        }

        SectionHeader(
            title = stringResource(R.string.apps_title),
            subtitle = stringResource(
                R.string.apps_count,
                visible.size,
                state.apps.size,
                openCount,
                favoriteCount,
            ),
        )

        if (visible.isEmpty()) {
            AnimatedVisibility(
                visible = true,
                modifier = Modifier.weight(1f),
                enter = fadeIn(tween(220)) + expandVertically(tween(220)),
                exit = fadeOut(tween(160)) + shrinkVertically(tween(160)),
            ) {
                if (!state.appsLoaded) {
                    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        CircularProgressIndicator()
                    }
                } else {
                    EmptyState(
                        icon = Icons.AutoMirrored.Filled.List,
                        title = stringResource(R.string.apps_empty_title),
                        message = stringResource(R.string.apps_empty_message),
                    )
                }
            }
        } else {
            LazyColumn(
                modifier = Modifier.weight(1f),
                contentPadding = PaddingValues(vertical = 4.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                items(visible, key = { it.packageName }) { app ->
                    AppRow(
                        app = app,
                        favorite = app.packageName in state.favorites,
                        onClick = { sheetApp = app },
                    )
                }
            }
        }
    }

    sheetApp?.let { app ->
        val favorite = app.packageName in state.favorites
        RadbaSheet(
            title = app.title,
            subtitle = app.packageName,
            onDismiss = { sheetApp = null },
        ) {
            RadbaButton(
                text = stringResource(R.string.apps_open),
                onClick = {
                    viewModel.launchApp(app)
                    sheetApp = null
                },
                modifier = Modifier.fillMaxWidth().padding(bottom = 8.dp),
                style = RadbaButtonStyle.Filled,
            )
            RadbaButton(
                text = if (favorite) {
                    stringResource(R.string.apps_favorite_remove)
                } else {
                    stringResource(R.string.apps_favorite_add)
                },
                onClick = {
                    viewModel.toggleFavorite(app.packageName)
                    sheetApp = null
                },
                modifier = Modifier.fillMaxWidth().padding(bottom = 8.dp),
                style = RadbaButtonStyle.Tonal,
            )
            if (favorite) {
                val favIndex = state.favorites.indexOf(app.packageName)
                Row(
                    modifier = Modifier.fillMaxWidth().padding(bottom = 8.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    RadbaButton(
                        text = stringResource(R.string.apps_move_up),
                        onClick = { viewModel.moveFavorite(app.packageName, -1) },
                        enabled = favIndex > 0,
                        modifier = Modifier.weight(1f),
                        style = RadbaButtonStyle.Tonal,
                    )
                    RadbaButton(
                        text = stringResource(R.string.apps_move_down),
                        onClick = { viewModel.moveFavorite(app.packageName, 1) },
                        enabled = favIndex >= 0 && favIndex < state.favorites.lastIndex,
                        modifier = Modifier.weight(1f),
                        style = RadbaButtonStyle.Tonal,
                    )
                }
            }
            RadbaButton(
                text = stringResource(R.string.apps_force_stop),
                onClick = {
                    confirm = ConfirmOp(app, false)
                    sheetApp = null
                },
                modifier = Modifier.fillMaxWidth().padding(bottom = 8.dp),
                style = RadbaButtonStyle.Outlined,
            )
            RadbaButton(
                text = stringResource(R.string.apps_uninstall),
                onClick = {
                    confirm = ConfirmOp(app, true)
                    sheetApp = null
                },
                modifier = Modifier.fillMaxWidth(),
                style = RadbaButtonStyle.Danger,
            )
        }
    }

    confirm?.let { op ->
        AlertDialog(
            onDismissRequest = { confirm = null },
            title = {
                Text(
                    text = if (op.uninstall) {
                        stringResource(R.string.apps_uninstall_title)
                    } else {
                        stringResource(R.string.apps_force_stop_title)
                    },
                    color = MaterialTheme.colorScheme.onSurface,
                )
            },
            text = {
                Text(
                    text = if (op.uninstall) {
                        stringResource(R.string.apps_uninstall_message, op.app.packageName)
                    } else {
                        stringResource(R.string.apps_force_stop_message, op.app.packageName)
                    },
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        if (op.uninstall) viewModel.uninstallApp(op.app.packageName)
                        else viewModel.forceStopApp(op.app.packageName)
                        confirm = null
                    },
                    modifier = Modifier.heightIn(min = 48.dp),
                ) {
                    Text(
                        text = if (op.uninstall) {
                            stringResource(R.string.apps_uninstall)
                        } else {
                            stringResource(R.string.apps_force_stop)
                        },
                        color = if (op.uninstall) {
                            MaterialTheme.colorScheme.error
                        } else {
                            LocalRadbaExtra.current.warning
                        },
                    )
                }
            },
            dismissButton = {
                TextButton(
                    onClick = { confirm = null },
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
fun AppIcon(title: String, packageName: String, icon: Bitmap?, size: Dp = 42.dp) {
    val shape = RoundedCornerShape(size * 0.28f)
    Box(
        modifier = Modifier
            .size(size)
            .clip(shape)
            .background(Color(palette(packageName))),
        contentAlignment = Alignment.Center,
    ) {
        if (icon != null) {
            val bitmap = remember(icon) { icon.asImageBitmap() }
            Image(
                bitmap = bitmap,
                contentDescription = stringResource(R.string.apps_icon_desc, title),
                contentScale = ContentScale.Fit,
                modifier = Modifier.fillMaxSize().clip(shape),
            )
        } else {
            Text(
                text = title.take(1).uppercase(),
                color = MaterialTheme.colorScheme.onPrimary,
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
            )
        }
    }
}

private fun recentIndex(recent: List<String>, pkg: String): Int {
    val index = recent.indexOf(pkg)
    return if (index >= 0) index else Int.MAX_VALUE
}

@Composable
private fun AppRow(app: AppInfo, favorite: Boolean, onClick: () -> Unit) {
    val stripeColor = when {
        app.running -> LocalRadbaExtra.current.success
        favorite -> LocalRadbaExtra.current.warning
        else -> null
    }
    RadbaCard(
        onClick = onClick,
        corner = 16.dp,
        contentPadding = PaddingValues(0.dp),
    ) {
        if (stripeColor != null) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(3.dp)
                    .background(stripeColor),
            )
        }
        Row(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            AppIcon(app.title, app.packageName, app.icon, 42.dp)
            Column(modifier = Modifier.weight(1f).padding(horizontal = 12.dp)) {
                FitText(
                    text = app.title,
                    color = MaterialTheme.colorScheme.onSurface,
                    style = MaterialTheme.typography.bodyLarge,
                )
                FitText(
                    text = app.packageName,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    style = MaterialTheme.typography.bodySmall,
                )
                if (app.running || favorite) {
                    Row(
                        modifier = Modifier.padding(top = 4.dp),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        if (app.running) {
                            StatusChip(text = stringResource(R.string.apps_badge_open), kind = StatusKind.Ok)
                        }
                        if (favorite) {
                            StatusChip(text = stringResource(R.string.apps_badge_favorite), kind = StatusKind.Warning)
                        }
                    }
                }
            }
            Icon(
                imageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}
