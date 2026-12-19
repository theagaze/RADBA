package com.radba.remoto.ui

import androidx.annotation.StringRes
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.radba.remoto.MainViewModel
import com.radba.remoto.R
import com.radba.remoto.data.ConnectionState
import com.radba.remoto.data.MirrorState
import com.radba.remoto.data.Tab
import kotlin.math.abs
import kotlin.math.roundToInt
import com.radba.remoto.ui.components.FitText
import com.radba.remoto.ui.components.RadbaSheet
import com.radba.remoto.ui.components.RadbaSnackbarHost
import com.radba.remoto.ui.components.StatusChip
import com.radba.remoto.ui.components.StatusKind
import com.radba.remoto.ui.components.liquidGlass
import com.radba.remoto.ui.screens.AppsScreen
import com.radba.remoto.ui.screens.DisplayScreen
import com.radba.remoto.ui.screens.FilesScreen
import com.radba.remoto.ui.screens.HomeScreen
import com.radba.remoto.ui.screens.LifeScreen
import com.radba.remoto.ui.screens.PerfScreen
import com.radba.remoto.ui.screens.SettingsScreen
import com.radba.remoto.ui.screens.TerminalScreen

private sealed interface NavIcon {
    data class Vector(val imageVector: ImageVector) : NavIcon
    data class DrawableRes(val resId: Int) : NavIcon
}

private data class PrimaryNavItem(
    val tab: Tab,
    @StringRes val labelRes: Int,
    val icon: NavIcon,
)

private val PrimaryItems = listOf(
    PrimaryNavItem(Tab.HOME, R.string.nav_home, NavIcon.Vector(Icons.Filled.Home)),
    PrimaryNavItem(Tab.APPS, R.string.nav_apps, NavIcon.DrawableRes(R.drawable.ic_tab_apps)),
    PrimaryNavItem(Tab.DISPLAY, R.string.nav_display, NavIcon.DrawableRes(R.drawable.ic_brightness)),
    PrimaryNavItem(Tab.FILES, R.string.nav_files, NavIcon.DrawableRes(R.drawable.ic_tab_files)),
)



@Composable
fun MainScreen(viewModel: MainViewModel) {
    val state by viewModel.uiState.collectAsState()
    var maisOpen by remember { mutableStateOf(false) }
    val haptic = LocalHapticFeedback.current

    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
        val useRail = maxWidth >= 600.dp && maxHeight >= 520.dp
        val compact = maxHeight < 520.dp
        val maisSelected = state.tab == Tab.SETTINGS || state.tab == Tab.TERMINAL ||
            state.tab == Tab.PERF || state.tab == Tab.LIFE

        Scaffold(
            containerColor = MaterialTheme.colorScheme.background,
            snackbarHost = { RadbaSnackbarHost(viewModel.toasts) },
            topBar = { Header(state) },
            bottomBar = {
                if (!useRail) {
                    LiquidGlassBottomBar(
                        current = state.tab,
                        compact = compact,
                        maisSelected = maisSelected,
                        onSelectTab = {
                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            viewModel.selectTab(it)
                        },
                        onOpenMais = {
                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            maisOpen = true
                        },
                    )
                }
            },
        ) { padding ->
            if (useRail) {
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
                                NavigationRailItem(
                                    selected = selected,
                                    onClick = { viewModel.selectTab(item.tab) },
                                    icon = { NavItemIcon(item.icon) },
                                    label = if (compact) null else ({
                                        FitText(
                                            text = itemLabel,
                                            style = MaterialTheme.typography.labelSmall,
                                            minFontSize = 8.sp,
                                        )
                                    }),
                                    modifier = if (compact) Modifier.semantics { contentDescription = itemLabel } else Modifier,
                                )
                            }
                            val maisLabel = stringResource(R.string.nav_more)
                            NavigationRailItem(
                                selected = maisSelected,
                                onClick = { maisOpen = true },
                                icon = { Icon(Icons.Filled.MoreVert, contentDescription = null) },
                                label = if (compact) null else ({ Text(maisLabel) }),
                                modifier = if (compact) Modifier.semantics { contentDescription = maisLabel } else Modifier,
                            )
                        }
                    }
                    Box(modifier = Modifier.weight(1f).fillMaxHeight()) {
                        ContentLayers(viewModel = viewModel, state = state)
                    }
                }
            } else {
                Box(modifier = Modifier.fillMaxSize().padding(padding)) {
                    ContentLayers(viewModel = viewModel, state = state)
                }
            }
        }
    }

    if (maisOpen) {
        RadbaSheet(title = stringResource(R.string.nav_more), onDismiss = { maisOpen = false }) {
            SheetNavItem(
                icon = NavIcon.DrawableRes(R.drawable.ic_tab_life),
                label = stringResource(R.string.nav_life),
                onClick = { viewModel.selectTab(Tab.LIFE); maisOpen = false },
            )
            SheetNavItem(
                icon = NavIcon.DrawableRes(R.drawable.ic_tab_perf),
                label = stringResource(R.string.nav_perf),
                onClick = { viewModel.selectTab(Tab.PERF); maisOpen = false },
            )
            SheetNavItem(
                icon = NavIcon.Vector(Icons.Filled.Settings),
                label = stringResource(R.string.nav_settings),
                onClick = { viewModel.selectTab(Tab.SETTINGS); maisOpen = false },
            )
            SheetNavItem(
                icon = NavIcon.DrawableRes(R.drawable.ic_terminal),
                label = stringResource(R.string.nav_terminal),
                onClick = { viewModel.selectTab(Tab.TERMINAL); maisOpen = false },
            )
        }
    }
}

