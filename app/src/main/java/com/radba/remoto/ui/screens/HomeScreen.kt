package com.radba.remoto.ui.screens

import android.content.Intent
import android.graphics.Bitmap
import android.graphics.SurfaceTexture
import android.os.Handler
import android.os.Looper
import android.view.KeyEvent
import android.view.Surface
import android.view.TextureView
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.focusable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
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
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material.icons.filled.Menu
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalButton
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
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.FileProvider
import com.radba.remoto.MainViewModel
import com.radba.remoto.R
import com.radba.remoto.data.AppInfo
import com.radba.remoto.data.ConnectionState
import com.radba.remoto.data.MirrorState
import com.radba.remoto.ui.components.FitText
import com.radba.remoto.ui.components.RadbaButton
import com.radba.remoto.ui.components.RadbaButtonStyle
import com.radba.remoto.ui.components.RadbaCard
import com.radba.remoto.ui.components.RadbaMotion
import com.radba.remoto.ui.components.liquidGlass
import com.radba.remoto.ui.theme.LocalRadbaExtra
import com.radba.remoto.util.appShortcutColors
import com.radba.remoto.util.appTitle
import com.radba.remoto.util.trunc
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.roundToInt

private enum class DPadZone { REST, UP, DOWN, LEFT, RIGHT }

/**
 * Extracts two ambient colors from a tiny sampled video frame.
 * Returns [Color.Transparent] for black or predominantly dark frames so no artificial color is invented.
 */
private fun sampleAmbientColors(bitmap: Bitmap): Pair<Color, Color> {
    val w = bitmap.width
    val h = bitmap.height
    if (w <= 0 || h <= 0) return Color.Transparent to Color.Transparent
    var r1 = 0L; var g1 = 0L; var b1 = 0L; var c1 = 0
    var r2 = 0L; var g2 = 0L; var b2 = 0L; var c2 = 0
    val midX = w / 2
    // Full screenshots can be several megapixels; sample a bounded grid so the
    // ambient extraction stays cheap even when it runs on the main thread.
    val stepX = maxOf(1, w / 48)
    val stepY = maxOf(1, h / 48)
    for (y in 0 until h step stepY) {
        for (x in 0 until w step stepX) {
            val px = bitmap.getPixel(x, y)
            val r = (px shr 16) and 0xFF
            val g = (px shr 8) and 0xFF
            val b = px and 0xFF
            if (x < midX) {
                r1 += r; g1 += g; b1 += b; c1++
            } else {
                r2 += r; g2 += g; b2 += b; c2++
            }
        }
    }
    fun toColor(sumR: Long, sumG: Long, sumB: Long, count: Int): Color {
        if (count == 0) return Color.Transparent
        val rf = (sumR / count) / 255f
        val gf = (sumG / count) / 255f
        val bf = (sumB / count) / 255f
        val max = maxOf(rf, gf, bf)
        val luma = 0.2126f * rf + 0.7152f * gf + 0.0722f * bf
        if (luma < 0.045f || max < 0.06f) return Color.Transparent
        val darkFade = ((luma - 0.045f) / 0.11f).coerceIn(0f, 1f)
        val avg = (rf + gf + bf) / 3f
        val boost = 1f + 0.45f * darkFade
        return Color(
            red = (avg + (rf - avg) * boost).coerceIn(0f, 1f),
            green = (avg + (gf - avg) * boost).coerceIn(0f, 1f),
            blue = (avg + (bf - avg) * boost).coerceIn(0f, 1f),
            alpha = darkFade,
        )
    }
    return toColor(r1, g1, b1, c1) to toColor(r2, g2, b2, c2)
}

