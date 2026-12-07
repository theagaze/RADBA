package com.radba.remoto.ui

import androidx.annotation.StringRes
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.radba.remoto.MainViewModel
import com.radba.remoto.R
import com.radba.remoto.data.ConnectionState
import com.radba.remoto.data.Tab
import com.radba.remoto.ui.components.RadbaSheet
import com.radba.remoto.ui.components.RadbaSnackbarHost
import com.radba.remoto.ui.components.StatusChip
import com.radba.remoto.ui.components.StatusKind
import com.radba.remoto.ui.screens.AppsScreen
import com.radba.remoto.ui.screens.FilesScreen
import com.radba.remoto.ui.screens.HomeScreen
import com.radba.remoto.ui.screens.PerfScreen
import com.radba.remoto.ui.screens.SettingsScreen
import com.radba.remoto.ui.screens.TerminalScreen

/** Ícone de item de navegação: vetor do núcleo ou drawable do projeto. */
private sealed interface NavIcon {
    data class Vector(val imageVector: ImageVector) : NavIcon
    data class DrawableRes(val resId: Int) : NavIcon
}

private data class PrimaryNavItem(
    val tab: Tab,
    @StringRes val labelRes: Int,
    val icon: NavIcon,
)

/** 4 destinos primários; "Mais" (5º) abre o sheet de overflow. */
private val PrimaryItems = listOf(
    PrimaryNavItem(Tab.HOME, R.string.nav_home, NavIcon.Vector(Icons.Filled.Home)),
    PrimaryNavItem(Tab.APPS, R.string.nav_apps, NavIcon.DrawableRes(R.drawable.ic_tab_apps)),
    PrimaryNavItem(Tab.FILES, R.string.nav_files, NavIcon.DrawableRes(R.drawable.ic_tab_files)),
    PrimaryNavItem(Tab.PERF, R.string.nav_perf, NavIcon.DrawableRes(R.drawable.ic_tab_perf)),
)

/**
 * Shell único do app.
 *
 * - [BoxWithConstraints]: `useRail` = maxWidth >= 600.dp && maxHeight >= 520.dp;
 *   `compact` = maxHeight < 520.dp.
 * - useRail == false: bottomBar [NavigationBar]; useRail == true: [NavigationRail] + conteúdo.
 *   Em paisagem de celular (altura < 520.dp) volta a NavigationBar; "Mais" sempre visível.
 * - Camadas: Home SEMPRE composta quando `tab==HOME || prefs.mirror`
 *   (mantém a superfície de vídeo/escutores vivos); tela não-Home desenhada
 *   POR CIMA num [Surface]. Nunca envolver HomeScreen em `if (tab == HOME)`.
 */
@Composable
fun MainScreen(viewModel: MainViewModel) {
    val state by viewModel.uiState.collectAsState()
    var maisOpen by remember { mutableStateOf(false) }

    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
        val useRail = maxWidth >= 600.dp && maxHeight >= 520.dp
        val compact = maxHeight < 520.dp
        val maisSelected = state.tab == Tab.SETTINGS || state.tab == Tab.TERMINAL

        Scaffold(
            containerColor = MaterialTheme.colorScheme.background,
            snackbarHost = { RadbaSnackbarHost(viewModel.toasts) },
            topBar = { Header(state) },
            bottomBar = {
                if (!useRail) {
                    BottomBar(
                        current = state.tab,
                        compact = compact,
                        maisSelected = maisSelected,
                        onSelectTab = { viewModel.selectTab(it) },
                        onOpenMais = { maisOpen = true },
                    )
                }
            },
        ) { padding ->
            if (useRail) {
                // useRail: sem bottomBar; rail + conteúdo.
                Row(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(padding),
                ) {
                    NavigationRail(containerColor = MaterialTheme.colorScheme.surfaceContainerLow) {
                        Column(
                            modifier = Modifier
                                .fillMaxHeight()
                                .verticalScroll(rememberScrollState()),
                            horizontalAlignment = Alignment.CenterHorizontally,
                        ) {
                            Spacer(Modifier.height(8.dp))
                            PrimaryItems.forEach { item ->
                                val selected = state.tab == item.tab
                                val itemLabel = stringResource(item.labelRes)
                                val itemShortLabel = if (item.tab == Tab.PERF) stringResource(R.string.nav_perf_short) else itemLabel
                                NavigationRailItem(
                                    selected = selected,
                                    onClick = { viewModel.selectTab(item.tab) },
                                    icon = { NavItemIcon(item.icon) },
                                    label = if (compact) null else ({ Text(itemShortLabel, style = MaterialTheme.typography.labelSmall, maxLines = 1, softWrap = false) }),
                                    modifier = if (compact) {
                                        Modifier.semantics { contentDescription = itemLabel }
                                    } else {
                                        Modifier
                                    },
                                )
                            }
                            val maisLabel = stringResource(R.string.nav_more)
                            NavigationRailItem(
                                selected = maisSelected,
                                onClick = { maisOpen = true },
                                icon = { Icon(Icons.Filled.MoreVert, contentDescription = null) },
                                label = if (compact) null else ({ Text(stringResource(R.string.nav_more)) }),
                                modifier = if (compact) {
                                    Modifier.semantics { contentDescription = maisLabel }
                                } else {
                                    Modifier
                                },
                            )
                        }
                    }
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxHeight(),
                    ) {
                        ContentLayers(viewModel = viewModel, state = state)
                    }
                }
            } else {
                // !useRail: conteúdo em tela cheia sob o padding do Scaffold.
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(padding),
                ) {
                    ContentLayers(viewModel = viewModel, state = state)
                }
            }
        }
    }

    if (maisOpen) {
        RadbaSheet(
            title = stringResource(R.string.nav_more),
            onDismiss = { maisOpen = false },
        ) {
            SheetNavItem(
                icon = NavIcon.Vector(Icons.Filled.Settings),
                label = stringResource(R.string.nav_settings),
                onClick = {
                    viewModel.selectTab(Tab.SETTINGS)
                    maisOpen = false
                },
            )
            SheetNavItem(
                icon = NavIcon.DrawableRes(R.drawable.ic_terminal),
                label = stringResource(R.string.nav_terminal),
                onClick = {
                    viewModel.selectTab(Tab.TERMINAL)
                    maisOpen = false
                },
            )
        }
    }
}