@Composable
private fun ContentLayers(viewModel: MainViewModel, state: MainViewModel.UiState) {
    val homeVisible = state.tab == Tab.HOME
    var ambientColors by remember { mutableStateOf(Color.Transparent to Color.Transparent) }
    val showBgAmbient = !homeVisible && state.prefs.ambientLight &&
        state.mirrorState == MirrorState.ON &&
        (ambientColors.first.alpha > 0.01f || ambientColors.second.alpha > 0.01f)
    val bgAlpha by animateFloatAsState(
        targetValue = if (showBgAmbient) 0.74f else 1f,
        animationSpec = tween(420),
        label = "tabBgAlpha",
    )

    Box(modifier = Modifier.fillMaxSize()) {
        if (homeVisible || state.prefs.mirror) {
            HomeScreen(
                viewModel = viewModel,
                state = state,
                showChrome = homeVisible,
                onAmbientColorsChanged = { a, b -> ambientColors = a to b },
            )
        }
        AnimatedVisibility(
            visible = !homeVisible,
            enter = fadeIn(tween(200)),
            exit = fadeOut(tween(150)),
        ) {
            Box(modifier = Modifier.fillMaxSize()) {
                if (showBgAmbient) {
                    val (ambA, ambB) = ambientColors
                    Canvas(modifier = Modifier.fillMaxSize()) {
                        drawRect(color = Color.Black)
                        val radius = maxOf(size.width, size.height) * 0.85f
                        if (ambA.alpha > 0.005f) {
                            drawRect(
                                brush = Brush.radialGradient(
                                    0.0f to ambA.copy(alpha = (ambA.alpha * 0.85f).coerceIn(0f, 1f)),
                                    0.5f to ambA.copy(alpha = ambA.alpha * 0.35f),
                                    1.0f to Color.Transparent,
                                    center = Offset(size.width * 0.28f, size.height * 0.38f),
                                    radius = radius,
                                ),
                            )
                        }
                        if (ambB.alpha > 0.005f) {
                            drawRect(
                                brush = Brush.radialGradient(
                                    0.0f to ambB.copy(alpha = (ambB.alpha * 0.85f).coerceIn(0f, 1f)),
                                    0.5f to ambB.copy(alpha = ambB.alpha * 0.35f),
                                    1.0f to Color.Transparent,
                                    center = Offset(size.width * 0.72f, size.height * 0.42f),
                                    radius = radius,
                                ),
                            )
                        }
                    }
                }
                Surface(
                    modifier = Modifier.fillMaxSize(),
                    color = MaterialTheme.colorScheme.background.copy(alpha = bgAlpha),
                ) {
                AnimatedContent(
                    targetState = state.tab,
                    transitionSpec = {
                        val motion = tabMotion(initialState, targetState)
                        val enter = fadeIn(tween(220)) + when {
                            motion.vertical > 0 -> slideInVertically(tween(300)) { it }
                            motion.vertical < 0 -> slideInVertically(tween(300)) { -it / 5 }
                            motion.horizontal != 0 ->
                                slideInHorizontally(tween(300)) { motion.horizontal * it }
                            else -> slideInHorizontally(tween(300)) { 0 }
                        }
                        val exit = fadeOut(tween(160)) + when {
                            motion.vertical > 0 -> slideOutVertically(tween(220)) { -it / 5 }
                            motion.vertical < 0 -> slideOutVertically(tween(220)) { it }
                            motion.horizontal != 0 ->
                                slideOutHorizontally(tween(220)) { -motion.horizontal * it }
                            else -> slideOutHorizontally(tween(220)) { 0 }
                        }
                        enter togetherWith exit
                    },
                    label = "tabContent",
                ) { tab ->
                    when (tab) {
                        Tab.APPS -> AppsScreen(viewModel, state)
                        Tab.FILES -> FilesScreen(viewModel, state)
                        Tab.PERF -> PerfScreen(viewModel, state)
                        Tab.LIFE -> LifeScreen(viewModel, state)
                        Tab.DISPLAY -> DisplayScreen(viewModel, state)
                        Tab.SETTINGS -> SettingsScreen(viewModel, state)
                        Tab.TERMINAL -> TerminalScreen(viewModel, state)
                        Tab.HOME -> Box(Modifier.fillMaxSize())
                    }
                }
            }
            }
        }
    }
}