@Composable
fun HomeScreen(
    viewModel: MainViewModel,
    state: MainViewModel.UiState,
    showChrome: Boolean = true,
    onAmbientColorsChanged: (Color, Color) -> Unit = { _, _ -> },
) {
    var liveTextOpen by remember { mutableStateOf(false) }
    var liveDraft by remember { mutableStateOf("") }
    var controlsExpanded by remember { mutableStateOf(true) }
    var lastVolumeShown by remember { mutableIntStateOf(state.volumePct) }
    var volumeHudVisible by remember { mutableStateOf(false) }
    LaunchedEffect(state.volumePct) {
        if (state.volumePct != lastVolumeShown) {
            lastVolumeShown = state.volumePct
            volumeHudVisible = true
            delay(1_200L)
            volumeHudVisible = false
        }
    }

    val colorScheme = MaterialTheme.colorScheme
    val extra = LocalRadbaExtra.current
    val tonalIconButtonColors = IconButtonDefaults.filledTonalIconButtonColors()
    val frameAgeMs by viewModel.mirrorFrameAge.collectAsState()
    val mirrorStats by viewModel.mirrorStatsUi.collectAsState()
    val haptic = LocalHapticFeedback.current
    val context = LocalContext.current
    val coroutineScope = rememberCoroutineScope()

    val mirrorOn = state.mirrorState == MirrorState.ON
    val waitingFrame = mirrorOn && frameAgeMs < 0L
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
        mirrorOn -> if (mirrorStats.fps >= 1) {
            val fps = mirrorStats.fps.coerceAtMost(60)
            if (mirrorStats.pipeMs > 0) {
                stringResource(R.string.home_status_fps_ms, fps, mirrorStats.pipeMs)
            } else {
                stringResource(R.string.home_status_fps, fps)
            }
        } else {
            mirrorStats.tierName
        }
        state.prefs.mirror ->
            stringResource(R.string.home_status_starting_mirror, trunc(progress, 52))
        else -> state.screenshotStatus.ifBlank { stringResource(R.string.home_status_waiting) }
    }

    var textureViewRef by remember { mutableStateOf<TextureView?>(null) }
    var liveAmbient by remember { mutableStateOf<Pair<Color, Color>?>(null) }

    LaunchedEffect(mirrorOn, waitingFrame, state.prefs.ambientLight) {
        if (!mirrorOn || waitingFrame || !state.prefs.ambientLight) {
            liveAmbient = null
            return@LaunchedEffect
        }
        while (isActive) {
            val tv = textureViewRef
            if (tv != null && tv.isAvailable && tv.surfaceTexture != null &&
                tv.width > 0 && tv.height > 0 && viewModel.mirrorFrameAge.value in 0L..1_500L
            ) {
                val sample = runCatching { tv.getBitmap(16, 16) }.getOrNull()
                if (sample != null) {
                    liveAmbient = sampleAmbientColors(sample)
                    sample.recycle()
                }
            }
            delay(if (showChrome) 420L else 550L)
        }
    }

    val screenshotBitmap = remember(state.screenshot) { state.screenshot?.asImageBitmap() }
    // Sampling walks the whole bitmap: only do it when the glow is enabled and
    // never on the main thread.
    val shotAmbient by produceState<Pair<Color, Color>?>(
        initialValue = null,
        state.screenshot,
        state.prefs.ambientLight,
    ) {
        val bitmap = state.screenshot
        value = if (bitmap == null || !state.prefs.ambientLight) {
            null
        } else {
            withContext(Dispatchers.Default) { sampleAmbientColors(bitmap) }
        }
    }
    val liveAmbientNow = if (state.prefs.ambientLight && mirrorOn && !waitingFrame) liveAmbient else null
    val shotAmbientNow = shotAmbient
    val targetAmbA = when {
        !state.prefs.ambientLight -> Color.Transparent
        liveAmbientNow != null ->
            liveAmbientNow.first.copy(alpha = liveAmbientNow.first.alpha * 0.72f)
        showShot && shotAmbientNow != null ->
            shotAmbientNow.first.copy(alpha = shotAmbientNow.first.alpha * 0.60f)
        else -> Color.Transparent
    }
    val targetAmbB = when {
        !state.prefs.ambientLight -> Color.Transparent
        liveAmbientNow != null ->
            liveAmbientNow.second.copy(alpha = liveAmbientNow.second.alpha * 0.56f)
        showShot && shotAmbientNow != null ->
            shotAmbientNow.second.copy(alpha = shotAmbientNow.second.alpha * 0.45f)
        else -> Color.Transparent
    }
    val ambientA by animateColorAsState(targetAmbA, tween(650), label = "ambA")
    val ambientB by animateColorAsState(targetAmbB, tween(650), label = "ambB")

    LaunchedEffect(ambientA, ambientB) {
        onAmbientColorsChanged(ambientA, ambientB)
    }

    fun shareScreenshot() {
        val bmp = state.screenshot ?: return
        coroutineScope.launch(Dispatchers.IO) {
            runCatching {
                val dir = File(context.cacheDir, "shared").apply { mkdirs() }
                val file = File(dir, "screenshot-${System.currentTimeMillis()}.png")
                file.outputStream().use { out -> bmp.compress(Bitmap.CompressFormat.PNG, 90, out) }
                val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
                val intent = Intent(Intent.ACTION_SEND).apply {
                    type = "image/png"
                    putExtra(Intent.EXTRA_STREAM, uri)
                    addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                }
                withContext(Dispatchers.Main) {
                    context.startActivity(
                        Intent.createChooser(intent, context.getString(R.string.home_share_screenshot)),
                    )
                }
            }
        }
    }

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

    var rootTopLeft by remember { mutableStateOf(Offset.Zero) }
    var playerCenter by remember { mutableStateOf(Offset.Zero) }
    var playerRadius by remember { mutableFloatStateOf(0f) }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(if (state.prefs.ambientLight) Color.Black else colorScheme.background)
            .onGloballyPositioned { rootTopLeft = it.positionInRoot() },
    ) {
        if (state.prefs.ambientLight && (ambientA.alpha > 0.005f || ambientB.alpha > 0.005f) && playerRadius > 0f) {
            Canvas(modifier = Modifier.fillMaxSize()) {
                val glowRadius = maxOf(size.height * 0.78f, playerRadius * 1.35f)
                val shiftX = playerRadius * 0.14f
                if (ambientA.alpha > 0.005f) {
                    drawRect(
                        brush = Brush.radialGradient(
                            0.0f to ambientA,
                            0.42f to ambientA.copy(alpha = ambientA.alpha * 0.44f),
                            1.0f to Color.Transparent,
                            center = playerCenter - Offset(shiftX, 0f),
                            radius = glowRadius,
                        ),
                    )
                }
                if (ambientB.alpha > 0.005f) {
                    drawRect(
                        brush = Brush.radialGradient(
                            0.0f to ambientB,
                            0.42f to ambientB.copy(alpha = ambientB.alpha * 0.44f),
                            1.0f to Color.Transparent,
                            center = playerCenter + Offset(shiftX, 0f),
                            radius = glowRadius,
                        ),
                    )
                }
                drawRect(
                    brush = Brush.verticalGradient(
                        0.0f to Color.Black,
                        0.15f to Color.Transparent,
                        0.85f to Color.Transparent,
                        1.0f to Color.Black,
                    ),
                )
            }
        }

    // A plain Column is not a focus target: request focus so a Bluetooth
    // keyboard/remote reaches onPreviewKeyEvent even when nothing else is focused.
    val dpadFocus = remember { FocusRequester() }
    LaunchedEffect(Unit) { runCatching { dpadFocus.requestFocus() } }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .focusRequester(dpadFocus)
            .onPreviewKeyEvent { event ->
                if (liveTextOpen || event.type != KeyEventType.KeyDown) {
                    false
                } else when (event.key) {
                    Key.DirectionUp -> { viewModel.sendKey(19); true }
                    Key.DirectionDown -> { viewModel.sendKey(20); true }
                    Key.DirectionLeft -> { viewModel.sendKey(21); true }
                    Key.DirectionRight -> { viewModel.sendKey(22); true }
                    Key.Enter, Key.NumPadEnter -> { viewModel.sendKey(23); true }
                    Key.Escape, Key.Backspace -> { viewModel.sendKey(4); true }
                    else -> false
                }
            }
            .focusable(),
    ) {
        BoxWithConstraints(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f)
                .background(if (state.prefs.ambientLight) Color.Transparent else colorScheme.scrim),
        ) {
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

            val liveAlpha by animateFloatAsState(
                targetValue = if (showShot) 0f else 1f,
                animationSpec = tween(220),
                label = "liveAlpha",
            )
            val shotAlpha by animateFloatAsState(
                targetValue = if (showShot) 1f else 0f,
                animationSpec = tween(220),
                label = "shotAlpha",
            )

            Box(
                modifier = Modifier
                    .align(Alignment.Center)
                    .then(videoModifier)
                    .onGloballyPositioned { coords ->
                        val pos = coords.positionInRoot() - rootTopLeft
                        playerCenter = Offset(
                            pos.x + coords.size.width / 2f,
                            pos.y + coords.size.height / 2f,
                        )
                        playerRadius = maxOf(coords.size.width, coords.size.height) * 1.1f
                    }
                    .clip(RoundedCornerShape(12.dp))
                    .onSizeChanged { viewModel.updateMirrorView(it.width, it.height) }
                    .then(if (showChrome) touchModifier else Modifier),
            ) {
                AndroidView(
                    modifier = Modifier
                        .fillMaxSize()
                        .alpha(liveAlpha),
                    factory = { ctx ->
                        var mirrorSurface: Surface? = null
                        TextureView(ctx).apply {
                            isOpaque = true
                            textureViewRef = this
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
                                    runCatching { viewModel.updateMirrorView(width, height) }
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

                if (screenshotBitmap != null) {
                    Image(
                        bitmap = screenshotBitmap,
                        contentDescription = stringResource(R.string.home_screenshot_desc),
                        contentScale = ContentScale.Fit,
                        modifier = Modifier.fillMaxSize().alpha(shotAlpha),
                    )
                }

                if (showShot && screenshotBitmap != null) {
                    IconButton(
                        onClick = { shareScreenshot() },
                        modifier = Modifier
                            .align(Alignment.TopEnd)
                            .padding(10.dp)
                            .liquidGlass(CircleShape, elevation = 6.dp),
                    ) {
                        Icon(
                            imageVector = Icons.Filled.Share,
                            contentDescription = stringResource(R.string.home_share_screenshot),
                        )
                    }
                }
            }

            if (stageMessage != null) {
                Column(
                    modifier = Modifier
                        .align(Alignment.Center)
                        .padding(24.dp)
                        .liquidGlass(RoundedCornerShape(24.dp), elevation = 12.dp)
                        .padding(horizontal = 24.dp, vertical = 18.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    if (waitingFrame || state.mirrorState == MirrorState.STARTING) {
                        CircularProgressIndicator(
                            color = colorScheme.primary,
                            modifier = Modifier.size(32.dp),
                            strokeWidth = 3.dp,
                        )
                    }
                    Text(
                        text = stageMessage,
                        style = MaterialTheme.typography.bodyMedium,
                        color = colorScheme.onSurface,
                        textAlign = TextAlign.Center,
                    )
                }
            }

            val hudAlpha by animateFloatAsState(
                targetValue = if (volumeHudVisible && showChrome) 1f else 0f,
                animationSpec = tween(180),
                label = "volumeHud",
            )
            if (hudAlpha > 0.01f) {
                Box(
                    modifier = Modifier
                        .align(Alignment.TopCenter)
                        .padding(top = 14.dp)
                        .alpha(hudAlpha)
                        .graphicsLayer { translationY = (1f - hudAlpha) * -14f }
                        .liquidGlass(RoundedCornerShape(999.dp), elevation = 10.dp),
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
                    ) {
                        Icon(
                            painter = painterResource(R.drawable.ic_volume),
                            contentDescription = null,
                            tint = colorScheme.primary,
                            modifier = Modifier.size(18.dp),
                        )
                        Text(
                            text = "${state.volumePct}%",
                            style = MaterialTheme.typography.labelLarge,
                            fontWeight = FontWeight.SemiBold,
                        )
                    }
                }
            }
        }

        if (!showChrome) return@Column

        RadbaCard(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 10.dp, vertical = 8.dp),
            corner = 28.dp,
            glass = true,
            contentPadding = PaddingValues(horizontal = 14.dp, vertical = 10.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Surface(
                    shape = RoundedCornerShape(999.dp),
                    color = colorScheme.surfaceContainerHighest.copy(alpha = 0.65f),
                ) {
                    FitText(
                        text = status,
                        style = MaterialTheme.typography.labelMedium,
                        color = if (waitingFrame || (state.mirrorError.isNotBlank() && state.prefs.mirror)) {
                            extra.warning
                        } else {
                            colorScheme.onSurface
                        },
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                    )
                }
                Spacer(Modifier.weight(1f))
                Text(
                    text = stringResource(R.string.home_volume_short, state.volumePct),
                    style = MaterialTheme.typography.labelMedium,
                    color = colorScheme.onSurfaceVariant,
                )
                IconButton(
                    onClick = { controlsExpanded = !controlsExpanded },
                    modifier = Modifier.size(40.dp),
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

            AnimatedVisibility(
                visible = liveTextOpen,
                enter = fadeIn(tween(180)) + scaleIn(initialScale = 0.97f, animationSpec = tween(180)),
                exit = fadeOut(tween(120)) + scaleOut(targetScale = 0.97f, animationSpec = tween(120)),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Surface(
                        shape = RoundedCornerShape(10.dp),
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
                        modifier = Modifier.size(44.dp),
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
                        modifier = Modifier.size(44.dp),
                    ) {
                        Icon(
                            imageVector = Icons.Filled.Close,
                            contentDescription = stringResource(R.string.home_close_live_text),
                        )
                    }
                }
            }

            AnimatedVisibility(
                visible = controlsExpanded,
                enter = fadeIn(tween(200)) + expandVertically(tween(220)),
                exit = fadeOut(tween(150)) + shrinkVertically(tween(180)),
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 8.dp)
                        .heightIn(max = 340.dp)
                        .verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(14.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(
                            modifier = Modifier.weight(1f),
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                IconButton(
                                    onClick = {
                                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                        viewModel.sendKey(3)
                                    },
                                    modifier = Modifier.weight(1f).height(52.dp),
                                    colors = tonalIconButtonColors,
                                ) {
                                    Icon(
                                        imageVector = Icons.Filled.Home,
                                        contentDescription = stringResource(R.string.home_key_home),
                                    )
                                }
                                IconButton(
                                    onClick = {
                                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                        viewModel.sendKey(82)
                                    },
                                    modifier = Modifier.weight(1f).height(52.dp),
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
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                IconButton(
                                    onClick = {
                                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                        viewModel.sendKey(85)
                                    },
                                    modifier = Modifier.weight(1f).height(52.dp),
                                    colors = tonalIconButtonColors,
                                ) {
                                    Icon(
                                        painter = painterResource(R.drawable.ic_play_pause),
                                        contentDescription = stringResource(R.string.home_key_play_pause),
                                    )
                                }
                                IconButton(
                                    onClick = {
                                        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                        viewModel.sendKey(26)
                                    },
                                    modifier = Modifier.weight(1f).height(52.dp),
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
                                modifier = Modifier.fillMaxWidth().height(50.dp),
                                style = if (liveTextOpen) RadbaButtonStyle.Filled else RadbaButtonStyle.Tonal,
                            )
                            FavoriteSlotsRow(viewModel, state)
                        }

                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            GlideDPad(
                                onDirection = { zone ->
                                    val code = when (zone) {
                                        DPadZone.UP -> 19
                                        DPadZone.DOWN -> 20
                                        DPadZone.LEFT -> 21
                                        DPadZone.RIGHT -> 22
                                        DPadZone.REST -> return@GlideDPad
                                    }
                                    viewModel.sendKey(code)
                                },
                                onOk = { viewModel.sendKey(23) },
                            )
                            RadbaButton(
                                text = stringResource(R.string.home_back),
                                onClick = { viewModel.sendKey(4) },
                                modifier = Modifier.width(184.dp).height(48.dp),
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

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        val nightActive = state.brightnessPct < 100 || state.warmPct > 0 ||
                            state.contrastPct != 100 || state.saturationPct != 100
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
}

/**
 * LG Magic Remote-inspired circular touch D-Pad:
 * - Seamless 4-way directional ring: sliding or pressing any direction fires immediately and repeats smoothly.
 * - Center OK disc acts as a REST deadzone during swipes/drags (never triggers OK when sliding across).
 * - Tapping & releasing inside the center disc without leaving it confirms OK.
 */
@Composable
private fun GlideDPad(
    onDirection: (DPadZone) -> Unit,
    onOk: () -> Unit,
) {
    val scheme = MaterialTheme.colorScheme
    val dark = isSystemInDarkTheme()
    val haptic = LocalHapticFeedback.current
    var activeZone by remember { mutableStateOf<DPadZone?>(null) }
    var padSize by remember { mutableStateOf(IntSize.Zero) }

    LaunchedEffect(activeZone) {
        val zone = activeZone
        if (zone != null && zone != DPadZone.REST) {
            onDirection(zone)
            delay(280L)
            while (isActive) {
                onDirection(zone)
                delay(85L)
            }
        }
    }

    fun zoneFor(pos: Offset, size: IntSize): DPadZone {
        if (size.width <= 0 || size.height <= 0) return DPadZone.REST
        val cx = size.width / 2f
        val cy = size.height / 2f
        val dx = pos.x - cx
        val dy = pos.y - cy
        val dist = hypot(dx, dy)
        val restRadius = minOf(size.width, size.height) * 0.20f
        if (dist <= restRadius) return DPadZone.REST
        return if (abs(dx) > abs(dy)) {
            if (dx < 0f) DPadZone.LEFT else DPadZone.RIGHT
        } else {
            if (dy < 0f) DPadZone.UP else DPadZone.DOWN
        }
    }

    val okScale by animateFloatAsState(
        targetValue = if (activeZone == DPadZone.REST) 0.92f else 1f,
        animationSpec = RadbaMotion.BouncySpring,
        label = "okScale",
    )
    val padScale by animateFloatAsState(
        targetValue = if (activeZone != null && activeZone != DPadZone.REST) 0.98f else 1f,
        animationSpec = RadbaMotion.SnappySpring,
        label = "padScale",
    )

    val upDesc = stringResource(R.string.home_key_up)
    val downDesc = stringResource(R.string.home_key_down)
    val leftDesc = stringResource(R.string.home_key_left)
    val rightDesc = stringResource(R.string.home_key_right)

    Box(
        modifier = Modifier
            .size(184.dp)
            .graphicsLayer { scaleX = padScale; scaleY = padScale }
            .liquidGlass(CircleShape, elevation = 12.dp)
            .onSizeChanged { padSize = it }
            .pointerInput(Unit) {
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false)
                    down.consume()
                    val startZone = zoneFor(down.position, padSize)
                    val startedInCenter = startZone == DPadZone.REST
                    var leftCenter = !startedInCenter
                    activeZone = startZone
                    if (startZone != DPadZone.REST) {
                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    }
                    while (true) {
                        val event = awaitPointerEvent(PointerEventPass.Initial)
                        val change = event.changes.firstOrNull { it.id == down.id } ?: break
                        if (change.pressed) {
                            change.consume()
                            val nextZone = zoneFor(change.position, padSize)
                            if (nextZone != DPadZone.REST) leftCenter = true
                            if (nextZone != activeZone) {
                                activeZone = nextZone
                                if (nextZone != DPadZone.REST) {
                                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                }
                            }
                        } else {
                            change.consume()
                            val releaseZone = zoneFor(change.position, padSize)
                            if (startedInCenter && !leftCenter && releaseZone == DPadZone.REST) {
                                haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                onOk()
                            }
                            activeZone = null
                            break
                        }
                    }
                }
            },
        contentAlignment = Alignment.Center,
    ) {
        val glowColor = scheme.primary.copy(alpha = if (dark) 0.34f else 0.24f)
        Canvas(modifier = Modifier.fillMaxSize()) {
            val zone = activeZone
            if (zone != null && zone != DPadZone.REST) {
                val center = when (zone) {
                    DPadZone.UP -> Offset(size.width / 2f, size.height * 0.18f)
                    DPadZone.DOWN -> Offset(size.width / 2f, size.height * 0.82f)
                    DPadZone.LEFT -> Offset(size.width * 0.18f, size.height / 2f)
                    DPadZone.RIGHT -> Offset(size.width * 0.82f, size.height / 2f)
                    DPadZone.REST -> Offset.Zero
                }
                drawCircle(
                    brush = Brush.radialGradient(
                        colors = listOf(glowColor, Color.Transparent),
                        center = center,
                        radius = size.minDimension * 0.38f,
                    ),
                    radius = size.minDimension * 0.38f,
                    center = center,
                )
            }
        }

        Icon(
            imageVector = Icons.Filled.KeyboardArrowUp,
            contentDescription = upDesc,
            tint = if (activeZone == DPadZone.UP) scheme.primary else scheme.onSurfaceVariant,
            modifier = Modifier
                .align(Alignment.TopCenter)
                .padding(top = 14.dp)
                .size(28.dp)
                .semantics {
                    role = Role.Button
                    onClick { onDirection(DPadZone.UP); true }
                },
        )
        Icon(
            imageVector = Icons.Filled.KeyboardArrowDown,
            contentDescription = downDesc,
            tint = if (activeZone == DPadZone.DOWN) scheme.primary else scheme.onSurfaceVariant,
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .padding(bottom = 14.dp)
                .size(28.dp)
                .semantics {
                    role = Role.Button
                    onClick { onDirection(DPadZone.DOWN); true }
                },
        )
        Icon(
            imageVector = Icons.AutoMirrored.Filled.KeyboardArrowLeft,
            contentDescription = leftDesc,
            tint = if (activeZone == DPadZone.LEFT) scheme.primary else scheme.onSurfaceVariant,
            modifier = Modifier
                .align(Alignment.CenterStart)
                .padding(start = 14.dp)
                .size(28.dp)
                .semantics {
                    role = Role.Button
                    onClick { onDirection(DPadZone.LEFT); true }
                },
        )
        Icon(
            imageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight,
            contentDescription = rightDesc,
            tint = if (activeZone == DPadZone.RIGHT) scheme.primary else scheme.onSurfaceVariant,
            modifier = Modifier
                .align(Alignment.CenterEnd)
                .padding(end = 14.dp)
                .size(28.dp)
                .semantics {
                    role = Role.Button
                    onClick { onDirection(DPadZone.RIGHT); true }
                },
        )

        val okBg = if (activeZone == DPadZone.REST) scheme.primaryContainer else scheme.primary
        val okFg = if (activeZone == DPadZone.REST) scheme.onPrimaryContainer else scheme.onPrimary
        val okLabel = stringResource(R.string.dpad_ok)
        Box(
            modifier = Modifier
                .size(66.dp)
                .graphicsLayer { scaleX = okScale; scaleY = okScale }
                .shadow(8.dp, CircleShape, ambientColor = scheme.primary.copy(alpha = 0.3f))
                .clip(CircleShape)
                .background(okBg)
                .border(1.dp, Color.White.copy(alpha = 0.35f), CircleShape)
                .semantics {
                    role = Role.Button
                    contentDescription = okLabel
                    onClick { onOk(); true }
                },
            contentAlignment = Alignment.Center,
        ) {
            Text(
                text = okLabel,
                color = okFg,
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold,
            )
        }
    }
}

@Composable
private fun FavoriteSlotsRow(viewModel: MainViewModel, state: MainViewModel.UiState) {
    val ordered = state.favorites
    if (ordered.isEmpty()) {
        Box(modifier = Modifier.fillMaxWidth().height(50.dp))
        return
    }
    val byPkg = state.apps.associateBy { it.packageName }
    val apps = ordered.mapNotNull { byPkg[it] }.take(2)
    if (apps.isEmpty() && state.appsLoaded) {
        Box(modifier = Modifier.fillMaxWidth().height(50.dp))
        return
    }
    if (apps.size == 1) {
        FavoriteSlotButton(viewModel, apps[0], Modifier.fillMaxWidth())
    } else if (apps.size >= 2) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            apps.forEach { FavoriteSlotButton(viewModel, it, Modifier.weight(1f)) }
        }
    } else {
        val placeholders = ordered.take(2).map { pkg -> AppInfo(pkg, "", appTitle(pkg)) }
        if (placeholders.size == 1) {
            FavoriteSlotButton(viewModel, placeholders[0], Modifier.fillMaxWidth(), enabled = false)
        } else {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                placeholders.forEach {
                    FavoriteSlotButton(viewModel, it, Modifier.weight(1f), enabled = false)
                }
            }
        }
    }
}

@Composable
private fun FavoriteSlotButton(
    viewModel: MainViewModel,
    app: AppInfo,
    modifier: Modifier,
    enabled: Boolean = true,
) {
    val openDesc = stringResource(R.string.home_favorite_open, app.title)
    val scheme = MaterialTheme.colorScheme
    val dark = isSystemInDarkTheme()
    val colors = remember(app.icon, scheme, dark) { appShortcutColors(app.icon, scheme, dark) }
    val container by animateColorAsState(colors.container, label = "favContainer")
    val content by animateColorAsState(colors.content, label = "favContent")
    FilledTonalButton(
        onClick = { viewModel.launchApp(app) },
        enabled = enabled,
        modifier = modifier.height(50.dp).semantics { contentDescription = openDesc },
        shape = RoundedCornerShape(16.dp),
        contentPadding = PaddingValues(horizontal = 10.dp),
        colors = androidx.compose.material3.ButtonDefaults.filledTonalButtonColors(
            containerColor = container,
            contentColor = content,
        ),
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier.fillMaxWidth(),
        ) {
            AppIcon(app.title, app.packageName, app.icon, 26.dp)
            FitText(
                text = app.title,
                style = MaterialTheme.typography.labelLarge,
                modifier = Modifier.weight(1f),
            )
        }
    }
}

