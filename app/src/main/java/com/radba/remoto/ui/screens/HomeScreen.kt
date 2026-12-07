package com.radba.remoto.ui.screens

import android.graphics.SurfaceTexture
import android.os.Handler
import android.os.Looper
import android.view.KeyEvent
import android.view.Surface
import android.view.TextureView
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material.icons.filled.Menu
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderColors
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import com.radba.remoto.MainViewModel
import com.radba.remoto.R
import com.radba.remoto.data.ConnectionState
import com.radba.remoto.data.MirrorState
import com.radba.remoto.ui.components.RadbaButton
import com.radba.remoto.ui.components.RadbaButtonStyle
import com.radba.remoto.ui.components.RadbaCard
import com.radba.remoto.ui.theme.LocalRadbaExtra
import com.radba.remoto.util.trunc
import kotlin.math.roundToInt

/**
 * Início: the live mirror plus remote controls.
 *
 * When [showChrome] is false the screen keeps only the video surface, so the
 * session can stay alive behind another tab without showing or capturing any
 * controls.
 */
@Composable
fun HomeScreen(
    viewModel: MainViewModel,
    state: MainViewModel.UiState,
    showChrome: Boolean = true,
) {
    var liveTextOpen by remember { mutableStateOf(false) }
    var liveDraft by remember { mutableStateOf("") }
    var controlsExpanded by remember { mutableStateOf(true) }

    val colorScheme = MaterialTheme.colorScheme
    val extra = LocalRadbaExtra.current
    val tonalIconButtonColors = IconButtonDefaults.filledTonalIconButtonColors()

    val mirrorOn = state.mirrorState == MirrorState.ON
    val waitingFrame = mirrorOn &&
        (state.mirrorFrameAgeMs < 0L || state.mirrorFrameAgeMs > 3_000L)
    val showShot = state.mirrorState == MirrorState.OFF &&
        !state.prefs.mirror && state.screenshot != null
    val progress = state.mirrorProgress.ifBlank { stringResource(R.string.home_stage_preparing) }

    val stageMessage = when {
        state.connection == ConnectionState.DISCONNECTED ->
            stringResource(R.string.home_stage_disconnected)
        state.prefs.mirror && state.mirrorError.isNotBlank() ->
            stringResource(R.string.home_stage_reconnecting, trunc(state.mirrorError, 110))
        waitingFrame ->
            stringResource(R.string.home_stage_waiting_frame, trunc(progress, 110))
        mirrorOn -> null
        state.prefs.mirror ->
            stringResource(R.string.home_stage_starting_mirror, trunc(progress, 110))
        state.screenshot != null -> null
        else -> state.screenshotStatus.ifBlank { stringResource(R.string.home_stage_waiting_connection) }
    }

    val status = when {
        state.connection == ConnectionState.DISCONNECTED ->
            stringResource(R.string.home_status_disconnected)
        state.prefs.mirror && state.mirrorError.isNotBlank() ->
            stringResource(R.string.home_status_reconnecting)
        waitingFrame -> stringResource(R.string.home_status_waiting_frame)
        mirrorOn -> if (state.mirrorFps >= 1) {
            val fps = state.mirrorFps.coerceAtMost(60)
            if (state.mirrorLatencyMs > 0) {
                stringResource(R.string.home_status_fps_ms, fps, state.mirrorLatencyMs)
            } else {
                stringResource(R.string.home_status_fps, fps)
            }
        } else {
            state.mirrorTier
        }
        state.prefs.mirror ->
            stringResource(R.string.home_status_starting_mirror, trunc(progress, 52))
        else -> state.screenshotStatus.ifBlank { stringResource(R.string.home_status_waiting) }
    }

    val screenshotBitmap = remember(state.screenshot) { state.screenshot?.asImageBitmap() }

    val touchModifier = Modifier.pointerInput(Unit) {
        awaitEachGesture {
            val down = awaitFirstDown(requireUnconsumed = false)
            down.consume()
            runCatching { viewModel.screenTouch(0, down.position.x, down.position.y) }
            var last = down.position
            while (true) {
                val event = awaitPointerEvent(PointerEventPass.Initial)
                val change = event.changes.firstOrNull { it.id == down.id } ?: break
                if (change.pressed) {
                    val pos = change.position
                    if ((pos - last).getDistance() >= 0.5f) {
                        runCatching { viewModel.screenTouch(2, pos.x, pos.y) }
                        last = pos
                    }
                    if (pos != change.previousPosition) change.consume()
                } else {
                    val pos = change.position
                    runCatching { viewModel.screenTouch(1, pos.x, pos.y) }
                    change.consume()
                    break
                }
            }
        }
    }

    Column(modifier = Modifier.fillMaxSize().background(colorScheme.background)) {
        BoxWithConstraints(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f)
                .background(colorScheme.scrim),
        ) {
            // Render the video at its real aspect ratio, centered, so it is not
            // stretched and the touch mapping (which assumes aspect-fit) matches
            // exactly what the user sees.
            val sourceWidth = when {
                mirrorOn && state.mirrorWidth > 0 && state.mirrorHeight > 0 -> state.mirrorWidth
                showShot -> screenshotBitmap?.width ?: 0
                else -> 0
            }
            val sourceHeight = when {
                mirrorOn && state.mirrorWidth > 0 && state.mirrorHeight > 0 -> state.mirrorHeight
                showShot -> screenshotBitmap?.height ?: 0
                else -> 0
            }
            val videoModifier = if (sourceWidth > 0 && sourceHeight > 0) {
                val scale = minOf(
                    maxWidth.value / sourceWidth.toFloat(),
                    maxHeight.value / sourceHeight.toFloat(),
                )
                Modifier.size(
                    width = (sourceWidth * scale).coerceAtLeast(1f).dp,
                    height = (sourceHeight * scale).coerceAtLeast(1f).dp,
                )
            } else {
                Modifier.fillMaxSize()
            }

            Box(
                modifier = Modifier
                    .align(Alignment.Center)
                    .then(videoModifier)
                    .onSizeChanged { viewModel.updateMirrorView(it.width, it.height) }
                    .then(if (showChrome) touchModifier else Modifier),
            ) {
                AndroidView(
                    modifier = Modifier
                        .fillMaxSize()
                        .alpha(if (showShot) 0f else 1f),
                    factory = { context ->
                        var mirrorSurface: Surface? = null
                        TextureView(context).apply {
                            isOpaque = true
                            surfaceTextureListener = object : TextureView.SurfaceTextureListener {
                                override fun onSurfaceTextureAvailable(
                                    surfaceTexture: SurfaceTexture,
                                    width: Int,
                                    height: Int,
                                ) {
                                    runCatching {
                                        val previous = mirrorSurface
                                        val next = Surface(surfaceTexture)
                                        mirrorSurface = next
                                        viewModel.attachMirrorSurface(next)
                                        viewModel.updateMirrorView(width, height)
                                        viewModel.ensureMirror()
                                        if (previous != null && previous !== next) {
                                            Handler(Looper.getMainLooper()).postDelayed({
                                                runCatching { previous.release() }
                                            }, 500L)
                                        }
                                    }
                                }

                                override fun onSurfaceTextureSizeChanged(
                                    surfaceTexture: SurfaceTexture,
                                    width: Int,
                                    height: Int,
                                ) {
                                    runCatching {
                                        viewModel.updateMirrorView(width, height)
                                        viewModel.ensureMirror()
                                    }
                                }

                                override fun onSurfaceTextureDestroyed(surfaceTexture: SurfaceTexture): Boolean {
                                    val previous = mirrorSurface
                                    if (previous != null) {
                                        runCatching { viewModel.detachMirrorSurface(previous) }
                                        Handler(Looper.getMainLooper()).postDelayed({
                                            runCatching { previous.release() }
                                        }, 500L)
                                    }
                                    mirrorSurface = null
                                    return true
                                }

                                override fun onSurfaceTextureUpdated(surfaceTexture: SurfaceTexture) {
                                    viewModel.noteMirrorFrame()
                                }
                            }
                        }
                    },
                )

                if (showShot && screenshotBitmap != null) {
                    Image(
                        bitmap = screenshotBitmap,
                        contentDescription = stringResource(R.string.home_screenshot_desc),
                        contentScale = ContentScale.Fit,
                        modifier = Modifier.fillMaxSize(),
                    )
                }
            }

            if (stageMessage != null) {
                Text(
                    text = stageMessage,
                    style = MaterialTheme.typography.bodyMedium,
                    color = colorScheme.onSurfaceVariant,
                    modifier = Modifier
                        .align(Alignment.Center)
                        .padding(20.dp),
                )
            }
        }

        if (!showChrome) return@Column

        RadbaCard(
            modifier = Modifier.fillMaxWidth().padding(8.dp),
            corner = 24.dp,
            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Text(
                    text = status,
                    style = MaterialTheme.typography.bodyMedium,
                    color = if (waitingFrame || (state.mirrorError.isNotBlank() && state.prefs.mirror)) {
                        extra.warning
                    } else {
                        colorScheme.onSurfaceVariant
                    },
                    maxLines = 1,
                    modifier = Modifier.weight(1f),
                )
                Text(
                    text = stringResource(R.string.home_volume_short, state.volumePct),
                    style = MaterialTheme.typography.bodySmall,
                    color = colorScheme.onSurfaceVariant,
                )
                IconButton(
                    onClick = { controlsExpanded = !controlsExpanded },
                    modifier = Modifier.size(48.dp),
                ) {
                    Icon(
                        imageVector = if (controlsExpanded) Icons.Filled.KeyboardArrowDown else Icons.Filled.KeyboardArrowUp,
                        contentDescription = if (controlsExpanded) {
                            stringResource(R.string.home_collapse_controls)
                        } else {
                            stringResource(R.string.home_expand_controls)
                        },
                    )
                }
            }

            fun submitLiveEnter() {
                viewModel.sendKey(KeyEvent.KEYCODE_ENTER)
                liveDraft = ""
            }

            fun applyLiveChange(next: String) {
                val previous = liveDraft
                when {
                    next.length > previous.length && next.startsWith(previous) -> {
                        val inserted = next.substring(previous.length).replace("\r\n", "\n")
                        if (inserted.isNotEmpty()) viewModel.sendText(inserted)
                        liveDraft = next.takeLast(40)
                    }
                    next.length < previous.length && previous.startsWith(next) -> {
                        val removed = previous.length - next.length
                        viewModel.sendKey(
                            if (removed == 1) KeyEvent.KEYCODE_DEL else KeyEvent.KEYCODE_FORWARD_DEL,
                        )
                        liveDraft = next
                    }
                    else -> liveDraft = next
                }
            }

            if (liveTextOpen) {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(top = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Surface(
                        shape = RoundedCornerShape(8.dp),
                        color = colorScheme.primary,
                    ) {
                        Text(
                            text = stringResource(R.string.home_live_badge),
                            color = colorScheme.onPrimary,
                            style = MaterialTheme.typography.labelSmall,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                        )
                    }
                    OutlinedTextField(
                        value = liveDraft,
                        onValueChange = { applyLiveChange(it) },
                        singleLine = true,
                        placeholder = { Text(text = stringResource(R.string.home_live_placeholder)) },
                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Send),
                        keyboardActions = KeyboardActions(onSend = { submitLiveEnter() }),
                        shape = RoundedCornerShape(16.dp),
                        modifier = Modifier
                            .weight(1f)
                            .onKeyEvent { event ->
                                when (event.nativeKeyEvent.keyCode) {
                                    KeyEvent.KEYCODE_ESCAPE -> {
                                        liveTextOpen = false
                                        liveDraft = ""
                                        true
                                    }
                                    KeyEvent.KEYCODE_ENTER -> {
                                        submitLiveEnter()
                                        true
                                    }
                                    KeyEvent.KEYCODE_DEL -> {
                                        viewModel.sendKey(KeyEvent.KEYCODE_DEL)
                                        liveDraft = liveDraft.dropLast(1)
                                        true
                                    }
                                    KeyEvent.KEYCODE_FORWARD_DEL,
                                    KeyEvent.KEYCODE_TAB,
                                    KeyEvent.KEYCODE_DPAD_UP,
                                    KeyEvent.KEYCODE_DPAD_DOWN,
                                    KeyEvent.KEYCODE_DPAD_LEFT,
                                    KeyEvent.KEYCODE_DPAD_RIGHT -> {
                                        viewModel.sendKey(event.nativeKeyEvent.keyCode)
                                        true
                                    }
                                    else -> false
                                }
                            },
                    )
                    IconButton(
                        onClick = { submitLiveEnter() },
                        modifier = Modifier.size(48.dp),
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.Send,
                            contentDescription = stringResource(R.string.home_send_text),
                        )
                    }
                    IconButton(
                        onClick = {
                            liveTextOpen = false
                            liveDraft = ""
                        },
                        modifier = Modifier.size(48.dp),
                    ) {
                        Icon(
                            imageVector = Icons.Filled.Close,
                            contentDescription = stringResource(R.string.home_close_live_text),
                        )
                    }
                }
            }

            if (controlsExpanded) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 6.dp)
                        .heightIn(max = 320.dp)
                        .verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                        verticalAlignment = Alignment.Top,
                    ) {
                        Column(
                            modifier = Modifier.weight(1f),
                            verticalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                            ) {
                                IconButton(
                                    onClick = { viewModel.sendKey(3) },
                                    modifier = Modifier.weight(1f).height(56.dp),
                                    colors = tonalIconButtonColors,
                                ) {
                                    Icon(
                                        imageVector = Icons.Filled.Home,
                                        contentDescription = stringResource(R.string.home_key_home),
                                    )
                                }
                                IconButton(
                                    onClick = { viewModel.sendKey(82) },
                                    modifier = Modifier.weight(1f).height(56.dp),
                                    colors = tonalIconButtonColors,
                                ) {
                                    Icon(
                                        imageVector = Icons.Filled.Menu,
                                        contentDescription = stringResource(R.string.home_key_menu),
                                    )
                                }
                            }
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                            ) {
                                IconButton(
                                    onClick = { viewModel.sendKey(85) },
                                    modifier = Modifier.weight(1f).height(56.dp),
                                    colors = tonalIconButtonColors,
                                ) {
                                    Icon(
                                        painter = painterResource(R.drawable.ic_play_pause),
                                        contentDescription = stringResource(R.string.home_key_play_pause),
                                    )
                                }
                                IconButton(
                                    onClick = { viewModel.sendKey(26) },
                                    modifier = Modifier.weight(1f).height(56.dp),
                                    colors = tonalIconButtonColors,
                                ) {
                                    Icon(
                                        painter = painterResource(R.drawable.ic_power),
                                        contentDescription = stringResource(R.string.home_key_power),
                                        tint = colorScheme.error,
                                    )
                                }
                            }
                            RadbaButton(
                                text = stringResource(R.string.home_live_text_button),
                                onClick = {
                                    liveTextOpen = !liveTextOpen
                                    if (liveTextOpen) controlsExpanded = true
                                },
                                modifier = Modifier.fillMaxWidth().height(56.dp),
                                style = if (liveTextOpen) RadbaButtonStyle.Filled else RadbaButtonStyle.Tonal,
                            )
                        }
                        Column(
                            modifier = Modifier.width(180.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                        ) {
                            IconButton(
                                onClick = { viewModel.sendKey(19) },
                                modifier = Modifier.size(56.dp),
                                colors = tonalIconButtonColors,
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.KeyboardArrowUp,
                                    contentDescription = stringResource(R.string.home_key_up),
                                )
                            }
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(6.dp, Alignment.CenterHorizontally),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                IconButton(
                                    onClick = { viewModel.sendKey(21) },
                                    modifier = Modifier.size(56.dp),
                                    colors = tonalIconButtonColors,
                                ) {
                                    Icon(
                                        imageVector = Icons.AutoMirrored.Filled.KeyboardArrowLeft,
                                        contentDescription = stringResource(R.string.home_key_left),
                                    )
                                }
                                Button(
                                    onClick = { viewModel.sendKey(23) },
                                    modifier = Modifier.size(56.dp),
                                    shape = CircleShape,
                                    contentPadding = PaddingValues(0.dp),
                                ) {
                                    Text(
                                        text = "OK",
                                        maxLines = 1,
                                        softWrap = false,
                                        style = MaterialTheme.typography.labelLarge,
                                    )
                                }
                                IconButton(
                                    onClick = { viewModel.sendKey(22) },
                                    modifier = Modifier.size(56.dp),
                                    colors = tonalIconButtonColors,
                                ) {
                                    Icon(
                                        imageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight,
                                        contentDescription = stringResource(R.string.home_key_right),
                                    )
                                }
                            }
                            IconButton(
                                onClick = { viewModel.sendKey(20) },
                                modifier = Modifier.size(56.dp),
                                colors = tonalIconButtonColors,
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.KeyboardArrowDown,
                                    contentDescription = stringResource(R.string.home_key_down),
                                )
                            }
                            RadbaButton(
                                text = stringResource(R.string.home_back),
                                onClick = { viewModel.sendKey(4) },
                                modifier = Modifier.fillMaxWidth().height(56.dp),
                                style = RadbaButtonStyle.Tonal,
                            )
                        }
                    }

                    ControlSliderRow(
                        iconRes = R.drawable.ic_volume,
                        iconTint = colorScheme.primary,
                        minusDesc = stringResource(R.string.home_decrease_volume),
                        plusDesc = stringResource(R.string.home_increase_volume),
                        value = state.volumePct.toFloat(),
                        range = 0f..100f,
                        percentText = "${state.volumePct}%",
                        onMinus = { viewModel.nudgeVolume(-5) },
                        onPlus = { viewModel.nudgeVolume(5) },
                        onChange = { value -> viewModel.setVolumePct(value.roundToInt(), true) },
                    )

                    ControlSliderRow(
                        iconRes = R.drawable.ic_brightness,
                        iconTint = extra.warning,
                        minusDesc = stringResource(R.string.home_decrease_brightness),
                        plusDesc = stringResource(R.string.home_increase_brightness),
                        value = state.brightnessPct.toFloat(),
                        range = 10f..100f,
                        percentText = "${state.brightnessPct}%",
                        onMinus = { viewModel.nudgeBrightness(-5) },
                        onPlus = { viewModel.nudgeBrightness(5) },
                        onChange = { value -> viewModel.setBrightness(value.roundToInt(), null, true) },
                        sliderColors = SliderDefaults.colors(activeTrackColor = extra.warning),
                    )

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        val nightActive = state.brightnessPct < 100 || state.warmPct > 0
                        RadbaButton(
                            text = if (nightActive) {
                                stringResource(R.string.home_night_restore)
                            } else {
                                stringResource(R.string.home_night_mode)
                            },
                            onClick = { viewModel.toggleNight() },
                            modifier = Modifier.weight(1f),
                            style = if (nightActive) RadbaButtonStyle.Filled else RadbaButtonStyle.Tonal,
                        )
                        RadbaButton(
                            text = if (state.blackout) {
                                stringResource(R.string.home_blackout_off)
                            } else {
                                stringResource(R.string.home_blackout_on)
                            },
                            onClick = {
                                if (state.blackout) {
                                    viewModel.setBlackout(false)
                                    viewModel.wakeScreen()
                                } else {
                                    viewModel.setBlackout(true)
                                }
                            },
                            modifier = Modifier.weight(1f),
                            style = if (state.blackout) RadbaButtonStyle.Danger else RadbaButtonStyle.Outlined,
                        )
                    }
                }
            }
        }
    }
}