@Composable
private fun Header(state: MainViewModel.UiState) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .statusBarsPadding()
            .padding(horizontal = 16.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(modifier = Modifier.weight(1f)) {
            FitText(
                text = stringResource(state.tab.labelRes),
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onBackground,
                minFontSize = 12.sp,
            )
        }
        val (chipText, chipKind) = when (state.connection) {
            ConnectionState.CONNECTED -> stringResource(R.string.connection_connected) to StatusKind.Connected
            ConnectionState.CONNECTING -> stringResource(R.string.connection_connecting) to StatusKind.Connecting
            ConnectionState.DISCONNECTED -> stringResource(R.string.connection_disconnected) to StatusKind.Disconnected
        }
        StatusChip(text = chipText, kind = chipKind)
    }
}

@Composable
private fun LiquidGlassBottomBar(
    current: Tab,
    compact: Boolean,
    maisSelected: Boolean,
    onSelectTab: (Tab) -> Unit,
    onOpenMais: () -> Unit,
) {
    val totalSlots = PrimaryItems.size + 1
    val selectedIndex = if (maisSelected) {
        PrimaryItems.size
    } else {
        PrimaryItems.indexOfFirst { it.tab == current }.coerceAtLeast(0)
    }
    val indicatorPos by animateFloatAsState(
        targetValue = selectedIndex.toFloat(),
        animationSpec = spring(dampingRatio = 0.58f, stiffness = 380f),
        label = "navIndicatorPos",
    )
    val travel = abs(selectedIndex.toFloat() - indicatorPos).coerceIn(0f, 1f)
    val scheme = MaterialTheme.colorScheme

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .navigationBarsPadding()
            .padding(horizontal = 10.dp, vertical = 8.dp),
    ) {
        BoxWithConstraints(
            modifier = Modifier
                .fillMaxWidth()
                .liquidGlass(RoundedCornerShape(30.dp), elevation = 14.dp)
                .padding(horizontal = 4.dp, vertical = 6.dp),
        ) {
            val slotWidth = maxWidth / totalSlots
            val slotHeight = if (compact) 44.dp else 56.dp
            val morphCorner = (24f - travel * 6f).dp
            Box(
                modifier = Modifier
                    .align(Alignment.CenterStart)
                    .offset {
                        IntOffset((slotWidth.toPx() * indicatorPos).roundToInt(), 0)
                    }
                    .width(slotWidth)
                    .height(slotHeight)
                    .graphicsLayer {
                        scaleX = 1f + travel * 0.22f
                        scaleY = 1f - travel * 0.10f
                    }
                    .clip(RoundedCornerShape(morphCorner))
                    .background(scheme.primary.copy(alpha = 0.16f))
                    .border(
                        width = 1.dp,
                        color = scheme.primary.copy(alpha = 0.28f),
                        shape = RoundedCornerShape(morphCorner),
                    ),
            )
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceEvenly,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                PrimaryItems.forEach { item ->
                    val isSelected = current == item.tab
                    val label = stringResource(item.labelRes)
                    GlassDockItem(
                        label = label,
                        icon = item.icon,
                        selected = isSelected,
                        compact = compact,
                        onClick = { onSelectTab(item.tab) },
                        modifier = Modifier.weight(1f).heightIn(min = slotHeight),
                    )
                }
                val maisLabel = stringResource(R.string.nav_more)
                GlassDockItem(
                    label = maisLabel,
                    icon = NavIcon.Vector(Icons.Filled.MoreVert),
                    selected = maisSelected,
                    compact = compact,
                    onClick = onOpenMais,
                    modifier = Modifier.weight(1f).heightIn(min = slotHeight),
                )
            }
        }
    }
}