@Composable
private fun RepeatIconButton(
    desc: String,
    modifier: Modifier = Modifier,
    onAction: () -> Unit,
    content: @Composable () -> Unit,
) {
    var pressed by remember { mutableStateOf(false) }
    val repeatHaptic = LocalHapticFeedback.current
    LaunchedEffect(pressed) {
        if (pressed) {
            onAction()
            delay(380L)
            while (isActive) {
                onAction()
                delay(90L)
            }
        }
    }
    Box(
        modifier = modifier
            .clip(CircleShape)
            .background(MaterialTheme.colorScheme.secondaryContainer)
            .semantics {
                role = Role.Button
                contentDescription = desc
                onClick {
                    onAction()
                    true
                }
            }
            .pointerInput(Unit) {
                detectTapGestures(
                    onPress = {
                        pressed = true
                        repeatHaptic.performHapticFeedback(HapticFeedbackType.LongPress)
                        tryAwaitRelease()
                        pressed = false
                    },
                )
            },
        contentAlignment = Alignment.Center,
    ) {
        content()
    }
}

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
    val sliderHaptic = LocalHapticFeedback.current
    var lastWhole by remember { mutableIntStateOf(value.roundToInt()) }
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
        RepeatIconButton(
            desc = minusDesc,
            modifier = Modifier.size(44.dp),
            onAction = onMinus,
        ) {
            Icon(
                painter = painterResource(R.drawable.ic_remove),
                contentDescription = null,
                modifier = Modifier.size(22.dp),
            )
        }
        Slider(
            value = value.coerceIn(range),
            onValueChange = { newValue ->
                val whole = newValue.roundToInt()
                if (whole != lastWhole) {
                    lastWhole = whole
                    sliderHaptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                }
                onChange(newValue.coerceIn(range))
            },
            modifier = Modifier.weight(1f),
            valueRange = range,
            colors = sliderColors ?: SliderDefaults.colors(),
        )
        RepeatIconButton(
            desc = plusDesc,
            modifier = Modifier.size(44.dp),
            onAction = onPlus,
        ) {
            Icon(
                painter = painterResource(R.drawable.ic_add),
                contentDescription = null,
                modifier = Modifier.size(22.dp),
            )
        }
        FitText(
            text = percentText,
            style = MaterialTheme.typography.bodyMedium,
            fontWeight = FontWeight.SemiBold,
            modifier = Modifier.width(46.dp),
            textAlign = TextAlign.End,
        )
    }
}