/** Linha de controle: ícone, remover, slider, adicionar e percentual. */
@Composable
private fun ControlSliderRow(
    iconRes: Int,
    iconTint: Color,
    minusDesc: String,
    plusDesc: String,
    value: Float,
    range: ClosedFloatingPointRange<Float>,
    percentText: String,
    onMinus: () -> Unit,
    onPlus: () -> Unit,
    onChange: (Float) -> Unit,
    sliderColors: SliderColors? = null,
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Box(
            modifier = Modifier.size(24.dp),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                painter = painterResource(iconRes),
                contentDescription = null,
                tint = iconTint,
            )
        }
        IconButton(
            onClick = onMinus,
            modifier = Modifier.size(48.dp),
            colors = IconButtonDefaults.filledTonalIconButtonColors(),
        ) {
            Icon(
                painter = painterResource(R.drawable.ic_remove),
                contentDescription = minusDesc,
                modifier = Modifier.size(24.dp),
            )
        }
        Slider(
            value = value.coerceIn(range),
            onValueChange = { newValue -> onChange(newValue.coerceIn(range)) },
            modifier = Modifier.weight(1f),
            valueRange = range,
            colors = sliderColors ?: SliderDefaults.colors(),
        )
        IconButton(
            onClick = onPlus,
            modifier = Modifier.size(48.dp),
            colors = IconButtonDefaults.filledTonalIconButtonColors(),
        ) {
            Icon(
                painter = painterResource(R.drawable.ic_add),
                contentDescription = plusDesc,
                modifier = Modifier.size(24.dp),
            )
        }
        Text(
            text = percentText,
            style = MaterialTheme.typography.bodyMedium,
            fontWeight = FontWeight.Bold,
            modifier = Modifier.width(48.dp),
            textAlign = TextAlign.End,
            maxLines = 1,
        )
    }
}
