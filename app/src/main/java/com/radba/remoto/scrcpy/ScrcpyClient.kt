package com.radba.remoto.scrcpy

import android.content.Context
import android.media.MediaCodec
import android.os.SystemClock
import android.view.Surface
import com.radba.remoto.R
import com.radba.remoto.adb.AdbManager
import com.radba.remoto.data.MirrorStats
import com.radba.remoto.data.Prefs
import com.radba.remoto.util.VideoTier
import com.radba.remoto.util.WARM_TIER
import com.radba.remoto.util.VIDEO_TIERS
import com.radba.remoto.util.encoderPlan
import io.github.muntashirakon.adb.AdbStream
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.asCoroutineDispatcher
import kotlinx.coroutines.cancel
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.io.ByteArrayOutputStream
import java.io.Closeable
import java.io.File
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.charset.StandardCharsets
import java.security.MessageDigest
import java.util.Locale
import java.util.UUID
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicLong
import kotlin.coroutines.CoroutineContext
import kotlin.math.min

enum class MirrorState { OFF, STARTING, ON }

/**
 * Native scrcpy 2.7 client: the server jar is pushed over ADB and all video /
 * control traffic uses ADB streams (no `adb forward`, no adb binary, no ffmpeg).
 */
class ScrcpyClient(
    context: Context,
    private val adb: AdbManager,
    private val prefsProvider: () -> Prefs,
) : Closeable {
    private val appContext = context.applicationContext

    val state = MutableStateFlow(MirrorState.OFF)
    val error = MutableStateFlow("")
    val surfaceReady = MutableStateFlow(false)
    val activeEncoder = MutableStateFlow("")
    val deviceSize = MutableStateFlow(0 to 0)
    val serverFps = MutableStateFlow(0)
    val mirrorStats = MutableStateFlow(MirrorStats())

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    @Volatile private var tierIndex = 0

    /** -1 = automatic adaptation; >= 0 pins VIDEO_TIERS[tierPin]. */
    @Volatile private var tierPin = -1

    /** Warm background mode: light low-fps tier kept alive off the Home tab. */
    @Volatile private var warmMode = false

    @Volatile private var cachedEncoder: String? = null

    @Volatile private var cachedSoftwareEncoder = false

    @Volatile private var hasCachedEncoder = false

    @Volatile private var cachedEncoderHost: String? = null

    @Volatile var onProfileSucceeded: ((host: String, encoderKey: String, software: Boolean, tierIndex: Int) -> Unit)? = null

    @Volatile private var jarPushedHost: String? = null

    @Volatile private var lastPacketAtMs = 0L

    @Volatile private var pipeMs = 0.0

    @Volatile private var lastAdaptMs = 0L

    @Volatile private var lowSinceMs = 0L

    @Volatile private var goodSinceMs = 0L

    private val generation = AtomicInteger(0)

    @Volatile private var ready = false

    @Volatile private var serverEnded = false

    @Volatile private var rootFixesHost: String? = null

    @Volatile private var viewWidth = 0

    @Volatile private var viewHeight = 0

    @Volatile private var surfaceRef: Surface? = null

    @Volatile private var serverStream: AdbStream? = null
    @Volatile private var videoStream: AdbStream? = null
    @Volatile private var controlStream: AdbStream? = null
    @Volatile private var serverJob: Job? = null
    @Volatile private var videoJob: Job? = null
    @Volatile private var controlJob: Job? = null
    @Volatile private var controlScope: CoroutineScope? = null
    @Volatile private var controlExecutor: ExecutorService? = null
    @Volatile private var controlChannel = Channel<ByteArray>(CONTROL_QUEUE_CAPACITY)
    @Volatile private var decoder: VideoDecoder? = null

    private val logLock = Any()
    private val serverLog = StringBuilder()
    private val jarLock = Mutex()
    private val lifecycleMutex = Mutex()
    private val ctlMutex = Mutex()

    @Volatile private var displayOff = false

    fun attachSurface(surface: Surface?) {
        decoder?.attachSurface(surface)
        surfaceRef = surface
        surfaceReady.value = surface != null
    }

    /** Keep scrcpy from waking a display that the app intentionally blacked out. */
    fun setDisplayOff(off: Boolean) {
        displayOff = off
    }

    fun setViewSize(width: Int, height: Int) {
        viewWidth = width.coerceAtLeast(0)
        viewHeight = height.coerceAtLeast(0)
    }

    /** Maps centered aspect-fit view coordinates into device pixel coordinates. */
    fun screenToDevice(x: Float, y: Float): Pair<Int, Int> {
        val (deviceW, deviceH) = deviceSize.value
        if (deviceW <= 0 || deviceH <= 0 || viewWidth <= 0 || viewHeight <= 0) return 0 to 0
        val scale = min(viewWidth.toFloat() / deviceW, viewHeight.toFloat() / deviceH)
        if (scale <= 0f || scale.isNaN() || scale.isInfinite()) return 0 to 0
        val renderedW = deviceW * scale
        val renderedH = deviceH * scale
        val left = (viewWidth - renderedW) / 2f
        val top = (viewHeight - renderedH) / 2f
        val px = ((x - left) / scale).toInt().coerceIn(0, deviceW - 1)
        val py = ((y - top) / scale).toInt().coerceIn(0, deviceH - 1)
        return px to py
    }

    suspend fun start(onProgress: ((String) -> Unit)? = null): Boolean =
        lifecycleMutex.withLock { startLocked(onProgress) }

    private suspend fun startLocked(onProgress: ((String) -> Unit)? = null): Boolean {
        if (state.value == MirrorState.STARTING) return false
        if (state.value == MirrorState.ON && isReady()) return true

        val token = generation.incrementAndGet()
        teardown()
        state.value = MirrorState.STARTING
        error.value = ""

        return try {
            onProgress?.invoke(appContext.getString(R.string.mirror_preparing))
            val prefs = prefsProvider()
            prepareAndPushJar(onProgress)

            // Slice 0: no automatic projector-side overlay/media fixes on mirror start.
            // The manual "Fix video" toggle applies overlay fixes explicitly from settings.

            val plan = effectiveEncoderPlan()
            val tier = currentTier()
            var lastReason = appContext.getString(R.string.mirror_start_failed)

            for ((index, candidate) in plan.withIndex()) {
                if (token != generation.get()) return false
                val (encoder, software) = candidate
                serverFps.value = tier.maxFps
                onProgress?.invoke(
                    appContext.getString(R.string.mirror_attempt, appContext.getString(tier.nameRes), index + 1, plan.size, encoder ?: appContext.getString(R.string.mirror_hardware_default)),
                )
                try {
                    val launched = withTimeoutOrNull(SESSION_START_TIMEOUT_MS) {
                        adb.withCritical {
                            launchSession(token, tier, encoder, software, onProgress)
                            true
                        }
                    }
                    if (launched != true) throw IOException(appContext.getString(R.string.mirror_session_timeout))
                    if (token != generation.get()) return false
                    cachedEncoder = encoder
                    cachedSoftwareEncoder = software
                    hasCachedEncoder = true
                    cachedEncoderHost = adb.host.value
                    activeEncoder.value = encoder ?: appContext.getString(R.string.mirror_hardware_default)
                    onProfileSucceeded?.invoke(
                        adb.host.value,
                        encoder ?: DEFAULT_ENCODER_KEY,
                        software,
                        tierIndex,
                    )
                    error.value = ""
                    state.value = MirrorState.ON
                    return true
                } catch (t: Throwable) {
                    if (token != generation.get()) return false
                    if (t is CancellationException) {
                        state.value = MirrorState.OFF
                        return false
                    }
                    lastReason = describe(t)
                    onProgress?.invoke(lastReason)
                    // A failed session may mean a stale pushed jar; force a re-push next time.
                    jarPushedHost = null
                    teardown()
                    if (index < plan.lastIndex) delay(150L)
                }
            }
            if (token == generation.get()) {
                error.value = lastReason
                state.value = MirrorState.OFF
            }
            false
        } catch (t: Throwable) {
            if (token == generation.get()) {
                if (t !is CancellationException) error.value = describe(t)
                state.value = MirrorState.OFF
            }
            false
        }
    }

    fun stop() {
        // Non-blocking: callable from the main thread (activity stop).
        // The generation bump invalidates any in-flight start immediately;
        // the actual teardown runs serialized on IO and is skipped if a
        // newer start has already taken over.
        val token = generation.incrementAndGet()
        ready = false
        state.value = MirrorState.OFF
        scope.launch(Dispatchers.IO) {
            lifecycleMutex.withLock {
                if (generation.get() == token) teardown()
            }
        }
    }

    fun isReady(): Boolean {
        if (state.value != MirrorState.ON || !ready) return false
        val video = videoStream ?: return false
        val control = controlStream ?: return false
        return !video.isClosed && !control.isClosed && controlJob?.isActive == true
    }

    fun lastPacketAgeMs(): Long {
        val last = lastPacketAtMs
        return if (last <= 0L) -1L else (SystemClock.elapsedRealtime() - last).coerceAtLeast(0L)
    }

    /** Decoder failures that happen after the stream is considered active. */
    fun decoderError(): String = decoder?.error?.value.orEmpty()

    fun currentTier(): VideoTier = when {
        warmMode -> WARM_TIER
        tierPin >= 0 -> VIDEO_TIERS[tierPin.coerceIn(VIDEO_TIERS.indices)]
        else -> VIDEO_TIERS[tierIndex.coerceIn(VIDEO_TIERS.indices)]
    }

    fun setTierPin(pin: Int) {
        tierPin = pin.coerceIn(-1, VIDEO_TIERS.lastIndex)
        if (tierPin >= 0) tierIndex = tierPin
        mirrorStats.value = MirrorStats(
            fps = mirrorStats.value.fps,
            pipeMs = mirrorStats.value.pipeMs,
            tier = tierIndex,
            tierName = appContext.getString(currentTier().nameRes),
        )
    }

    fun setWarmMode(warm: Boolean) {
        warmMode = warm
        mirrorStats.value = MirrorStats(
            fps = mirrorStats.value.fps,
            pipeMs = mirrorStats.value.pipeMs,
            tier = tierIndex,
            tierName = appContext.getString(currentTier().nameRes),
        )
    }

    fun isWarmMode(): Boolean = warmMode

    fun applySavedProfile(host: String, encoderKey: String, software: Boolean, savedTierIndex: Int) {
        if (host.isBlank() || encoderKey.isBlank()) return
        if (!hasCachedEncoder || cachedEncoderHost != host) {
            cachedEncoderHost = host
            cachedEncoder = if (encoderKey == DEFAULT_ENCODER_KEY) null else encoderKey
            cachedSoftwareEncoder = software
            hasCachedEncoder = true
            if (tierPin < 0) {
                tierIndex = savedTierIndex.coerceIn(VIDEO_TIERS.indices)
            }
        }
    }

    /** Last encoder that actually started a session goes first, per host. */
    private fun effectiveEncoderPlan(): List<Pair<String?, Boolean>> {
        val base = encoderPlan()
        if (!hasCachedEncoder || cachedEncoderHost != adb.host.value) return base
        val first = cachedEncoder to cachedSoftwareEncoder
        return listOf(first) + base.filter { it != first }
    }

    fun resetTier() {
        tierIndex = if (tierPin >= 0) tierPin else 0
        mirrorStats.value = MirrorStats(0, 0, tierIndex, appContext.getString(currentTier().nameRes))
    }

    /** Called when ADB goes offline so root fixes are rechecked on the next connection. */
    fun resetRootFixes() {
        rootFixesHost = null
    }

    /**
     * Refreshes the FPS/latency counters without touching the adaptive tier.
     * Cheap enough to call every few seconds from any tab.
     */
    fun refreshStats() {
        val decoder = decoder ?: return
        if (!surfaceReady.value) return
        val fps = decoder.fps(1_500L)
        val lag = decoder.lagMs().toDouble()
        pipeMs = if (pipeMs == 0.0) lag else pipeMs * 0.8 + lag * 0.2
        val tier = currentTier()
        mirrorStats.value = MirrorStats(
            fps = fps.toInt(),
            pipeMs = pipeMs.toInt(),
            tier = tierIndex,
            tierName = appContext.getString(tier.nameRes),
        )
    }

    /**
     * Mirrors the adaptive logic of RADB 0.2: downgrade after sustained stalls,
     * upgrade only after a long stable period. Returns -1/down, +1/up, 0/no change.
     */
    fun checkNetworkAdapt(): Int {
        if (warmMode || tierPin >= 0) return 0
        val decoder = decoder ?: return 0
        refreshStats()
        val fps = decoder.fps(1_500L)
        if (!isReady()) return 0
        if (!surfaceReady.value) {
            // No TextureView attached: frame timestamps are intentionally idle,
            // so freeze both adaptation timers until the surface comes back.
            lowSinceMs = 0L
            goodSinceMs = 0L
            return 0
        }
        val now = SystemClock.elapsedRealtime()
        if (now - lastAdaptMs < ADAPT_COOLDOWN_MS) return 0

        val rendered = decoder.lastRenderedAt()
        val stall = lastPacketAtMs > 0L && rendered > 0L &&
            (lastPacketAtMs - rendered) > STALL_MS && (now - lastPacketAtMs) < 2_000L
        val highLatency = pipeMs > 120.0 && rendered > 0L && (now - rendered) < 1_000L

        if (stall || highLatency) {
            if (lowSinceMs == 0L) {
                lowSinceMs = now
            } else if (now - lowSinceMs >= 10_000L && tierIndex < VIDEO_TIERS.lastIndex) {
                tierIndex++
                lastAdaptMs = now
                lowSinceMs = 0L
                goodSinceMs = 0L
                return -1
            }
        } else {
            lowSinceMs = 0L
            if (tierIndex > 0 && fps >= 28f && pipeMs < 20.0) {
                if (goodSinceMs == 0L) {
                    goodSinceMs = now
                } else if (now - goodSinceMs >= 25_000L) {
                    tierIndex--
                    lastAdaptMs = now
                    goodSinceMs = 0L
                    return 1
                }
            } else if (fps >= 2f) {
                goodSinceMs = 0L
            }
        }
        return 0
    }

    fun sendKey(code: Int): Boolean {
        if (!canSend()) return false
        val packet = ByteArray(KEY_EVENT_BYTES * 2)
        val buffer = ByteBuffer.wrap(packet).order(ByteOrder.BIG_ENDIAN)
        appendKey(buffer, code, ACTION_DOWN)
        appendKey(buffer, code, ACTION_UP)
        return enqueue(packet)
    }

    fun sendKeys(codes: List<Int>): Boolean {
        if (!canSend() || codes.isEmpty()) return false
        val packet = ByteArray(codes.size * KEY_EVENT_BYTES * 2)
        val buffer = ByteBuffer.wrap(packet).order(ByteOrder.BIG_ENDIAN)
        codes.forEach { code ->
            appendKey(buffer, code, ACTION_DOWN)
            appendKey(buffer, code, ACTION_UP)
        }
        return enqueue(packet)
    }

    fun sendText(text: String): Boolean {
        if (!canSend()) return false
        var sent = false
        for (bytes in utf8Chunks(text, MAX_TEXT_BYTES)) {
            val buffer = ByteBuffer.allocate(5 + bytes.size).order(ByteOrder.BIG_ENDIAN)
            buffer.put(TYPE_TEXT.toByte())
            buffer.putInt(bytes.size)
            buffer.put(bytes)
            sent = enqueue(buffer.array()) || sent
        }
        return sent
    }

    fun sendTouch(action: Int, x: Int, y: Int): Boolean {
        if (!isReady()) return false
        val (deviceW, deviceH) = deviceSize.value
        val width = deviceW.coerceAtLeast(1)
        val height = deviceH.coerceAtLeast(1)
        val px = x.coerceIn(0, width - 1)
        val py = y.coerceIn(0, height - 1)
        val downOrMove = action == ACTION_DOWN || action == ACTION_MOVE
        // scrcpy 2.7 inject-touch: type,action,pointerId,px,py,w,h,pressure(u16fp),actionButton,buttons
        val pressure = if (downOrMove) 0xFFFF else 0
        val actionButton = if (action == ACTION_DOWN || action == ACTION_UP) AMOTION_BUTTON_PRIMARY else 0
        val buttons = if (downOrMove) AMOTION_BUTTON_PRIMARY else 0
        val packet = ByteArray(32)
        val buffer = ByteBuffer.wrap(packet).order(ByteOrder.BIG_ENDIAN)
        buffer.put(TYPE_TOUCH.toByte())
        buffer.put(action.toByte())
        buffer.putLong(POINTER_ID_GENERIC_FINGER)
        buffer.putInt(px)
        buffer.putInt(py)
        buffer.putShort(width.coerceAtMost(65_535).toShort())
        buffer.putShort(height.coerceAtMost(65_535).toShort())
        buffer.putShort(pressure.toShort())
        buffer.putInt(actionButton)
        buffer.putInt(buttons)
        return enqueue(packet)
    }

    fun setDisplayPower(on: Boolean): Boolean {
        if (!canSend()) return false
        val buffer = ByteBuffer.allocate(2).order(ByteOrder.BIG_ENDIAN)
        buffer.put(TYPE_POWER.toByte())
        buffer.put((if (on) POWER_MODE_NORMAL else POWER_MODE_OFF).toByte())
        return enqueue(buffer.array())
    }

    override fun close() {
        val token = generation.incrementAndGet()
        val ctlToken = ctlGeneration.incrementAndGet()
        ready = false
        ctlReady = false
        state.value = MirrorState.OFF
        Thread({
            runBlocking {
                lifecycleMutex.withLock {
                    if (generation.get() == token) teardown()
                }
                ctlMutex.withLock {
                    if (ctlGeneration.get() == ctlToken) teardownControl()
                }
            }
            runCatching { ctlExecutor.shutdownNow() }
            scope.cancel()
        }, "scrcpy-close").apply { isDaemon = true; start() }
    }

    // ------------------------------------------------------------------
    // Session setup
    // ------------------------------------------------------------------

    private suspend fun launchSession(
        token: Int,
        tier: VideoTier,
        encoder: String?,
        software: Boolean,
        onProgress: ((String) -> Unit)?,
    ) {
        lastPacketAtMs = 0L
        pipeMs = 0.0
        lastAdaptMs = SystemClock.elapsedRealtime()
        lowSinceMs = 0L
        goodSinceMs = 0L
        mirrorStats.value = MirrorStats(0, 0, tierIndex, appContext.getString(tier.nameRes))
        // scrcpy parses scid with Integer.parseInt(value, 16), so it must be a
        // positive 31-bit value. Derive both the command and the socket name
        // from the same number so they always match.
        val scidValue = (UUID.randomUUID().mostSignificantBits and 0x7fff_ffffL).toInt()
        val scid = "%08x".format(scidValue)
        val command = buildServerCommand(tier, encoder, scid)
        synchronized(logLock) { serverLog.setLength(0) }
        serverEnded = false
        ready = false

        adb.shell("pkill -f 'com.genymobile.scrcpy.Serve[r].* video=true' 2>/dev/null; echo ok", 8_000L)
        onProgress?.invoke(appContext.getString(R.string.mirror_starting_server))
        val shell = withContext(Dispatchers.IO) { adb.openStream("shell:$command") }
        serverStream = shell
        serverJob = scope.launch(Dispatchers.IO) {
            val buffer = ByteArray(8192)
            try {
                while (isActive && token == generation.get() && !shell.isClosed) {
                    val count = shell.read(buffer, 0, buffer.size)
                    if (count <= 0) break
                    synchronized(logLock) {
                        serverLog.append(String(buffer, 0, count, StandardCharsets.UTF_8))
                        if (serverLog.length > MAX_LOG_CHARS) {
                            serverLog.delete(0, serverLog.length - MAX_LOG_CHARS)
                        }
                    }
                }
            } catch (_: Throwable) {
                // server output is diagnostic only
            } finally {
                if (token == generation.get()) serverEnded = true
            }
        }

        onProgress?.invoke(appContext.getString(R.string.mirror_connecting_streams))
        val streams = openStreams(scid, token, onProgress)
        videoStream = streams.first
        controlStream = streams.second
        ensureControlWriter()

        val (width, height) = deviceSize.value
        val videoDecoder = VideoDecoder()
        decoder = videoDecoder
        videoDecoder.configure(surfaceRef, width, height, softwareDecoder = software)
        videoJob = scope.launch(Dispatchers.IO) { readVideo(token, streams.first, videoDecoder) }

        // A surface can legitimately arrive during auto-start. Accept a decoded
        // frame only while no surface exists; once a surface is ready, require
        // an actual render to the current TextureView.
        val decoded = withTimeoutOrNull(FIRST_FRAME_TIMEOUT_MS) {
            combine(
                videoDecoder.configured,
                videoDecoder.frameReceived,
                videoDecoder.firstFrame,
                videoDecoder.error,
                surfaceReady,
            ) { configured, frame, rendered, decoderError, readySurface ->
                when {
                    decoderError.isNotBlank() -> -1
                    configured && frame && (!readySurface || rendered) -> 1
                    else -> 0
                }
            }.first { it != 0 }
        }
        if (decoded != 1) {
            val detail = videoDecoder.error.value.ifBlank { appContext.getString(R.string.mirror_no_frame) }
            throw IOException(appContext.getString(R.string.mirror_decoder_failed, detail))
        }
    }

    private suspend fun openStreams(
        scid: String,
        token: Int,
        onProgress: ((String) -> Unit)?,
    ): Pair<AdbStream, AdbStream> = withContext(Dispatchers.IO) {
        val destination = "localabstract:scrcpy_$scid"
        val deadline = System.currentTimeMillis() + STREAM_TIMEOUT_MS
        fun remaining(): Long = (deadline - System.currentTimeMillis()).coerceAtLeast(1L)
        fun serverGone(): Boolean = serverEnded || serverStream?.isClosed == true
        var video: AdbStream? = null
        var control: AdbStream? = null
        try {
            while (video == null && System.currentTimeMillis() < deadline) {
                checkGeneration(token)
                if (serverGone()) throw IOException(appContext.getString(R.string.mirror_server_ended_before_video))
                try {
                    video = adb.openStream(destination)
                } catch (t: Throwable) {
                    if (t is CancellationException) throw t
                    delay(80L)
                }
            }
            val videoStream = video ?: throw IOException(appContext.getString(R.string.mirror_video_stream_timeout))

            // scrcpy sends one dummy byte on accept so connection errors surface here.
            val dummy = ByteArray(1)
            val dummyRead = withStreamGuard(videoStream, remaining()) {
                readFully(videoStream, dummy, 0, 1, token)
            }
            if (dummyRead == null) throw IOException(appContext.getString(R.string.mirror_video_handshake_timeout))
            onProgress?.invoke(appContext.getString(R.string.mirror_video_connected))

            while (control == null && System.currentTimeMillis() < deadline) {
                checkGeneration(token)
                if (serverGone()) throw IOException(appContext.getString(R.string.mirror_server_ended_before_control))
                try {
                    control = adb.openStream(destination)
                } catch (t: Throwable) {
                    if (t is CancellationException) throw t
                    delay(80L)
                }
            }
            val controlStream = control ?: throw IOException(appContext.getString(R.string.mirror_control_stream_timeout))

            // Layout on the video socket: 64-byte device name, then the
            // 12-byte codec header (codecId/width/height), all big endian.
            // Device.getDeviceName() is Build.MODEL, so the name is only
            // NUL-padded up to 64 bytes; the codec id starts at offset 64.
            val meta = ByteArray(76)
            val metaRead = withStreamGuard(videoStream, remaining()) {
                readFully(videoStream, meta, 0, meta.size, token)
            }
            if (metaRead == null) throw IOException(appContext.getString(R.string.mirror_metadata_timeout))
            val buffer = ByteBuffer.wrap(meta).order(ByteOrder.BIG_ENDIAN)
            val codecId = buffer.getInt(64)
            if (codecId == 0) throw IOException(appContext.getString(R.string.mirror_video_disabled))
            if (codecId != H264_FOURCC) {
                throw IOException(appContext.getString(R.string.mirror_unexpected_codec, codecId.toString(16)))
            }
            val width = buffer.getInt(68)
            val height = buffer.getInt(72)
            if (width <= 0 || height <= 0) {
                throw IOException(appContext.getString(R.string.mirror_invalid_dimensions, width, height))
            }
            deviceSize.value = width to height
            onProgress?.invoke(appContext.getString(R.string.mirror_video_ready, width, height))
            ready = true
            videoStream to controlStream
        } catch (t: Throwable) {
            closeStream(video)
            closeStream(control)
            throw t
        }
    }

    private suspend fun readVideo(token: Int, stream: AdbStream, videoDecoder: VideoDecoder) =
        withContext(Dispatchers.IO) {
            val header = ByteArray(12)
            val reader = ByteBuffer.wrap(header).order(ByteOrder.BIG_ENDIAN)
            // One watchdog for the whole stream instead of a scope + coroutine
            // per frame: at 60 FPS the per-frame guards were a real cost.
            val lastProgress = AtomicLong(SystemClock.elapsedRealtime())
            val watchdog = scope.launch(Dispatchers.IO) {
                while (isActive && token == generation.get() && !stream.isClosed) {
                    delay(1_000L)
                    if (SystemClock.elapsedRealtime() - lastProgress.get() > VIDEO_READ_TIMEOUT_MS) {
                        closeStream(stream)
                        return@launch
                    }
                }
            }
            try {
                while (isActive && token == generation.get() && !stream.isClosed) {
                    readFully(stream, header, 0, header.size, token, lastProgress)
                    val packedPts = reader.getLong(0)
                    val size = reader.getInt(8)
                    if (size <= 0 || size > MAX_PACKET_SIZE) {
                        throw IOException(appContext.getString(R.string.mirror_invalid_packet, size))
                    }
                    val payload = ByteArray(size)
                    readFully(stream, payload, 0, size, token, lastProgress)
                    lastPacketAtMs = SystemClock.elapsedRealtime()
                    val flags = when {
                        packedPts and CONFIG_FLAG != 0L -> MediaCodec.BUFFER_FLAG_CODEC_CONFIG
                        packedPts and KEY_FLAG != 0L -> MediaCodec.BUFFER_FLAG_KEY_FRAME
                        else -> 0
                    }
                    videoDecoder.feed(payload, flags, packedPts and PTS_MASK)
                }
            } catch (t: Throwable) {
                if (token == generation.get() && t !is CancellationException) {
                    error.value = appContext.getString(R.string.mirror_video_interrupted, t.message ?: t::class.java.simpleName)
                    stop()
                }
            } finally {
                watchdog.cancel()
            }
        }

    /** AdbStream.read() blocks in Object.wait(); close the stream to actually release it. */
    private suspend fun <T> withStreamGuard(
        stream: AdbStream,
        timeoutMs: Long,
        block: suspend () -> T,
    ): T? = withContext(Dispatchers.IO) {
        val budget = timeoutMs.coerceAtLeast(1L)
        val finished = CompletableDeferred<Unit>()
        val expired = AtomicBoolean(false)
        val watchdogScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        val watchdog = watchdogScope.launch {
            delay(budget)
            if (!finished.isCompleted) {
                expired.set(true)
                closeStream(stream)
            }
        }
        try {
            val value = block()
            if (expired.get()) null else value
        } catch (t: Throwable) {
            if (t is CancellationException) throw t
            if (expired.get()) null else throw t
        } finally {
            finished.complete(Unit)
            watchdog.cancel()
            watchdogScope.cancel()
        }
    }

    private fun readFully(
        stream: AdbStream,
        buffer: ByteArray,
        offset: Int,
        length: Int,
        token: Int,
        progress: AtomicLong? = null,
    ) {
        var done = 0
        while (done < length) {
            checkGeneration(token)
            if (stream.isClosed) throw IOException(appContext.getString(R.string.mirror_video_stream_closed))
            val count = stream.read(buffer, offset + done, length - done)
            if (count <= 0) throw IOException(appContext.getString(R.string.mirror_video_stream_closed))
            done += count
            progress?.set(SystemClock.elapsedRealtime())
        }
    }

    private fun checkGeneration(token: Int) {
        if (token != generation.get()) throw CancellationException("espelhamento interrompido")
    }

    // ------------------------------------------------------------------
    // Control channel
    // ------------------------------------------------------------------

    private fun ensureControlWriter() {
        if (controlJob?.isActive == true) return
        if (controlChannel.isClosedForSend) controlChannel = Channel(CONTROL_QUEUE_CAPACITY)
        val executor = Executors.newSingleThreadExecutor { runnable ->
            Thread(runnable, "scrcpy-control").apply { isDaemon = true }
        }
        controlExecutor = executor
        val writerScope = CoroutineScope(SupervisorJob() + executor.asCoroutineDispatcher())
        controlScope = writerScope
        controlJob = writerScope.launch {
            for (packet in controlChannel) {
                val stream = controlStream
                if (stream == null || stream.isClosed) continue
                try {
                    stream.write(packet, 0, packet.size)
                    if (controlChannel.isEmpty) stream.flush()
                } catch (_: Throwable) {
                    // a reconnect replaces the stream; queued packets are best effort
                }
            }
        }
    }

    private fun enqueue(packet: ByteArray): Boolean {
        if (!isReady()) return enqueueControl(packet)
        val channel = controlChannel
        if (channel.isClosedForSend) return false
        return channel.trySend(packet).isSuccess
    }

    private fun appendKey(buffer: ByteBuffer, code: Int, action: Int) {
        buffer.put(TYPE_KEY.toByte())
        buffer.put(action.toByte())
        buffer.putInt(code)
        buffer.putInt(0)
        buffer.putInt(0)
    }

    private fun utf8Chunks(text: String, maxBytes: Int): List<ByteArray> {
        val chunks = mutableListOf<ByteArray>()
        var output = ByteArrayOutputStream()
        var index = 0
        while (index < text.length) {
            val current = text[index]
            val charLength = if (Character.isHighSurrogate(current) &&
                index + 1 < text.length && Character.isLowSurrogate(text[index + 1])
            ) 2 else 1
            val encoded = text.substring(index, index + charLength).toByteArray(StandardCharsets.UTF_8)
            if (output.size() + encoded.size > maxBytes && output.size() > 0) {
                chunks.add(output.toByteArray())
                output = ByteArrayOutputStream()
            }
            if (encoded.size <= maxBytes) {
                output.write(encoded, 0, encoded.size)
            }
            index += charLength
        }
        if (output.size() > 0) chunks.add(output.toByteArray())
        return chunks
    }

    // ------------------------------------------------------------------
    // Server jar & shell helpers
    // ------------------------------------------------------------------

    /** Serialize asset extraction and push so video/control starts cannot interleave. */
    private suspend fun prepareAndPushJar(onProgress: ((String) -> Unit)?) = jarLock.withLock {
        adb.withCritical {
            val jar = withTimeoutOrNull(30_000L) { prepareServerJar(onProgress) }
                ?: throw IOException(appContext.getString(R.string.mirror_component_prepare_timeout))
            val pushed = withTimeoutOrNull(40_000L) { pushJarIfNeeded(jar, onProgress) }
            if (pushed == null) throw IOException(appContext.getString(R.string.mirror_component_push_timeout))
        }
    }

    private suspend fun prepareServerJar(onProgress: ((String) -> Unit)?) = withContext(Dispatchers.IO) {
        val local = File(appContext.filesDir, SERVER_JAR_NAME)
        fun valid(bytes: ByteArray) = bytes.size > MIN_JAR_SIZE && sha256(bytes) == SERVER_SHA256

        val cached = runCatching { if (local.isFile) local.readBytes() else null }.getOrNull()
        if (cached != null && valid(cached)) return@withContext cached

        onProgress?.invoke(appContext.getString(R.string.mirror_reading_assets))
        val fromAssets = runCatching {
            appContext.assets.open(SERVER_JAR_NAME).use { it.readBytes() }
        }.getOrNull()
        if (fromAssets != null && valid(fromAssets)) {
            writeAtomically(local, fromAssets)
            return@withContext fromAssets
        }

        onProgress?.invoke(appContext.getString(R.string.mirror_getting_component))
        val downloaded = downloadServerJar()
        if (!valid(downloaded)) throw IOException(appContext.getString(R.string.mirror_invalid_server))
        writeAtomically(local, downloaded)
        downloaded
    }

    private fun downloadServerJar(): ByteArray = ByteArrayOutputStream().use { output ->
        val connection = URL(DOWNLOAD_URL).openConnection() as HttpURLConnection
        connection.instanceFollowRedirects = true
        connection.connectTimeout = 20_000
        connection.readTimeout = 30_000
        try {
            if (connection.contentLengthLong > MAX_SERVER_JAR_BYTES) {
                throw IOException(appContext.getString(R.string.mirror_invalid_server))
            }
            connection.inputStream.use { input ->
                val chunk = ByteArray(256 * 1024)
                while (true) {
                    val count = input.read(chunk)
                    if (count < 0) break
                    if (count > 0) {
                        if (output.size().toLong() + count > MAX_SERVER_JAR_BYTES) {
                            throw IOException(appContext.getString(R.string.mirror_invalid_server))
                        }
                        output.write(chunk, 0, count)
                    }
                }
            }
            output.toByteArray()
        } finally {
            connection.disconnect()
        }
    }

    private fun writeAtomically(target: File, bytes: ByteArray) {
        val temporary = File(target.parentFile, "${target.name}.tmp")
        runCatching {
            temporary.writeBytes(bytes)
            if (!temporary.renameTo(target)) {
                target.writeBytes(bytes)
                temporary.delete()
            }
        }.onFailure {
            runCatching { target.writeBytes(bytes) }
            runCatching { temporary.delete() }
        }
    }

    private suspend fun pushJarIfNeeded(jar: ByteArray, onProgress: ((String) -> Unit)?) =
        withContext(Dispatchers.IO) {
            // The jar is immutable once pushed for a host; skipping the push makes
            // restarts (including warm-background -> Home) much faster than a cold start.
            if (jarPushedHost == adb.host.value) return@withContext
            onProgress?.invoke(appContext.getString(R.string.mirror_sending_server))
            val result = adb.pushBytesViaShell(jar, REMOTE_JAR)
            if (result.isFailure) {
                throw IOException(
                    appContext.getString(R.string.mirror_send_server_failed, result.exceptionOrNull()?.message ?: appContext.getString(R.string.mirror_unknown_error)),
                )
            }
            jarPushedHost = adb.host.value
        }

    // Automatic projector-side fixes were removed in Slice 0: no global SurfaceFlinger
    // 1008 and no media/HAL restart on mirror start. Keep this explicit hook only for
    // manual/diagnostic use if wired by a user action in the future.
    @Suppress("unused")
    private suspend fun applyRootFixesManual(onProgress: ((String) -> Unit)?) = adb.withCritical {
        val host = adb.host.value
        if (rootFixesHost == host) return@withCritical
        if (adb.cachedRootStatus().available != true) {
            onProgress?.invoke(appContext.getString(R.string.mirror_no_root_skipping))
            return@withCritical
        }
        val surfaceFix = runPrivileged("service call SurfaceFlinger 1008 i32 1", 5_000L)
        if (!surfaceFix.ok) return@withCritical
        rootFixesHost = host
    }

    private suspend fun runPrivileged(command: String, timeoutMs: Long): PrivilegedResult {
        val result = adb.rootShell(command, timeoutMs)
        return PrivilegedResult(
            ok = result.ok && !privilegedFailure(result.stdout, result.stderr),
            stdout = result.stdout,
            stderr = result.stderr,
        )
    }

    private fun privilegedFailure(stdout: String, stderr: String): Boolean {
        val text = "$stdout $stderr".lowercase(Locale.ROOT)
        return listOf("permission", "denied", "exception", "error", "not found", "failed")
            .any { text.contains(it) }
    }

    private fun buildServerCommand(tier: VideoTier, encoder: String?, scid: String): String {
        val command = StringBuilder(
            "CLASSPATH=$REMOTE_JAR app_process / com.genymobile.scrcpy.Server $SERVER_VERSION " +
                "scid=$scid log_level=info tunnel_forward=true control=true video=true " +
                "audio=false cleanup=false clipboard_autosync=false",
        )
        if (displayOff) command.append(" power_on=false")
        command.append(" max_size=").append(tier.maxSize)
            .append(" max_fps=").append(tier.maxFps)
            .append(" video_bit_rate=").append(tier.bitrate)
            .append(" video_codec=h264")
        if (!encoder.isNullOrBlank()) command.append(" video_encoder=").append(encoder)
        command.append(
            " video_codec_options=i-frame-interval=3,latency=1,priority=0,repeat-previous-frame-after=2000000 " +
                "send_frame_meta=true send_codec_meta=true send_device_meta=true send_dummy_byte=true",
        )
        return command.toString()
    }

    // ------------------------------------------------------------------
    // Control-only session (video=false): keys never depend on the video pipeline
    // ------------------------------------------------------------------

    private val ctlStarting = java.util.concurrent.atomic.AtomicBoolean(false)
    private val ctlWriteStartedAt = AtomicLong(0L)
    private val ctlWatchdogStarted = AtomicBoolean(false)
    private val ctlExecutor: ExecutorService = Executors.newSingleThreadExecutor { runnable ->
        Thread(runnable, "scrcpy-ctl").apply { isDaemon = true }
    }

    private val ctlGeneration = AtomicInteger(0)

    @Volatile private var ctlReady = false

    @Volatile private var ctlRetryAfterMs = 0L

    @Volatile private var ctlShell: AdbStream? = null
    @Volatile private var ctlStream: AdbStream? = null
    @Volatile private var ctlJob: Job? = null

    fun isControlReady(): Boolean {
        val stream = ctlStream ?: return false
        return ctlReady && !stream.isClosed && ctlJob?.isActive == true
    }

    private fun canSend(): Boolean = isReady() || isControlReady()

    private fun enqueueControl(packet: ByteArray): Boolean {
        val stream = ctlStream ?: return false
        if (!ctlReady || stream.isClosed) return false
        // One watchdog for the session instead of a coroutine per packet
        // (touch drags can produce dozens of packets per second).
        if (ctlWatchdogStarted.compareAndSet(false, true)) {
            scope.launch(Dispatchers.IO) {
                try {
                    while (isActive && ctlReady && ctlStream != null) {
                        delay(500L)
                        val startedAt = ctlWriteStartedAt.get()
                        if (startedAt > 0L &&
                            SystemClock.elapsedRealtime() - startedAt > CONTROL_WRITE_TIMEOUT_MS
                        ) {
                            ctlWriteStartedAt.set(0L)
                            ctlStream?.let { closeStream(it) }
                            ctlReady = false
                        }
                    }
                } finally {
                    ctlWatchdogStarted.set(false)
                }
            }
        }
        return try {
            ctlExecutor.execute {
                ctlWriteStartedAt.set(SystemClock.elapsedRealtime())
                try {
                    stream.write(packet, 0, packet.size)
                    stream.flush()
                } catch (_: Throwable) {
                    if (ctlStream === stream) ctlReady = false
                } finally {
                    ctlWriteStartedAt.set(0L)
                }
            }
            true
        } catch (_: Throwable) {
            false
        }
    }

    suspend fun startControl(): Boolean = ctlMutex.withLock { startControlLocked() }

    private suspend fun startControlLocked(): Boolean {
        if (isReady()) return false
        if (isControlReady()) return true
        if (SystemClock.elapsedRealtime() < ctlRetryAfterMs) return false
        if (!ctlStarting.compareAndSet(false, true)) return false
        val token = ctlGeneration.incrementAndGet()
        try {
            val started = adb.withCritical {
                teardownControl()
                prepareAndPushJar(null)
                val scid = "%08x".format((UUID.randomUUID().mostSignificantBits and 0x7fff_ffffL).toInt())
                val command = StringBuilder(
                    "CLASSPATH=$REMOTE_JAR app_process / com.genymobile.scrcpy.Server $SERVER_VERSION " +
                        "scid=$scid log_level=info tunnel_forward=true control=true video=false audio=false " +
                        "cleanup=false clipboard_autosync=false send_device_meta=false send_dummy_byte=true",
                )
                if (displayOff) command.append(" power_on=false")
                adb.shell("pkill -f 'com.genymobile.scrcpy.Serve[r].* video=false' 2>/dev/null; echo ok", 8_000L)
                val shell = withContext(Dispatchers.IO) { adb.openStream("shell:$command") }
                ctlShell = shell
                ctlJob = scope.launch(Dispatchers.IO) {
                    val buffer = ByteArray(2048)
                    try {
                        while (isActive && !shell.isClosed) {
                            if (shell.read(buffer, 0, buffer.size) <= 0) break
                        }
                    } catch (_: Throwable) {
                        // output is not needed; only the end of the server matters
                    } finally {
                        if (token == ctlGeneration.get()) {
                            ctlReady = false
                            ctlRetryAfterMs = SystemClock.elapsedRealtime() + 10_000L
                        }
                    }
                }
                val destination = "localabstract:scrcpy_$scid"
                val deadline = System.currentTimeMillis() + STREAM_TIMEOUT_MS
                var stream: AdbStream? = null
                while (stream == null && System.currentTimeMillis() < deadline) {
                    if (token != ctlGeneration.get()) {
                        closeStream(stream)
                        throw CancellationException(appContext.getString(R.string.mirror_control_interrupted))
                    }
                    if (shell.isClosed) throw IOException(appContext.getString(R.string.mirror_control_server_ended))
                    try {
                        stream = adb.openStream(destination)
                    } catch (t: Throwable) {
                        if (t is CancellationException) throw t
                        delay(80L)
                    }
                }
                val control = stream ?: throw IOException(appContext.getString(R.string.mirror_control_open_timeout))
                val dummy = ByteArray(1)
                val got = withStreamGuard(control, (deadline - System.currentTimeMillis()).coerceAtLeast(1L)) {
                    withContext(Dispatchers.IO) { control.read(dummy, 0, 1) }
                }
                if (got == null || got <= 0) {
                    closeStream(control)
                    throw IOException(appContext.getString(R.string.mirror_control_handshake_timeout))
                }
                if (token != ctlGeneration.get() || !adb.online.value || ctlJob?.isActive != true) {
                    closeStream(control)
                    teardownControl()
                    false
                } else {
                    ctlStream = control
                    ctlReady = true
                    true
                }
            }
            return started
        } catch (t: Throwable) {
            teardownControl()
            if (t is CancellationException) throw t
            if (token == ctlGeneration.get()) {
                ctlRetryAfterMs = SystemClock.elapsedRealtime() + 10_000L
            }
            return false
        } finally {
            ctlStarting.set(false)
        }
    }

    fun stopControl() {
        val token = ctlGeneration.incrementAndGet()
        ctlReady = false
        ctlRetryAfterMs = 0L
        scope.launch(Dispatchers.IO) {
            ctlMutex.withLock {
                if (ctlGeneration.get() == token) teardownControl()
            }
        }
    }

    private fun teardownControl() {
        ctlReady = false
        ctlJob?.cancel()
        ctlJob = null
        closeStream(ctlStream)
        ctlStream = null
        closeStream(ctlShell)
        ctlShell = null
    }

    // ------------------------------------------------------------------
    // Teardown & diagnostics
    // ------------------------------------------------------------------

    // Caller must hold lifecycleMutex.
    private fun teardown() {
        ready = false
        videoJob?.cancel()
        videoJob = null
        serverJob?.cancel()
        serverJob = null
        controlJob?.cancel()
        controlJob = null
        runCatching { controlChannel.close() }
        runCatching { controlScope?.cancel() }
        controlScope = null
        runCatching { controlExecutor?.shutdownNow() }
        controlExecutor = null
        closeStream(videoStream)
        videoStream = null
        closeStream(controlStream)
        controlStream = null
        closeStream(serverStream)
        serverStream = null
        decoder?.close()
        decoder = null
        deviceSize.value = 0 to 0
        serverEnded = false
    }

    private fun closeStream(stream: AdbStream?) {
        if (stream == null) return
        runCatching { if (!stream.isClosed) stream.close() }
    }

    private fun describe(t: Throwable): String {
        val base = t.message?.takeIf { it.isNotBlank() } ?: t::class.java.simpleName
        val tail = synchronized(logLock) { serverLog.toString().takeLast(700) }.trim()
        return if (tail.isEmpty()) base else "$base\n$tail"
    }

    private fun sha256(bytes: ByteArray): String {
        val digest = MessageDigest.getInstance("SHA-256").digest(bytes)
        val result = StringBuilder(digest.size * 2)
        for (byte in digest) {
            val value = byte.toInt() and 0xff
            result.append(HEX[value ushr 4]).append(HEX[value and 0x0f])
        }
        return result.toString()
    }

    private data class PrivilegedResult(val ok: Boolean, val stdout: String, val stderr: String)

    private companion object {
        const val SERVER_JAR_NAME = "scrcpy-server.jar"
        const val REMOTE_JAR = "/data/local/tmp/scrcpy-server.jar"
        const val SERVER_SHA256 = "a23c5659f36c260f105c022d27bcb3eafffa26070e7baa9eda66d01377a1adba"
        const val SERVER_VERSION = "2.7"
        const val DOWNLOAD_URL =
            "https://github.com/Genymobile/scrcpy/releases/download/v2.7/scrcpy-server-v2.7"
        const val MIN_JAR_SIZE = 10_000
        const val MAX_LOG_CHARS = 16_384
        const val SESSION_START_TIMEOUT_MS = 25_000L
        const val ROOT_FIX_BUDGET_MS = 4_000L
        const val STREAM_TIMEOUT_MS = 8_000L
        const val CONTROL_WRITE_TIMEOUT_MS = 3_000L
        /** Bounded input queue: if adbd stalls, drop new events instead of growing forever. */
        const val CONTROL_QUEUE_CAPACITY = 512
        /** The scrcpy server jar is a few hundred KB; never buffer more than this. */
        const val MAX_SERVER_JAR_BYTES = 32L * 1024 * 1024
        const val FIRST_FRAME_TIMEOUT_MS = 6_000L
        const val VIDEO_READ_TIMEOUT_MS = 12_000L
        const val MAX_PACKET_SIZE = 8 * 1024 * 1024
        const val H264_FOURCC = 0x6832_3634
        const val MAX_TEXT_BYTES = 260
        const val ADAPT_COOLDOWN_MS = 15_000L
        const val STALL_MS = 3_500L
        const val KEY_EVENT_BYTES = 14
        const val TYPE_KEY = 0
        const val TYPE_TEXT = 1
        const val TYPE_TOUCH = 2
        const val TYPE_POWER = 10
        const val POWER_MODE_OFF = 0
        const val POWER_MODE_NORMAL = 2
        const val ACTION_DOWN = 0
        const val ACTION_UP = 1
        const val ACTION_MOVE = 2
        const val AMOTION_BUTTON_PRIMARY = 1
        const val POINTER_ID_GENERIC_FINGER = -2L
        const val DEFAULT_ENCODER_KEY = "__default__"
        val CONFIG_FLAG: Long = 1L shl 63
        val KEY_FLAG: Long = 1L shl 62
        val PTS_MASK: Long = 0x3FFF_FFFF_FFFF_FFFFL
        val HEX = "0123456789abcdef".toCharArray()
    }
}