@Composable
private fun GlassDockItem(
    label: String,
    icon: NavIcon,
    selected: Boolean,
    compact: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val scheme = MaterialTheme.colorScheme
    val contentColor by animateColorAsState(
        targetValue = if (selected) scheme.primary else scheme.onSurfaceVariant,
        animationSpec = tween(180),
        label = "dockContent",
    )
    Column(
        modifier = modifier
            .clip(RoundedCornerShape(24.dp))
            .clickable(onClick = onClick)
            .padding(vertical = 4.dp, horizontal = 2.dp)
            .semantics {
                role = Role.Tab
                this.selected = selected
                contentDescription = label
            },
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        when (icon) {
            is NavIcon.Vector -> Icon(
                imageVector = icon.imageVector,
                contentDescription = null,
                tint = contentColor,
                modifier = Modifier.size(20.dp),
            )
            is NavIcon.DrawableRes -> Icon(
                painter = painterResource(icon.resId),
                contentDescription = null,
                tint = contentColor,
                modifier = Modifier.size(20.dp),
            )
        }
        if (!compact) {
            Spacer(Modifier.height(1.dp))
            FitText(
                text = label,
                style = MaterialTheme.typography.labelSmall,
                fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
                color = contentColor,
                minFontSize = 8.sp,
            )
        }
    }
}

@Composable
private fun SheetNavItem(
    icon: NavIcon,
    label: String,
    onClick: () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 3.dp)
            .clip(RoundedCornerShape(18.dp))
            .background(MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.55f))
            .heightIn(min = 56.dp)
            .clickable(onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 10.dp)
            .semantics { contentDescription = label },
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            modifier = Modifier
                .size(38.dp)
                .clip(CircleShape)
                .background(MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.7f)),
            contentAlignment = Alignment.Center,
        ) {
            NavItemIcon(icon, tint = MaterialTheme.colorScheme.onPrimaryContainer)
        }
        Spacer(Modifier.width(14.dp))
        FitText(
            text = label,
            style = MaterialTheme.typography.titleMedium,
            modifier = Modifier.weight(1f),
            minFontSize = 10.sp,
        )
        Icon(
            imageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
private fun NavItemIcon(icon: NavIcon, tint: Color = MaterialTheme.colorScheme.onSurface) {
    when (icon) {
        is NavIcon.Vector -> Icon(
            imageVector = icon.imageVector,
            contentDescription = null,
            tint = tint,
            modifier = Modifier.size(20.dp),
        )
        is NavIcon.DrawableRes -> Icon(
            painter = painterResource(icon.resId),
            contentDescription = null,
            tint = tint,
            modifier = Modifier.size(20.dp),
        )
    }
}