/** Camadas de conteúdo dentro de `Box(Modifier.fillMaxSize())`. */
@Composable
private fun ContentLayers(viewModel: MainViewModel, state: MainViewModel.UiState) {
    val homeVisible = state.tab == Tab.HOME
    Box(modifier = Modifier.fillMaxSize()) {
        // Camada 1 (PRIMEIRO): Home sempre composta quando visível ou espelho
        // ligado — mantém a superfície de vídeo/escutores vivos ao trocar.
        if (homeVisible || state.prefs.mirror) {
            HomeScreen(viewModel, state, showChrome = homeVisible)
        }
        // Camada 2 (DEPOIS): tela não-Home desenhada POR CIMA.
        if (!homeVisible) {
            Surface(
                modifier = Modifier.fillMaxSize(),
                color = MaterialTheme.colorScheme.background,
            ) {
                when (state.tab) {
                    Tab.APPS -> AppsScreen(viewModel, state)
                    Tab.FILES -> FilesScreen(viewModel, state)
                    Tab.PERF -> PerfScreen(viewModel, state)
                    Tab.SETTINGS -> SettingsScreen(viewModel, state)
                    Tab.TERMINAL -> TerminalScreen(viewModel, state)
                    Tab.HOME -> Unit
                }
            }
        }
    }
}

/** Barra superior: título + chip de conexão. */
@Composable
private fun Header(state: MainViewModel.UiState) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .statusBarsPadding()
            .padding(horizontal = 16.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = stringResource(R.string.header_title, stringResource(R.string.app_name), stringResource(state.tab.labelRes)),
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.weight(1f),
            maxLines = 1,
        )
        val (chipText, chipKind) = when (state.connection) {
            ConnectionState.CONNECTED ->
                stringResource(R.string.connection_connected) to StatusKind.Connected
            ConnectionState.CONNECTING ->
                stringResource(R.string.connection_connecting) to StatusKind.Connecting
            ConnectionState.DISCONNECTED ->
                stringResource(R.string.connection_disconnected) to StatusKind.Disconnected
        }
        StatusChip(text = chipText, kind = chipKind)
    }
}

/** !useRail: NavigationBar com 5 destinos; janela navigationBars via Scaffold. */
@Composable
private fun BottomBar(
    current: Tab,
    compact: Boolean,
    maisSelected: Boolean,
    onSelectTab: (Tab) -> Unit,
    onOpenMais: () -> Unit,
) {
    NavigationBar(containerColor = MaterialTheme.colorScheme.surfaceContainerLow) {
        PrimaryItems.forEach { item ->
            val selected = current == item.tab
            val itemLabel = stringResource(item.labelRes)
            val itemShortLabel = if (item.tab == Tab.PERF) stringResource(R.string.nav_perf_short) else itemLabel
            NavigationBarItem(
                selected = selected,
                onClick = { onSelectTab(item.tab) },
                icon = { NavItemIcon(item.icon) },
                label = if (compact) null else ({
                    Text(
                        text = itemShortLabel,
                        style = MaterialTheme.typography.labelSmall,
                        maxLines = 1,
                        softWrap = false,
                    )
                }),
                // label oculto em compact → contentDescription explícito (alvos ≥48dp internos).
                modifier = if (compact) {
                    Modifier.semantics { contentDescription = itemLabel }
                } else {
                    Modifier
                },
            )
        }
        val maisLabel = stringResource(R.string.nav_more)
        NavigationBarItem(
            selected = maisSelected,
            onClick = onOpenMais,
            icon = { Icon(Icons.Filled.MoreVert, contentDescription = null) },
            label = if (compact) null else ({
                Text(
                    text = stringResource(R.string.nav_more),
                    style = MaterialTheme.typography.labelSmall,
                    maxLines = 1,
                    softWrap = false,
                )
            }),
            modifier = if (compact) {
                Modifier.semantics { contentDescription = maisLabel }
            } else {
                Modifier
            },
        )
    }
}

/** Item clicável do sheet "Mais" (Row heightIn min 56dp, Icon + Text bodyLarge). */
@Composable
private fun SheetNavItem(
    icon: NavIcon,
    label: String,
    onClick: () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 56.dp)
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 8.dp)
            .semantics { contentDescription = label },
        verticalAlignment = Alignment.CenterVertically,
    ) {
        NavItemIcon(icon)
        Spacer(Modifier.width(16.dp))
        Text(text = label, style = MaterialTheme.typography.bodyLarge)
    }
}

@Composable
private fun NavItemIcon(icon: NavIcon) {
    when (icon) {
        is NavIcon.Vector -> Icon(imageVector = icon.imageVector, contentDescription = null)
        is NavIcon.DrawableRes -> Icon(painter = painterResource(icon.resId), contentDescription = null)
    }
}
