package com.radba.remoto

import android.app.Application
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.os.SystemClock
import android.provider.OpenableColumns
import android.util.Base64
import android.view.Surface
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.radba.remoto.adb.AdbManager
import com.radba.remoto.adb.DeviceServices
import com.radba.remoto.adb.snapCpuCapMhz
import com.radba.remoto.adb.ShellResult
import com.radba.remoto.data.AppInfo
import com.radba.remoto.data.AppMeta
import com.radba.remoto.data.AppPreferences
import com.radba.remoto.data.AppsCacheDiff
import com.radba.remoto.data.AppsCacheItem
import com.radba.remoto.data.AppsCacheSnapshot
import com.radba.remoto.data.AppsCacheStore
import com.radba.remoto.data.FreshAppEntry
import com.radba.remoto.data.IconState
import com.radba.remoto.data.AppsVerifyPolicy
import com.radba.remoto.data.APPS_CACHE_SCHEMA_VERSION
import com.radba.remoto.data.ConnectionState
import com.radba.remoto.data.DeviceInfo
import com.radba.remoto.data.ErrorLogEntry
import com.radba.remoto.data.FileEntry
import com.radba.remoto.data.MirrorState
import com.radba.remoto.data.MirrorStats
import com.radba.remoto.data.PerfStats
import com.radba.remoto.data.Prefs
import com.radba.remoto.data.ProcessInfo
import com.radba.remoto.data.RootStatus
import com.radba.remoto.data.ScreenshotResult
import com.radba.remoto.data.SettingsNote
import com.radba.remoto.data.Tab
import com.radba.remoto.data.TerminalKind
import com.radba.remoto.data.TerminalLine
import com.radba.remoto.data.ToastKind
import com.radba.remoto.data.ToastMessage
import com.radba.remoto.data.TransferUiState
import com.radba.remoto.scrcpy.MirrorState as ScrcpyMirrorState
import com.radba.remoto.scrcpy.ScrcpyClient
import com.radba.remoto.util.clampInt
import com.radba.remoto.util.inputTextCommand
import com.radba.remoto.util.isInternalRoot
import com.radba.remoto.util.normalizeRemote
import com.radba.remoto.util.sanitizeHost
import com.radba.remoto.util.shellQuote
import com.radba.remoto.util.splitHost
import com.radba.remoto.util.appTitle
import com.radba.remoto.util.trunc
import com.radba.remoto.util.volumeLevel
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

import kotlinx.coroutines.yield
import java.io.File
import java.util.Properties
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger

private val DISPLAY_SIZE_REGEX = Regex("""(\d+)\s*[xX]\s*(\d+)""")

private const val TOUCH_HOVER = 7
private const val MIRROR_START_TIMEOUT_MS = 45_000L
private const val MIRROR_NO_FRAME_TIMEOUT_MS = 12_000L
private const val ERROR_LOG_LIMIT = 40

class MainViewModel(application: Application) : AndroidViewModel(application) {
    data class UiState(
        val tab: Tab = Tab.HOME,
        val connection: ConnectionState = ConnectionState.CONNECTING,
        val connectionText: String = "",
        val prefs: Prefs = Prefs(),
        val favorites: List<String> = emptyList(),
        val recentApps: List<String> = emptyList(),
        val rootStatus: RootStatus = RootStatus(),
        val apps: List<AppInfo> = emptyList(),
        val appsQuery: String = "",
        val appsLoaded: Boolean = false,
        val filesLoaded: Boolean = false,
        val processes: List<ProcessInfo> = emptyList(),
        val filesPath: String = "/sdcard",
        val files: List<FileEntry> = emptyList(),
        val settingsNote: SettingsNote? = null,
        val errorLog: List<ErrorLogEntry> = emptyList(),
        val volumePct: Int = 100,
        val volumeMax: Int = 15,
        val terminalLines: List<TerminalLine> = emptyList(),
        val terminalDraft: String = "",
        val terminalBusy: Boolean = false,
        val transfer: TransferUiState? = null,
        val mirrorState: MirrorState = MirrorState.OFF,
        val mirrorError: String = "",
        val mirrorProgress: String = "",
        val mirrorWidth: Int = 0,
        val mirrorHeight: Int = 0,
        val blackout: Boolean = false,
        val brightnessPct: Int = 100,
        val warmPct: Int = 0,
        val contrastPct: Int = 100,
        val saturationPct: Int = 100,
        val realBacklightPct: Int = 100,
        val lifeBacklightPct: Int = 100,
        val socTempC: Float? = null,
        val cpuFreqsMhz: List<Int> = emptyList(),
        val cpuGovernors: List<String> = emptyList(),
        val cpuGovernor: String = "schedutil",
        val cpuCurrentMhz: Int = 0,
        val cpuStockMaxMhz: Int = 0,
        val cpuCapMhz: Int = 0,
        val overlaysDisabled: Boolean? = null,
        val softwareDecodeOn: Boolean? = null,
        val panelSeconds: Int = 0,
        val panelWeightedSeconds: Int = 0,
        val panelHighSeconds: Int = 0,
        val lifeBusy: Boolean = false,
        val mirrorBusy: Boolean = false,
        val screenshot: Bitmap? = null,
        val screenshotStatus: String = "",
        val perf: PerfStats? = null,
        val deviceInfo: DeviceInfo = DeviceInfo(),
        val cpuHistory: List<Float> = emptyList(),
        val ramHistory: List<Float> = emptyList(),
    )

    private data class VdimParams(
        val bright: Int,
        val warm: Int,
        val contrast: Int,
        val saturation: Int,
    )

    private val ctx: Application = getApplication()
    private val prefsStore = AppPreferences(ctx)
    private val prefsFlow: StateFlow<Prefs> = prefsStore.prefs.stateIn(
        viewModelScope, SharingStarted.Eagerly, Prefs(),
    )
    private val favoritesFlow: StateFlow<List<String>> = prefsStore.favorites.stateIn(
        viewModelScope, SharingStarted.Eagerly, emptyList(),
    )
    private val recentFlow: StateFlow<List<String>> = prefsStore.recentApps.stateIn(
        viewModelScope, SharingStarted.Eagerly, emptyList(),
    )

    private val adb = AdbManager(ctx)
    private val services = DeviceServices(adb)
    private val scrcpy = ScrcpyClient(ctx, adb) { prefsFlow.value }
    val mirrorStatsUi: StateFlow<MirrorStats> = scrcpy.mirrorStats
    private val _mirrorFrameAge = MutableStateFlow(-1L)
    val mirrorFrameAge: StateFlow<Long> = _mirrorFrameAge.asStateFlow()

    private val _ui = MutableStateFlow(
        UiState(
            prefs = prefsFlow.value,
            favorites = favoritesFlow.value,
            connectionText = str(R.string.connection_connecting),
            screenshotStatus = str(R.string.vm_screenshot_waiting),
        ),
    )
    val uiState: StateFlow<UiState> = _ui.asStateFlow()

    private val _toasts = Channel<ToastMessage>(Channel.UNLIMITED)
    val toasts = _toasts.receiveAsFlow()

    private val reconnecting = AtomicBoolean(false)
    private val screenshotBusy = AtomicBoolean(false)
    private val perfBusy = AtomicBoolean(false)
    private val deviceBusy = AtomicBoolean(false)
    private val appMetaBusy = AtomicBoolean(false)
    private val volumeSendChannel = Channel<Int>(Channel.CONFLATED)
    private val latestVolumeRequest = AtomicInteger(-1)
    private val vdimSendChannel = Channel<VdimParams>(Channel.CONFLATED)
    private val backlightSendChannel = Channel<Int>(Channel.CONFLATED)
    private val controlWorkersStarted = AtomicBoolean(false)
    private var brightnessSaveJob: Job? = null
    private var lifeSaveJob: Job? = null
    private var panelFlushJob: Job? = null
    @Volatile private var guardAppliedPct = 100
    private var guardToastAtMs = 0L
    private var pendingPanelSec = 0
    private var pendingWeightedSec = 0
    private var pendingHighSec = 0
    private val metaCache = ConcurrentHashMap<String, AppMeta>()
    private val labelCache = ConcurrentHashMap<String, String>()
    @Volatile private var labelsLoaded = false
    private val terminalHistory = mutableListOf<String>()
    private var terminalIndex = -1
    private var terminalJob: Job? = null
    private var transferJob: Job? = null
    private var terminalRunId = 0
    private var metaGeneration = 0
    private var volumeHoldUntilMs = 0L
    private var lastVdimErrorMs = 0L
    private var mirrorRetryAfterMs = 0L
    private var mirrorAttemptId = 0
    private var mirrorBusySinceMs = 0L
    private val mirrorStarting = AtomicBoolean(false)

    private var mirrorFailStreak = 0
    private var lastOnline: Boolean? = false

    @Volatile
    private var lastMirrorFrameAtMs = 0L
    @Volatile private var lastMirrorFrameBucket: Long = Long.MIN_VALUE

    // Apps cache (Slice 1+2): no ADB scan on boot; verify only when Apps tab is opened.
    private val appsCacheFile get() = File(ctx.filesDir, "apps_cache_v1.json")
    private val appsIconDir get() = File(ctx.filesDir, "app_icons")
    private val appsCacheMutex = Mutex()
    private val labelsMutex = Mutex()

    /** Killing these can reboot or brick the projector session. */
    private val protectedProcessNames = setOf(
        "init", "system_server", "zygote", "zygote64", "surfaceflinger", "servicemanager",
        "adbd", "inputflinger", "audioserver", "netd", "logd", "vold", "installd",
        "keystore", "media", "cameraserver", "statsd", "com.android.systemui",
    )
    @Volatile private var appsCacheSnapshot: AppsCacheSnapshot? = null
    @Volatile private var appsCacheLoaded = false
    @Volatile private var appsCacheDeviceKey: String = ""
    private val appsVerifyRunning = AtomicBoolean(false)
    @Volatile private var appsVerifiedForEntry: Boolean = false
    @Volatile private var appsVerifyToken: Long = 0L
    private var appsVerifyPendingJob: Job? = null
    @Volatile private var appsVerifyPendingManual: Boolean = false
    @Volatile private var appsCacheLoadToken: Long = 0L

    @Volatile
    private var mirrorSurfaceToken: Any? = null

    @Volatile
    private var viewWidth = 0

    @Volatile
    private var viewHeight = 0

    @Volatile
    private var touchStart: Pair<Int, Int>? = null

    @Volatile
    private var touchLast: Pair<Int, Int>? = null

    @Volatile
    private var touchStartMs = 0L

    @Volatile
    private var appForeground = true

    init {
        scrcpy.onProfileSucceeded = { host, encoderKey, software, tierIdx ->
            safeLaunch {
                prefsStore.update {
                    it.copy(
                        scrcpySavedHost = host,
                        scrcpySavedEncoder = encoderKey,
                        scrcpySavedSoftware = software,
                        scrcpySavedTierIndex = tierIdx,
                    )
                }
            }
        }
        viewModelScope.launch {
            prefsFlow.collect { p ->
                scrcpy.setTierPin(p.mirrorTierPin)
                scrcpy.applySavedProfile(
                    p.scrcpySavedHost,
                    p.scrcpySavedEncoder,
                    p.scrcpySavedSoftware,
                    p.scrcpySavedTierIndex,
                )
                _ui.update {
                    val lifeSaving = lifeSaveJob?.isActive == true || panelFlushJob?.isActive == true
                    it.copy(
                        prefs = p,
                        brightnessPct = if (brightnessSaveJob?.isActive == true) it.brightnessPct else p.vBright,
                        warmPct = if (brightnessSaveJob?.isActive == true) it.warmPct else p.vWarm,
                        contrastPct = if (brightnessSaveJob?.isActive == true) it.contrastPct else p.vContrast,
                        saturationPct = if (brightnessSaveJob?.isActive == true) it.saturationPct else p.vSaturation,
                        lifeBacklightPct = if (lifeSaving) it.lifeBacklightPct else p.lifeBacklightPct,
                        cpuCapMhz = if (lifeSaving) it.cpuCapMhz else p.lifeCpuCapMhz,
                        cpuGovernor = if (lifeSaving) it.cpuGovernor else p.lifeGovernor,
                        panelSeconds = if (panelFlushJob?.isActive == true) it.panelSeconds else p.panelSeconds,
                        panelWeightedSeconds = if (panelFlushJob?.isActive == true) it.panelWeightedSeconds else p.panelWeightedSeconds,
                        panelHighSeconds = if (panelFlushJob?.isActive == true) it.panelHighSeconds else p.panelHighSeconds,
                    )
                }
            }
        }
        viewModelScope.launch {
            favoritesFlow.collect { values ->
                _ui.update { it.copy(favorites = values) }
                // Slice 1+2: no automatic app scan on favorites change/boot.
            }
        }
        viewModelScope.launch {
            recentFlow.collect { values -> _ui.update { it.copy(recentApps = values) } }
        }
        // online changes are delivered by AdbManager monitor callback
        viewModelScope.launch {
            scrcpy.state.collect { scrcpyState ->
                val mapped = when (scrcpyState) {
                    ScrcpyMirrorState.STARTING -> MirrorState.STARTING
                    ScrcpyMirrorState.ON -> MirrorState.ON
                    ScrcpyMirrorState.OFF -> MirrorState.OFF
                }
                _ui.update {
                    it.copy(
                        mirrorState = mapped,
                        mirrorError = if (mapped == MirrorState.ON) "" else it.mirrorError,
                        mirrorProgress = if (mapped == MirrorState.ON) "" else it.mirrorProgress,
                    )
                }
            }
        }
        viewModelScope.launch {
            scrcpy.error.collect { error ->
                if (error.isNotBlank()) {
                    _ui.update { it.copy(mirrorError = error) }
                    logProblem(str(R.string.vm_mirror_error_log, trunc(error, 220)))
                }
            }
        }
        viewModelScope.launch {
            scrcpy.deviceSize.collect { (width, height) ->
                _ui.update { it.copy(mirrorWidth = width, mirrorHeight = height) }
            }
        }

        // A1: never connect (or load the apps cache) with the default Prefs()
        // host before DataStore emits. Migrate first, wait for the first real
        // emission, sync the ADB host, only then start the monitor and reconnect.
        viewModelScope.launch {
            runCatching { prefsStore.migrate() }
            val initial = runCatching { prefsStore.prefs.first() }.getOrDefault(Prefs())
            adb.setHost(initial.host)
            loadAppsCacheFromDisk(initial.host)
            adb.startMonitor(
                viewModelScope,
                controlAlive = { scrcpy.isControlReady() || scrcpy.isReady() },
                isForeground = { appForeground },
                onOnlineChange = { ok -> handleOnline(ok) },
            )
            reconnecting.set(true)
            try {
                val result = try {
                    adb.reconnect()
                } catch (t: Throwable) {
                    Result.failure<Unit>(t)
                }
                applyReconnectResult(result, showMessages = false)
            } finally {
                reconnecting.set(false)
            }
        }

        periodic(2_500L) {
            if (_ui.value.tab == Tab.PERF && adb.online.value) refreshPerfInternal()
        }
        periodic(1_000L) { mirrorWatchdog() }
        periodic(2_500L) { ensureMirrorInternal() }
        periodic(3_000L) { ensureControlInternal() }
        periodic(4_000L) { fourSecondTick() }
        periodic(5_000L) { fiveSecondTick() }
        periodic(30_000L) { refreshVolumeInternal() }
    }

    override fun onCleared() {
        adb.stopMonitor()
        // Best-effort local cleanup only. Never block the UI thread and never run
        // projector-side destructive/media commands on app close.
        runCatching { scrcpy.close() }
        runCatching { adb.close() }
        super.onCleared()
    }

    fun onAppBackground() {
        appForeground = false
        // Projector can stutter when scrcpy encodes while the phone app is active/backgrounded.
        // Pause streaming; control-only and connection state remain recoverable on foreground.
        mirrorAttemptId++
        mirrorBusySinceMs = 0L
        mirrorRetryAfterMs = 0L
        scrcpy.stop()
        _ui.update {
            it.copy(
                mirrorState = MirrorState.OFF,
                mirrorBusy = false,
                mirrorProgress = "",
                mirrorError = if (it.prefs.mirror) str(R.string.vm_mirror_paused_background) else it.mirrorError,
            )
        }
    }

    fun onAppForeground() {
        appForeground = true
        if (adb.online.value) {
            mirrorRetryAfterMs = 0L
            if (_ui.value.prefs.mirror) {
                _ui.update { it.copy(mirrorError = "") }
            }
            // Verify the ADB socket first on IO so we don't pile up stream opens
            // on a stale half-open socket after backgrounding, then resume control/mirror.
            viewModelScope.launch(Dispatchers.IO) {
                val probe = runCatching { adb.shell("echo radba-ok", 2_500) }.getOrNull()
                if (!appForeground) return@launch
                if (adb.online.value && (probe == null || !probe.ok || !probe.stdout.contains("radba-ok"))) {
                    val result = runCatching { adb.reconnect() }.getOrElse { Result.failure(it) }
                    applyReconnectResult(result, showMessages = false)
                }
                if (!appForeground || !adb.online.value) return@launch
                runCatching { ensureControlInternal() }
                if (_ui.value.prefs.mirror) {
                    runCatching { ensureMirrorInternal() }
                } else {
                    refreshScreenshot()
                }
            }
        }
    }

    // ------------------------------------------------------------ infra --

    private fun str(@androidx.annotation.StringRes id: Int, vararg args: Any): String = ctx.getString(id, *args)

    private fun toast(text: String, kind: ToastKind = ToastKind.INFO, logError: Boolean = true) {
        _toasts.trySend(ToastMessage(text, kind))
        if (kind == ToastKind.ERROR && logError) logProblem(text)
    }

    private fun note(text: String, kind: ToastKind = ToastKind.INFO, logError: Boolean = true) {
        _ui.update { it.copy(settingsNote = SettingsNote(text, kind)) }
        if (kind == ToastKind.ERROR && logError) logProblem(text)
    }

    private fun noteAndToast(text: String, kind: ToastKind) {
        note(text, kind, logError = false)
        toast(text, kind, logError = false)
        if (kind == ToastKind.ERROR) logProblem(text)
    }

    /** Error-only diagnostic ring. Repeated messages are collapsed with a counter. */
    private fun logProblem(raw: String) {
        if (!_ui.value.prefs.verboseErrors) return
        val message = trunc(raw.trim(), 220)
        if (message.isBlank()) return
        val time = SimpleDateFormat("HH:mm:ss", Locale.getDefault()).format(Date())
        _ui.update { state ->
            val existing = state.errorLog.firstOrNull { it.text == message }
            val updated = if (existing != null) {
                state.errorLog.filterNot { it.text == message } +
                    existing.copy(time = time, count = existing.count + 1)
            } else {
                state.errorLog + ErrorLogEntry(time, message)
            }
            state.copy(errorLog = updated.takeLast(ERROR_LOG_LIMIT))
        }
    }

    private fun safeLaunchJob(block: suspend () -> Unit): Job = viewModelScope.launch {
        try {
            block()
        } catch (t: CancellationException) {
            throw t
        } catch (t: Throwable) {
            toast(str(R.string.vm_error_prefix, trunc(t.message ?: str(R.string.vm_fallback_failed), 100)), ToastKind.ERROR)
        }
    }

    private fun safeLaunch(block: suspend () -> Unit) {
        safeLaunchJob(block)
    }

    private fun periodic(intervalMs: Long, block: suspend () -> Unit) {
        viewModelScope.launch(Dispatchers.Default) {
            while (isActive) {
                try {
                    if (appForeground) block()
                } catch (_: Throwable) {
                    // Um ciclo com falha nao interrompe as atualizacoes periodicas.
                }
                delay(intervalMs)
            }
        }
    }

    /**
     * Sequential latest-only senders for volume and virtual brightness.
     * Cancelling a job does not interrupt a blocking shell read, so the old
     * coalesce approach piled up overlapping commands; these workers run one
     * command at a time and drop intermediate values while busy.
     */
    private fun ensureControlWorkers() {
        if (!controlWorkersStarted.compareAndSet(false, true)) return
        viewModelScope.launch {
            for (value in volumeSendChannel) {
                try {
                    sendVolume(value)
                } catch (t: Throwable) {
                    if (t !is CancellationException) {
                        toast(str(R.string.vm_volume_failed, trunc(failureDetail(t), 80)), ToastKind.ERROR)
                    }
                }
            }
        }
        viewModelScope.launch {
            for ((bright, warm, contrast, saturation) in vdimSendChannel) {
                try {
                    sendVdim(bright, warm, contrast, saturation)
                } catch (t: Throwable) {
                    if (t !is CancellationException) logProblem(trunc(failureDetail(t), 120))
                }
            }
        }
        viewModelScope.launch {
            for (pct in backlightSendChannel) {
                try {
                    sendRealBacklight(pct)
                } catch (t: Throwable) {
                    if (t !is CancellationException) logProblem(trunc(failureDetail(t), 120))
                }
            }
        }
    }

    private suspend fun sendRealBacklight(pct: Int) {
        if (!adb.online.value) return
        val result = runCatching { services.applyRealBacklight(pct) }.getOrElse { Result.failure(it) }
        val actual = result.getOrNull()
        if (actual != null) {
            _ui.update { it.copy(realBacklightPct = actual) }
        } else {
            toast(str(R.string.vm_backlight_failed, trunc(result.exceptionOrNull()?.message, 80)), ToastKind.ERROR)
        }
    }

    private suspend fun sendVolume(pct: Int) {
        if (!adb.online.value) return
        if (_ui.value.volumeMax <= 0) {
            runCatching { services.getVolume() }.getOrNull()?.let { info ->
                val max = if (info.max > 0) info.max else 15
                _ui.update { it.copy(volumeMax = max) }
            }
        }
        var level = volumeLevel(pct, _ui.value.volumeMax)
        var result = runCatching { services.setVolumeResult(level) }.getOrNull()
        var info = runCatching { services.getVolume() }.getOrNull()
        if (latestVolumeRequest.get() != pct) return
        if (info != null && kotlin.math.abs(info.level - level) > 1) {
            val max = if (info.max > 0) info.max else _ui.value.volumeMax
            _ui.update { it.copy(volumeMax = max) }
            level = volumeLevel(pct, max)
            val retry = runCatching { services.setVolumeResult(level) }.getOrNull()
            if (retry != null) result = retry
            info = runCatching { services.getVolume() }.getOrNull() ?: info
        }
        if (info != null) {
            val max = if (info.max > 0) info.max else _ui.value.volumeMax
            val actualPct = ((info.level.toFloat() / max.toFloat()) * 100f)
                .roundToIntCompat().coerceIn(0, 100)
            if (latestVolumeRequest.get() == pct) {
                _ui.update { it.copy(volumeMax = max, volumePct = actualPct) }
                if (kotlin.math.abs(info.level - level) > 1) {
                    val reason = if (result?.ok == true) {
                        "${info.level}/$max"
                    } else {
                        trunc(detail(result ?: ShellResult(1, "", "")), 80)
                    }
                    toast(str(R.string.vm_volume_failed, reason), ToastKind.ERROR)
                }
            }
            return
        }
        if (result?.ok != true) {
            toast(
                str(R.string.vm_volume_failed, trunc(detail(result ?: ShellResult(1, "", "")), 80)),
                ToastKind.ERROR,
            )
        }
    }

    private suspend fun sendVdim(pct: Int, warm: Int, contrast: Int = 100, saturation: Int = 100) {
        if (!adb.online.value) return
        val failure = try {
            services.applyVirtualDisplay(pct, warm, contrast, saturation).exceptionOrNull()
        } catch (t: Throwable) {
            t
        }
        if (failure == null) return
        // System brightness can only approximate plain brightness, nothing else.
        if (warm == 0 && contrast == 100 && saturation == 100 &&
            runCatching { services.applySystemBrightness(pct) }.getOrNull()?.isSuccess == true
        ) {
            return
        }
        val now = SystemClock.elapsedRealtime()
        if (now - lastVdimErrorMs > 10_000L) {
            lastVdimErrorMs = now
            toast(str(R.string.vm_brightness_failed, trunc(failure.message, 80)), ToastKind.ERROR)
        }
    }

    private fun detail(result: ShellResult): String =
        result.stderr.trim().ifBlank { result.stdout.trim() }.ifBlank { str(R.string.vm_exit_code, result.exitCode) }

    private fun failureDetail(error: Throwable?): String =
        trunc(error?.message?.takeIf { it.isNotBlank() } ?: str(R.string.vm_no_response), 110)

    private fun shellDetail(result: ShellResult, max: Int = 110): String =
        trunc(detail(result), max)

    private fun applyReconnectResult(result: Result<Unit>, showMessages: Boolean) {
        if (result.isSuccess) {
            if (showMessages) {
                note(str(R.string.vm_connected_to, adb.host.value), ToastKind.OK)
                toast(str(R.string.vm_connected_short), ToastKind.OK)
            }
            handleOnline(true, force = true)
        } else {
            val message = result.exceptionOrNull()?.message.orEmpty()
            if (!showMessages) {
                logProblem(str(R.string.vm_connect_failed_log, adb.host.value, trunc(message.ifBlank { str(R.string.vm_no_response) }, 140)))
            }
            if (showMessages) {
                if (message.contains("unauthorized", ignoreCase = true)) {
                    note(str(R.string.vm_authorize_device), ToastKind.ERROR)
                    toast(str(R.string.vm_authorize_toast), ToastKind.ERROR)
                } else {
                    note(
                        str(
                            R.string.vm_connect_failed,
                            adb.host.value,
                            trunc(message.ifBlank { str(R.string.vm_no_response) }, 110),
                        ),
                        ToastKind.ERROR,
                    )
                    toast(str(R.string.vm_connect_failed_toast), ToastKind.ERROR, logError = false)
                }
            }
            handleOnline(false)
            _ui.update { it.copy(connection = ConnectionState.DISCONNECTED, connectionText = str(R.string.connection_disconnected)) }
        }
    }

    private fun handleOnline(ok: Boolean, force: Boolean = false) {
        if (!force && lastOnline == ok) return
        lastOnline = ok
        if (ok) {
            val newKey = currentAppsDeviceKey()
            if (newKey.isNotBlank() && newKey != appsCacheDeviceKey) {
                appsCacheDeviceKey = newKey
                appsCacheLoaded = false
                appsCacheSnapshot = null
                appsVerifiedForEntry = false
                cancelPendingAppsVerification()
                loadAppsCacheFromDisk(newKey)
            }
            _ui.update {
                it.copy(
                    connection = ConnectionState.CONNECTED,
                    connectionText = str(R.string.vm_connection_connected_to, adb.host.value),
                )
            }
            safeLaunch {
                // Control-only scrcpy session makes keys fast even before video
                // is ready; it is independent from the video pipeline.
                safeLaunch { ensureControlInternal() }
                safeLaunch { refreshRootFeatures() }
                safeLaunch { refreshLifeState() }
                safeLaunch { refreshVolumeInternal() }
                safeLaunch { refreshSettingsInternal() }
                // Slice 1+2: never auto-scan apps on connect/reconnect.
                // Verification happens only on explicit Apps-tab entry or manual refresh.
                when (_ui.value.tab) {
                    Tab.FILES -> reloadFiles()
                    Tab.PERF -> refreshPerf()
                    else -> Unit
                }
                ensureMirrorInternal()
                if (!_ui.value.prefs.mirror) refreshScreenshot()
            }
        } else {
            if (!reconnecting.get()) logProblem(str(R.string.vm_connection_lost_log))
            cancelPendingAppsVerification()
            scrcpy.stop()
            scrcpy.stopControl()
            scrcpy.resetTier()
            scrcpy.resetRootFixes()
            mirrorFailStreak = 0
            mirrorRetryAfterMs = 0L
            mirrorAttemptId++
            mirrorBusySinceMs = 0L
            lastMirrorFrameAtMs = 0L
            _ui.update {
                it.copy(
                    connection = ConnectionState.DISCONNECTED,
                    connectionText = str(R.string.connection_disconnected),
                    mirrorState = MirrorState.OFF,
                    mirrorError = "",
                    mirrorProgress = "",
                    mirrorBusy = false,
                    rootStatus = RootStatus(),
                    screenshot = null,
                    screenshotStatus = str(R.string.vm_screenshot_disconnected),
                    appsLoaded = false,
                    filesLoaded = false,
                    apps = emptyList(),
                    files = emptyList(),
                    processes = emptyList(),
                    perf = null,
                )
            }
        }
    }

    private suspend fun fourSecondTick() {
        if (!adb.online.value) return
        val state = _ui.value
        if (state.mirrorState != MirrorState.ON || state.mirrorBusy) return
        // Keep the FPS/latency counters live even while another tab is open.
        scrcpy.refreshStats()
        // With no visible surface there are no rendered-frame timestamps, so
        // adaptation would misread a tab switch as a network stall and restart
        // the whole mirror. Only adapt while Home owns the surface.
        if (state.tab != Tab.HOME || mirrorSurfaceToken == null || !scrcpy.surfaceReady.value) return
        when (scrcpy.checkNetworkAdapt()) {
            -1 -> {
                note(str(R.string.vm_network_down, ctx.getString(scrcpy.currentTier().nameRes)), ToastKind.INFO)
                restartMirrorInternal(announce = false)
            }
            1 -> {
                note(str(R.string.vm_network_up, ctx.getString(scrcpy.currentTier().nameRes)), ToastKind.INFO)
                restartMirrorInternal(announce = false)
            }
        }
    }

    private var lifeTickCount = 0

    private suspend fun fiveSecondTick() {
        lifeTickCount++
        val state = _ui.value
        val needsFastLife = state.tab == Tab.LIFE || state.prefs.lifeThermalGuard
        if (needsFastLife || lifeTickCount % 3 == 0) {
            lifePanelTick()
        }
        if (!adb.online.value || state.prefs.mirror || scrcpy.isReady()) return
        if (state.tab == Tab.HOME && appForeground) refreshScreenshot()
    }

    /**
     * Panel ageing counters + thermal guard, every 5 s while connected.
     * Counters accumulate in memory and flush to DataStore each minute.
     * The guard only ever lowers the real LED backlight (panel protection),
     * restoring it gradually once the SoC cools below the limit minus hysteresis.
     */
    private suspend fun lifePanelTick() {
        if (!adb.online.value || !appForeground) return
        val state = _ui.value
        val temp = runCatching { services.readSocTempC() }.getOrNull()
        val backlight = runCatching { services.readRealBacklightPct() }.getOrNull() ?: state.realBacklightPct
        _ui.update { it.copy(socTempC = temp ?: it.socTempC, realBacklightPct = backlight) }
        pendingPanelSec += 5
        pendingWeightedSec += (5 * backlight * backlight / 100)
        if (backlight >= 90) pendingHighSec += 5
        if (pendingPanelSec >= 60) flushPanelCounters()
        if (!state.prefs.lifeThermalGuard) {
            guardAppliedPct = state.prefs.lifeBacklightPct
            return
        }
        val limit = state.prefs.lifeThermalLimitC.toFloat()
        val target = state.prefs.lifeBacklightPct
        when {
            temp != null && temp > limit && guardAppliedPct > 30 -> {
                guardAppliedPct = (guardAppliedPct - 10).coerceAtLeast(30)
                runCatching { services.applyRealBacklight(guardAppliedPct) }.getOrNull()?.getOrNull()
                    ?.let { actual -> _ui.update { it.copy(realBacklightPct = actual, socTempC = temp) } }
                val now = SystemClock.elapsedRealtime()
                if (now - guardToastAtMs > 120_000L) {
                    guardToastAtMs = now
                    toast(str(R.string.vm_life_guard_dimmed, guardAppliedPct), ToastKind.INFO, logError = false)
                }
            }
            temp != null && temp < limit - 4f && guardAppliedPct < target -> {
                guardAppliedPct = minOf(target, guardAppliedPct + 5)
                runCatching { services.applyRealBacklight(guardAppliedPct) }.getOrNull()?.getOrNull()
                    ?.let { actual -> _ui.update { it.copy(realBacklightPct = actual, socTempC = temp) } }
            }
        }
    }

    private fun flushPanelCounters() {
        if (pendingPanelSec <= 0) return
        val addPanel = pendingPanelSec
        val addWeighted = pendingWeightedSec
        val addHigh = pendingHighSec
        pendingPanelSec = 0
        pendingWeightedSec = 0
        pendingHighSec = 0
        val current = _ui.value
        val nextPanel = current.panelSeconds + addPanel
        val nextWeighted = current.panelWeightedSeconds + addWeighted
        val nextHigh = current.panelHighSeconds + addHigh
        _ui.update {
            it.copy(
                panelSeconds = nextPanel,
                panelWeightedSeconds = nextWeighted,
                panelHighSeconds = nextHigh,
            )
        }
        panelFlushJob?.cancel()
        panelFlushJob = safeLaunchJob {
            prefsStore.update {
                it.copy(
                    panelSeconds = nextPanel,
                    panelWeightedSeconds = nextWeighted,
                    panelHighSeconds = nextHigh,
                )
            }
        }
    }

    // ---------------------------------------------------------- conexao --

    fun selectTab(tab: Tab) {
        val previous = _ui.value.tab
        if (previous != Tab.APPS && tab == Tab.APPS) {
            appsVerifiedForEntry = false
        } else if (previous == Tab.APPS && tab != Tab.APPS) {
            cancelPendingAppsVerification()
        }
        _ui.update { it.copy(tab = tab) }
        when (tab) {
            Tab.HOME -> safeLaunch { ensureMirrorInternal() }
            Tab.APPS -> appsShown()
            Tab.FILES -> reloadFiles()
            Tab.PERF -> refreshPerf()
            Tab.LIFE -> refreshLifeState()
            else -> Unit
        }
    }

    fun reconnect() {
        if (!reconnecting.compareAndSet(false, true)) {
            note(str(R.string.vm_already_reconnecting), ToastKind.INFO)
            return
        }
        note(str(R.string.vm_reconnecting_to_projector), ToastKind.INFO)
        safeLaunch {
            try {
                val result = try {
                    adb.reconnect()
                } catch (t: Throwable) {
                    Result.failure<Unit>(t)
                }
                applyReconnectResult(result, showMessages = true)
            } catch (t: Throwable) {
                note(str(R.string.vm_reconnect_failed, trunc(t.message, 110)), ToastKind.ERROR)
                toast(str(R.string.vm_reconnect_failed_toast), ToastKind.ERROR, logError = false)
                handleOnline(false)
            } finally {
                reconnecting.set(false)
            }
        }
    }

    fun setHost(raw: String) {
        val host = sanitizeHost(raw)
        if (host == null) {
            noteAndToast(
                str(R.string.vm_invalid_address),
                ToastKind.ERROR,
            )
            return
        }
        safeLaunch {
            prefsStore.update { it.copy(host = host) }
            adb.setHost(host)
            _ui.update { it.copy(prefs = it.prefs.copy(host = host)) }
            note(str(R.string.vm_address_saved_reconnecting, host), ToastKind.INFO)
            reconnect()
        }
    }

    fun pair(pairAddress: String, code: String) {
        val trimmed = pairAddress.trim()
        if (trimmed.isBlank() || code.isBlank()) {
            noteAndToast(str(R.string.vm_pair_fill_fields), ToastKind.ERROR)
            return
        }
        val (hostName, port) = splitHost(trimmed)
        val pairHost = "$hostName:$port"
        note(str(R.string.vm_pairing_with, pairHost), ToastKind.INFO)
        safeLaunch {
            val result = try {
                adb.pair(pairHost, code.trim())
            } catch (t: Throwable) {
                Result.failure<Unit>(t)
            }
            if (result.isSuccess) {
                val connected = try {
                    adb.connect()
                } catch (_: Throwable) {
                    Result.failure<Unit>(Throwable(str(R.string.vm_no_response)))
                }
                if (connected.isSuccess) {
                    note(str(R.string.vm_paired_connected, adb.host.value), ToastKind.OK)
                    toast(str(R.string.vm_paired_connected, adb.host.value), ToastKind.OK)
                    handleOnline(true)
                } else {
                    noteAndToast(
                        str(R.string.vm_pair_connect_hint),
                        ToastKind.OK,
                    )
                }
            } else {
                note(str(R.string.vm_pair_failed_msg, trunc(failureDetail(result.exceptionOrNull()), 140)), ToastKind.ERROR)
                toast(str(R.string.vm_pair_failed_toast), ToastKind.ERROR)
            }
        }
    }

    fun setPersistentAdbPort() {
        note(str(R.string.vm_persistent_port_start), ToastKind.INFO)
        safeLaunch {
            val status = adb.checkRoot()
            if (status.available != true) {
                noteAndToast(str(R.string.vm_persistent_port_no_root), ToastKind.ERROR)
                return@safeLaunch
            }
            // Restart adbd from a detached shell: the restart would kill
            // the very stream carrying this command, so a synchronous
            // result is meaningless. Save host :5555 first, then poll.
            val result = try {
                adb.rootShell("(sleep 1; setprop persist.adb.tcp.port 5555; setprop service.adb.tcp.port 5555; stop adbd; start adbd) >/dev/null 2>&1 &")
            } catch (t: Throwable) {
                if (t is CancellationException) throw t
                ShellResult(1, "", t.message ?: str(R.string.vm_no_response))
            }
            if (!result.ok) {
                note(str(R.string.vm_persistent_port_failed, shellDetail(result, 140)), ToastKind.ERROR)
                toast(str(R.string.vm_persistent_port_failed_toast), ToastKind.ERROR)
                return@safeLaunch
            }
            val (hostName, port) = splitHost(prefsFlow.value.host)
            if (port != 5555) {
                prefsStore.update { it.copy(host = "$hostName:5555") }
                adb.setHost("$hostName:5555")
            }
            note(str(R.string.vm_persistent_port_ok, adb.host.value), ToastKind.OK)
            var connected = false
            for (attempt in 0 until 10) {
                delay(2_000)
                connected = try {
                    adb.reconnect().isSuccess
                } catch (t: Throwable) {
                    if (t is CancellationException) throw t
                    false
                }
                if (connected) break
            }
            if (connected) {
                handleOnline(true)
            } else {
                note(str(R.string.vm_persistent_port_reconnect_failed, adb.host.value), ToastKind.ERROR)
                handleOnline(false)
            }
        }
    }

    // ------------------------------------------------------------ espelho --

    fun attachMirrorSurface(surface: Surface?) {
        mirrorSurfaceToken = surface
        lastMirrorFrameAtMs = 0L
        scrcpy.attachSurface(surface)
        _mirrorFrameAge.value = -1L
    }

    /** A late destroy callback from an old view must not detach the new surface. */
    fun detachMirrorSurface(surface: Surface?) {
        if (surface != null && surface !== mirrorSurfaceToken) return
        mirrorSurfaceToken = null
        lastMirrorFrameAtMs = 0L
        scrcpy.attachSurface(null)
        _mirrorFrameAge.value = -1L
    }

    fun noteMirrorFrame() {
        lastMirrorFrameAtMs = SystemClock.elapsedRealtime()
    }

    fun updateMirrorView(width: Int, height: Int) {
        val w = width.coerceAtLeast(0)
        val h = height.coerceAtLeast(0)
        if (w == viewWidth && h == viewHeight) return
        viewWidth = w
        viewHeight = h
        scrcpy.setViewSize(viewWidth, viewHeight)
    }

    private suspend fun ensureControlInternal() {
        if (!appForeground || !adb.online.value || scrcpy.isReady() || scrcpy.isControlReady()) return
        scrcpy.setDisplayOff(_ui.value.blackout)
        val started = runCatching { scrcpy.startControl() }.getOrDefault(false)
        if (started && _ui.value.blackout) scrcpy.setDisplayPower(false)
    }

    private fun mirrorBackoffMs(): Long {
        mirrorFailStreak = (mirrorFailStreak + 1).coerceAtMost(6)
        return (2_500L shl (mirrorFailStreak - 1)).coerceAtMost(30_000L)
    }

    private fun handleMirrorProgress(attempt: Int, message: String) {
        note(message, ToastKind.INFO)
        if (attempt == mirrorAttemptId) {
            _ui.update { it.copy(mirrorProgress = trunc(message, 120)) }
        }
    }

    private suspend fun mirrorWatchdog() {
        val now = SystemClock.elapsedRealtime()
        val frameAge = if (lastMirrorFrameAtMs > 0L) {
            (now - lastMirrorFrameAtMs).coerceAtLeast(0L)
        } else {
            -1L
        }
        val bucket = when {
            frameAge < 0L -> -1L
            frameAge < 1500L -> frameAge / 500L
            frameAge < 5000L -> frameAge / 1000L
            else -> 99L
        }
        if (bucket != lastMirrorFrameBucket) {
            lastMirrorFrameBucket = bucket
            _mirrorFrameAge.value = frameAge
        }
        val state = _ui.value
        if (!state.prefs.mirror || !appForeground) return

        if (state.mirrorBusy || state.mirrorState == MirrorState.STARTING) {
            val since = mirrorBusySinceMs
            if (since <= 0L || now - since <= MIRROR_START_TIMEOUT_MS) return
            mirrorAttemptId++
            mirrorBusySinceMs = 0L
            mirrorRetryAfterMs = now + mirrorBackoffMs()
            scrcpy.stop()
            val message = str(R.string.vm_mirror_slow_start)
            _ui.update {
                it.copy(
                    mirrorState = MirrorState.OFF,
                    mirrorBusy = false,
                    mirrorError = message,
                    mirrorProgress = "",
                )
            }
            noteAndToast(message, ToastKind.ERROR)
            return
        }

        if (state.mirrorState == MirrorState.ON) {
            if (_ui.value.mirrorBusy) return
            if (!scrcpy.isReady() && now >= mirrorRetryAfterMs) {
                mirrorRetryAfterMs = now + 4_000L
                safeLaunch { restartMirrorInternal(announce = false) }
                return
            }
            val decoderError = scrcpy.decoderError()
            if (decoderError.isNotBlank() && now >= mirrorRetryAfterMs) {
                mirrorRetryAfterMs = now + 5_000L
                val message = str(R.string.vm_mirror_decoder_failed, trunc(decoderError, 140))
                _ui.update { it.copy(mirrorError = message) }
                note(message, ToastKind.ERROR)
                safeLaunch { restartMirrorInternal(announce = false) }
                return
            }
            if (state.tab != Tab.HOME) return
            val packetAge = scrcpy.lastPacketAgeMs()
            val streamStalled = packetAge < 0L || packetAge > MIRROR_NO_FRAME_TIMEOUT_MS
            if (frameAge > MIRROR_NO_FRAME_TIMEOUT_MS && streamStalled && now >= mirrorRetryAfterMs) {
                mirrorRetryAfterMs = now + 5_000L
                noteAndToast(str(R.string.vm_mirror_no_frames), ToastKind.ERROR)
                safeLaunch { restartMirrorInternal(announce = false) }
            }
        }
    }

    private suspend fun ensureMirrorInternal() {
        val state = _ui.value
        if (!state.prefs.mirror || !adb.online.value || !appForeground) return
        if (scrcpy.isReady() || state.mirrorBusy) return
        val now = SystemClock.elapsedRealtime()
        if (now < mirrorRetryAfterMs) return
        if (!mirrorStarting.compareAndSet(false, true)) return
        val attempt = ++mirrorAttemptId
        mirrorBusySinceMs = now
        _ui.update {
            it.copy(mirrorBusy = true, mirrorError = "", mirrorProgress = str(R.string.vm_mirror_starting))
        }
        try {
            scrcpy.setDisplayOff(_ui.value.blackout)
            val ok = scrcpy.start { message -> handleMirrorProgress(attempt, message) }
            if (attempt != mirrorAttemptId) return
            if (ok) {
                mirrorFailStreak = 0
                // The video session carries its own control stream; a separate
                // control-only server would only add load on the projector.
                scrcpy.stopControl()
                _ui.update { it.copy(mirrorError = "", mirrorProgress = "") }
                if (_ui.value.blackout) scrcpy.setDisplayPower(false)
            } else {
                mirrorRetryAfterMs = SystemClock.elapsedRealtime() + mirrorBackoffMs()
                val reason = scrcpy.error.value.ifBlank { str(R.string.vm_mirror_not_started_reason) }
                _ui.update { it.copy(mirrorError = reason, mirrorProgress = "") }
                note(str(R.string.vm_mirror_reason_note, trunc(reason, 140)), ToastKind.ERROR)
            }
            refreshScreenshot()
        } catch (t: Throwable) {
            if (attempt == mirrorAttemptId) {
                mirrorRetryAfterMs = SystemClock.elapsedRealtime() + mirrorBackoffMs()
                val reason = trunc(t.message ?: str(R.string.vm_fallback_failed), 140)
                _ui.update { it.copy(mirrorError = reason, mirrorProgress = "") }
                note(str(R.string.vm_mirror_reason_note, reason), ToastKind.ERROR)
            }
        } finally {
            if (attempt == mirrorAttemptId) {
                mirrorBusySinceMs = 0L
                _ui.update { it.copy(mirrorBusy = false) }
            }
            mirrorStarting.set(false)
        }
    }

    private suspend fun restartMirrorInternal(announce: Boolean) {
        if (!adb.online.value || _ui.value.mirrorBusy) return
        if (!mirrorStarting.compareAndSet(false, true)) return
        val attempt = ++mirrorAttemptId
        mirrorBusySinceMs = SystemClock.elapsedRealtime()
        _ui.update {
            it.copy(mirrorBusy = true, mirrorError = "", mirrorProgress = str(R.string.vm_mirror_restarting))
        }
        if (announce) note(str(R.string.vm_mirror_starting_improved), ToastKind.INFO)
        try {
            scrcpy.setDisplayOff(_ui.value.blackout)
            scrcpy.stop()
            val ok = scrcpy.start { message -> handleMirrorProgress(attempt, message) }
            if (attempt != mirrorAttemptId) return
            if (ok) {
                mirrorFailStreak = 0
                scrcpy.stopControl()
                _ui.update { it.copy(mirrorError = "", mirrorProgress = "") }
                if (_ui.value.blackout) scrcpy.setDisplayPower(false)
                if (announce) {
                    note(str(R.string.vm_mirror_active_note), ToastKind.OK)
                    toast(str(R.string.vm_mirror_active_toast), ToastKind.OK)
                }
            } else {
                mirrorRetryAfterMs = SystemClock.elapsedRealtime() + mirrorBackoffMs()
                val reason = scrcpy.error.value.ifBlank { str(R.string.vm_unknown_reason) }
                _ui.update { it.copy(mirrorError = reason, mirrorProgress = "") }
                note(str(R.string.vm_mirror_failed_note, trunc(reason, 320)), ToastKind.ERROR)
                if (announce) toast(str(R.string.vm_mirror_failed_detail_toast), ToastKind.ERROR, logError = false)
            }
        } catch (t: Throwable) {
            if (attempt == mirrorAttemptId) {
                mirrorRetryAfterMs = SystemClock.elapsedRealtime() + mirrorBackoffMs()
                val reason = trunc(failureDetail(t), 320)
                _ui.update { it.copy(mirrorError = reason, mirrorProgress = "") }
                note(str(R.string.vm_mirror_failed_note, reason), ToastKind.ERROR)
                if (announce) toast(str(R.string.vm_mirror_failed_detail_toast), ToastKind.ERROR, logError = false)
            }
        } finally {
            if (attempt == mirrorAttemptId) {
                mirrorBusySinceMs = 0L
                _ui.update { it.copy(mirrorBusy = false) }
                refreshScreenshot()
            }
            mirrorStarting.set(false)
        }
    }

    fun startMirror() {
        if (!adb.online.value) {
            noteAndToast(str(R.string.vm_connect_first), ToastKind.ERROR)
            return
        }
        if (_ui.value.mirrorBusy) {
            noteAndToast(str(R.string.vm_mirror_already_starting), ToastKind.INFO)
            return
        }
        if (!_ui.value.prefs.mirror) {
            safeLaunch {
                prefsStore.update { it.copy(mirror = true) }
                _ui.update { it.copy(prefs = it.prefs.copy(mirror = true)) }
                mirrorRetryAfterMs = 0L
                restartMirrorInternal(announce = true)
            }
            return
        }
        safeLaunch { restartMirrorInternal(announce = true) }
    }

    fun stopMirror() {
        mirrorAttemptId++
        mirrorBusySinceMs = 0L
        mirrorFailStreak = 0
        scrcpy.stop()
        // Best-effort cleanup of any orphan scrcpy server. Do not touch projector
        // media/HAL state here; software decode is controlled only by the explicit
        // settings toggle.
        safeLaunch {
            runCatching { services.killScrcpyServers() }
        }
        mirrorRetryAfterMs = 0L
        lastMirrorFrameAtMs = 0L
        _ui.update {
            it.copy(
                mirrorState = MirrorState.OFF,
                mirrorBusy = false,
                mirrorError = "",
                mirrorProgress = "",
            )
        }
        toast(str(R.string.vm_mirror_disabled_toast), ToastKind.INFO)
        safeLaunch { refreshScreenshot() }
    }

    fun screenTouch(action: Int, x: Float, y: Float) {
        if (action == TOUCH_HOVER && !scrcpy.isReady()) return
        val mirrorReady = scrcpy.isReady()
        val device = if (mirrorReady) scrcpy.screenToDevice(x, y) else mapFallbackTouch(x, y)
        if (mirrorReady) {
            scrcpy.sendTouch(action, device.first, device.second)
            return
        }
        when (action) {
            0 -> {
                touchStart = device
                touchLast = device
                touchStartMs = SystemClock.elapsedRealtime()
            }
            2 -> touchLast = device
            1 -> {
                val start = touchStart ?: device
                val end = touchLast ?: device
                val duration = (SystemClock.elapsedRealtime() - touchStartMs)
                    .coerceIn(50L, 3_000L).toInt()
                touchStart = null
                touchLast = null
                touchStartMs = 0L
                safeLaunch {
                    val command = "input swipe ${start.first} ${start.second} " +
                        "${end.first} ${end.second} $duration"
                    val result = adb.shell(command)
                    if (!result.ok) toast(str(R.string.vm_touch_failed, shellDetail(result, 70)), ToastKind.ERROR)
                }
            }
        }
    }

    private fun mapFallbackTouch(x: Float, y: Float): Pair<Int, Int> {
        val state = _ui.value
        val size = state.screenshot?.let { it.width to it.height }
            ?: parseDisplaySize(state.deviceInfo.wmSize)
            ?: return 0 to 0
        val (deviceW, deviceH) = size
        if (viewWidth <= 0 || viewHeight <= 0) return 0 to 0
        val scale = minOf(viewWidth.toFloat() / deviceW, viewHeight.toFloat() / deviceH)
        if (scale <= 0f || scale.isNaN() || scale.isInfinite()) return 0 to 0
        val left = (viewWidth - deviceW * scale) / 2f
        val top = (viewHeight - deviceH * scale) / 2f
        val px = ((x - left) / scale).toInt().coerceIn(0, deviceW - 1)
        val py = ((y - top) / scale).toInt().coerceIn(0, deviceH - 1)
        return px to py
    }

    private fun parseDisplaySize(raw: String): Pair<Int, Int>? {
        val match = DISPLAY_SIZE_REGEX.find(raw) ?: return null
        val width = match.groupValues[1].toIntOrNull() ?: return null
        val height = match.groupValues[2].toIntOrNull() ?: return null
        return if (width > 0 && height > 0) width to height else null
    }

    fun sendKey(code: Int) {
        if (!adb.online.value) {
            toast(str(R.string.vm_projector_disconnected), ToastKind.ERROR)
            return
        }
        if (scrcpy.sendKey(code)) return
        safeLaunch {
            val result = adb.shell("input keyevent $code")
            if (!result.ok) toast(str(R.string.vm_key_failed, shellDetail(result, 70)), ToastKind.ERROR)
        }
    }

    fun sendText(text: String) {
        if (text.isEmpty()) return
        if (scrcpy.sendText(text)) return
        safeLaunch {
            val result = adb.shell(inputTextCommand(text))
            if (!result.ok) toast(str(R.string.vm_text_failed, shellDetail(result, 70)), ToastKind.ERROR)
        }
    }

    // ------------------------------------------------------- screenshot --

    fun refreshScreenshot() {
        if (!screenshotBusy.compareAndSet(false, true)) return
        safeLaunch {
            try {
                val captureEnabled = adb.online.value && !_ui.value.prefs.mirror
                val capture = if (captureEnabled) {
                    runCatching { services.screenshot() }.getOrNull()
                        ?: ScreenshotResult(null, str(R.string.vm_capture_unavailable_lower))
                } else {
                    ScreenshotResult()
                }
                val bytes = capture.bytes
                val bitmap = if (bytes != null && bytes.isNotEmpty()) {
                    withContext(Dispatchers.IO) {
                        runCatching { BitmapFactory.decodeByteArray(bytes, 0, bytes.size) }.getOrNull()
                    }
                } else {
                    null
                }
                if (bitmap == null) {
                    val detail = capture.reason.ifBlank { str(R.string.vm_capture_reason_fallback) }
                    val captureUnavailable = adb.online.value && !_ui.value.prefs.mirror
                    val status = when {
                        !adb.online.value -> str(R.string.vm_screenshot_disconnected)
                        _ui.value.prefs.mirror -> str(R.string.vm_screenshot_waiting_mirror)
                        else -> str(R.string.vm_screenshot_unavailable, detail)
                    }
                    _ui.update { it.copy(screenshot = null, screenshotStatus = status) }
                    if (captureUnavailable) logProblem(status)
                } else {
                    val status = str(
                        R.string.vm_screenshot_done_at,
                        SimpleDateFormat("HH:mm:ss", Locale.getDefault()).format(Date()),
                    )
                    _ui.update { it.copy(screenshot = bitmap, screenshotStatus = status) }
                    // Do not recycle the previous bitmap: Compose may still be
                    // drawing it (fade animations, backgrounded activity) and
                    // drawing a recycled bitmap crashes. Let the GC handle it.
                }
            } finally {
                screenshotBusy.set(false)
            }
        }
    }

    // ------------------------------------------------------------ volume --

    private suspend fun refreshVolumeInternal() {
        if (!adb.online.value) return
        if (SystemClock.elapsedRealtime() - volumeHoldUntilMs <= 2_500L) return
        val info = runCatching { services.getVolume() }.getOrNull() ?: return
        val max = if (info.max > 0) info.max else 15
        val pct = ((info.level.toFloat() / max.toFloat()) * 100f).roundToIntCompat().coerceIn(0, 100)
        _ui.update { it.copy(volumeMax = max, volumePct = pct) }
    }

    fun setVolumePct(pct: Int, recordHold: Boolean = true) {
        val value = clampInt(pct)
        if (recordHold) volumeHoldUntilMs = SystemClock.elapsedRealtime()
        _ui.update { it.copy(volumePct = value) }
        if (adb.online.value) {
            latestVolumeRequest.set(value)
            ensureControlWorkers()
            volumeSendChannel.trySend(value)
        }
    }

    fun nudgeVolume(delta: Int) {
        setVolumePct(_ui.value.volumePct + delta)
    }

    // ------------------------------------------------------- brilho/root --

    private fun applyVdim(pct: Int, warm: Int, contrast: Int, saturation: Int) {
        if (!adb.online.value) return
        ensureControlWorkers()
        vdimSendChannel.trySend(VdimParams(pct, warm, contrast, saturation))
    }

    fun setBrightness(pct: Int, warm: Int? = null, save: Boolean = true) {
        setDisplayParams(pct, warm, null, null, save)
    }

    fun setDisplayParams(
        pct: Int,
        warm: Int? = null,
        contrast: Int? = null,
        saturation: Int? = null,
        save: Boolean = true,
    ) {
        val state = _ui.value
        val nextBright = pct.coerceIn(10, 100)
        val nextWarm = (warm ?: state.warmPct).coerceIn(0, 100)
        val nextContrast = (contrast ?: state.contrastPct).coerceIn(50, 150)
        val nextSaturation = (saturation ?: state.saturationPct).coerceIn(0, 200)
        _ui.update {
            it.copy(
                brightnessPct = nextBright,
                warmPct = nextWarm,
                contrastPct = nextContrast,
                saturationPct = nextSaturation,
            )
        }
        if (save) {
            brightnessSaveJob?.cancel()
            brightnessSaveJob = safeLaunchJob {
                delay(400L)
                prefsStore.update {
                    it.copy(
                        vBright = nextBright,
                        vWarm = nextWarm,
                        vContrast = nextContrast,
                        vSaturation = nextSaturation,
                    )
                }
                _ui.update { current ->
                    current.copy(
                        prefs = current.prefs.copy(
                            vBright = nextBright,
                            vWarm = nextWarm,
                            vContrast = nextContrast,
                            vSaturation = nextSaturation,
                        ),
                    )
                }
            }
        }
        if (adb.online.value) {
            applyVdim(nextBright, nextWarm, nextContrast, nextSaturation)
        } else if (save) {
            noteAndToast(str(R.string.vm_brightness_saved_offline), ToastKind.INFO)
        }
    }

    fun nudgeBrightness(delta: Int) {
        setBrightness(_ui.value.brightnessPct + delta, _ui.value.warmPct)
    }

    fun toggleNight() {
        val state = _ui.value
        val nightActive = state.brightnessPct < 100 || state.warmPct > 0 ||
            state.contrastPct != 100 || state.saturationPct != 100
        if (nightActive) {
            val saveBright = state.brightnessPct.coerceIn(10, 99)
            val saveWarm = state.warmPct.coerceIn(0, 100)
            val saveContrast = state.contrastPct.coerceIn(50, 150)
            val saveSaturation = state.saturationPct.coerceIn(0, 200)
            safeLaunch {
                prefsStore.update {
                    it.copy(
                        nightBright = saveBright,
                        nightWarm = saveWarm,
                        nightContrast = saveContrast,
                        nightSaturation = saveSaturation,
                    )
                }
                _ui.update { current ->
                    current.copy(
                        prefs = current.prefs.copy(
                            nightBright = saveBright,
                            nightWarm = saveWarm,
                            nightContrast = saveContrast,
                            nightSaturation = saveSaturation,
                        ),
                    )
                }
            }
            setDisplayParams(100, 0, 100, 100)
        } else {
            val p = state.prefs
            setDisplayParams(p.nightBright, p.nightWarm, p.nightContrast, p.nightSaturation)
        }
    }

    fun applyBrightnessPreset(pct: Int, warm: Int) {
        setBrightness(pct, warm)
    }

    /**
     * Resets every brightness/contrast/saturation/warmth value (including the
     * saved "night" profile) to neutral and clears the projector-side
     * SurfaceFlinger color matrix/overlay so a stuck tint is removed.
     */
    fun resetDisplaySettings() {
        brightnessSaveJob?.cancel()
        safeLaunch {
            val neutral = Prefs()
            prefsStore.update {
                it.copy(
                    vBright = neutral.vBright,
                    vWarm = neutral.vWarm,
                    vContrast = neutral.vContrast,
                    vSaturation = neutral.vSaturation,
                    nightBright = neutral.nightBright,
                    nightWarm = neutral.nightWarm,
                    nightContrast = neutral.nightContrast,
                    nightSaturation = neutral.nightSaturation,
                )
            }
            _ui.update {
                it.copy(
                    brightnessPct = neutral.vBright,
                    warmPct = neutral.vWarm,
                    contrastPct = neutral.vContrast,
                    saturationPct = neutral.vSaturation,
                    prefs = it.prefs.copy(
                        vBright = neutral.vBright,
                        vWarm = neutral.vWarm,
                        vContrast = neutral.vContrast,
                        vSaturation = neutral.vSaturation,
                        nightBright = neutral.nightBright,
                        nightWarm = neutral.nightWarm,
                        nightContrast = neutral.nightContrast,
                        nightSaturation = neutral.nightSaturation,
                    ),
                )
            }
            if (!adb.online.value) {
                noteAndToast(str(R.string.vm_display_reset_saved_offline), ToastKind.INFO)
                return@safeLaunch
            }
            val result = runCatching { services.restoreProjectorVideoState() }
                .getOrElse { Result.failure(it) }
            if (result.isSuccess) {
                noteAndToast(str(R.string.vm_display_reset_done), ToastKind.OK)
            } else {
                val detail = trunc(result.exceptionOrNull()?.message, 110)
                noteAndToast(str(R.string.vm_display_reset_failed, detail), ToastKind.ERROR)
            }
        }
    }

    // --------------------------------------------------------- vida útil / painel --

    private fun scheduleLifeSave(transform: (Prefs) -> Prefs) {
        lifeSaveJob?.cancel()
        lifeSaveJob = safeLaunchJob {
            delay(300L)
            prefsStore.update(transform)
        }
    }

    /** Real LED backlight target (separate from the virtual brightness filter). 10..100, floor keeps image visible. */
    fun setRealBacklight(pct: Int) {
        val target = pct.coerceIn(10, 100)
        guardAppliedPct = target
        _ui.update { it.copy(lifeBacklightPct = target) }
        scheduleLifeSave { it.copy(lifeBacklightPct = target) }
        _ui.update { it.copy(prefs = it.prefs.copy(lifeBacklightPct = target)) }
        if (adb.online.value) {
            ensureControlWorkers()
            backlightSendChannel.trySend(target)
        }
    }

    fun setLifeThermalGuard(enabled: Boolean) {
        if (!enabled) guardAppliedPct = _ui.value.prefs.lifeBacklightPct
        _ui.update { it.copy(prefs = it.prefs.copy(lifeThermalGuard = enabled)) }
        scheduleLifeSave { it.copy(lifeThermalGuard = enabled) }
        if (!enabled && adb.online.value) {
            ensureControlWorkers()
            backlightSendChannel.trySend(_ui.value.prefs.lifeBacklightPct)
        }
    }

    fun setLifeThermalLimit(celsius: Int) {
        val limit = celsius.coerceIn(75, 100)
        _ui.update { it.copy(prefs = it.prefs.copy(lifeThermalLimitC = limit)) }
        scheduleLifeSave { it.copy(lifeThermalLimitC = limit) }
    }

    fun setCpuCap(mhz: Int) {
        val snapped = snapCpuCapMhz(mhz, _ui.value.cpuFreqsMhz.ifEmpty { listOf(100, 1464) })
        _ui.update { it.copy(cpuCapMhz = snapped) }
        scheduleLifeSave { it.copy(lifeCpuCapMhz = snapped) }
        _ui.update { it.copy(prefs = it.prefs.copy(lifeCpuCapMhz = snapped)) }
        applyCpuLifeNow()
    }

    fun setCpuGovernor(governor: String) {
        _ui.update { it.copy(cpuGovernor = governor) }
        scheduleLifeSave { it.copy(lifeGovernor = governor) }
        _ui.update { it.copy(prefs = it.prefs.copy(lifeGovernor = governor)) }
        applyCpuLifeNow()
    }

    private fun applyCpuLifeNow() {
        if (!adb.online.value) return
        val s = _ui.value
        val stockMax = s.cpuStockMaxMhz.takeIf { it > 0 } ?: (s.cpuFreqsMhz.maxOrNull() ?: 1464)
        safeLaunch {
            val result = runCatching { services.applyCpuLife(s.cpuCapMhz, s.cpuGovernor, stockMax) }
                .getOrElse { Result.failure(it) }
            if (result.isFailure) {
                toast(str(R.string.vm_life_cpu_failed, trunc(result.exceptionOrNull()?.message, 80)), ToastKind.ERROR)
            }
        }
    }

    fun setLifeAnimationsOff(off: Boolean) {
        _ui.update { it.copy(prefs = it.prefs.copy(lifeAnimationsOff = off)) }
        scheduleLifeSave { it.copy(lifeAnimationsOff = off) }
        if (adb.online.value) {
            safeLaunch { runCatching { services.setAnimationsOff(off) } }
        }
    }

    /** Strong-sun picture: contrast/saturation only — deliberately does NOT raise the real backlight cap. */
    fun applyDaylightPreset() {
        setDisplayParams(100, 0, 135, 145)
        noteAndToast(str(R.string.vm_life_daylight_done), ToastKind.OK)
    }

    /** Panel-saver picture: real backlight 70%, gentle CPU ceiling (less internal heat), neutral color filter. */
    fun applyPanelSaverPreset() {
        setRealBacklight(70)
        setCpuCap(1_000_000)
        setDisplayParams(100, 0, 100, 100)
        noteAndToast(str(R.string.vm_life_saver_done), ToastKind.OK)
    }

    fun cleanBackgroundApps() {
        if (!adb.online.value) {
            toast(str(R.string.vm_projector_disconnected), ToastKind.ERROR)
            return
        }
        if (_ui.value.lifeBusy) return
        _ui.update { it.copy(lifeBusy = true) }
        safeLaunch {
            try {
                val stopped = runCatching { services.cleanBackgroundAppsSafe() }.getOrDefault(0)
                toast(str(R.string.vm_life_clean_done, stopped), ToastKind.OK, logError = false)
                refreshPerf()
            } finally {
                _ui.update { it.copy(lifeBusy = false) }
            }
        }
    }

    fun resetLifeSettings() {
        val neutral = Prefs()
        guardAppliedPct = neutral.lifeBacklightPct
        _ui.update {
            it.copy(
                lifeBacklightPct = neutral.lifeBacklightPct,
                realBacklightPct = neutral.lifeBacklightPct,
                cpuCapMhz = neutral.lifeCpuCapMhz,
                cpuGovernor = neutral.lifeGovernor,
                prefs = it.prefs.copy(
                    lifeBacklightPct = neutral.lifeBacklightPct,
                    lifeThermalGuard = neutral.lifeThermalGuard,
                    lifeThermalLimitC = neutral.lifeThermalLimitC,
                    lifeCpuCapMhz = neutral.lifeCpuCapMhz,
                    lifeGovernor = neutral.lifeGovernor,
                    lifeAnimationsOff = neutral.lifeAnimationsOff,
                ),
            )
        }
        safeLaunch {
            prefsStore.update {
                it.copy(
                    lifeBacklightPct = neutral.lifeBacklightPct,
                    lifeThermalGuard = neutral.lifeThermalGuard,
                    lifeThermalLimitC = neutral.lifeThermalLimitC,
                    lifeCpuCapMhz = neutral.lifeCpuCapMhz,
                    lifeGovernor = neutral.lifeGovernor,
                    lifeAnimationsOff = neutral.lifeAnimationsOff,
                )
            }
            if (adb.online.value) {
                runCatching { services.applyRealBacklight(neutral.lifeBacklightPct) }
                val stock = _ui.value.cpuFreqsMhz.maxOrNull()?.takeIf { it > 0 } ?: 1464
                runCatching { services.applyCpuLife(0, neutral.lifeGovernor, stock) }
                runCatching { services.setAnimationsOff(false) }
            }
            toast(str(R.string.vm_life_reset_done), ToastKind.OK, logError = false)
        }
    }

    fun refreshLifeState() {
        safeLaunch { refreshLifeStateInternal() }
    }

    private suspend fun refreshLifeStateInternal() {
        if (!adb.online.value) return
        val cpu = runCatching { services.probeCpuLife() }.getOrNull()
        val backlight = runCatching { services.readRealBacklightPct() }.getOrNull()
        val temp = runCatching { services.readSocTempC() }.getOrNull()
        val overlays = runCatching { services.overlaysDisabled() }.getOrNull()
        val swDecode = runCatching { services.isSoftwareDecodeOn() }.getOrNull()
        val prefsNow = prefsFlow.value
        _ui.update {
            it.copy(
                cpuFreqsMhz = cpu?.frequenciesMhz?.takeIf { f -> f.isNotEmpty() } ?: it.cpuFreqsMhz,
                cpuGovernors = cpu?.governors?.takeIf { g -> g.isNotEmpty() } ?: it.cpuGovernors,
                cpuGovernor = if (cpu != null && cpu.governor.isNotBlank()) prefsNow.lifeGovernor else it.cpuGovernor,
                cpuCurrentMhz = cpu?.currentMhz ?: it.cpuCurrentMhz,
                cpuStockMaxMhz = cpu?.maxMhz?.takeIf { m -> m > 0 } ?: it.cpuStockMaxMhz,
                realBacklightPct = backlight ?: it.realBacklightPct,
                socTempC = temp ?: it.socTempC,
                overlaysDisabled = overlays ?: it.overlaysDisabled,
                softwareDecodeOn = swDecode ?: it.softwareDecodeOn,
            )
        }
        // Sync the separate software-decode toggle with what the device actually has.
        if (swDecode != null && prefsNow.rootFixSoftwareDecode != swDecode) {
            _ui.update { it.copy(prefs = it.prefs.copy(rootFixSoftwareDecode = swDecode)) }
            safeLaunch { prefsStore.update { p -> p.copy(rootFixSoftwareDecode = swDecode) } }
        }
        // Reapply saved life settings that the device may have lost (reboot/new session).
        if (prefsNow.lifeBacklightPct < 100) {
            ensureControlWorkers()
            backlightSendChannel.trySend(prefsNow.lifeBacklightPct)
            guardAppliedPct = prefsNow.lifeBacklightPct
        }
        if (prefsNow.lifeCpuCapMhz != 0) applyCpuLifeNow()
        if (prefsNow.lifeAnimationsOff) {
            safeLaunch { runCatching { services.setAnimationsOff(true) } }
        }
    }

    private suspend fun applyVideoFixInternal(disable: Boolean): Result<Unit> =
        services.applyVideoFix(disable = disable)

    private suspend fun refreshRootFeatures() {
        val status = runCatching { adb.checkRoot() }.getOrElse {
            RootStatus(available = false, detail = trunc(it.message, 90))
        }
        _ui.update { it.copy(rootStatus = status) }
        if (status.available != true) return
        // Do not auto-apply projector-side side effects on connect/open: no media/HAL
        // restart, no global SurfaceFlinger 1008, and no automatic color-matrix
        // reapply. Those actions remain available only through explicit user controls.
        scrcpy.resetRootFixes()
    }

    fun setRootFix(enabled: Boolean) {
        val previous = prefsFlow.value.rootFixVideo
        _ui.update { it.copy(prefs = it.prefs.copy(rootFixVideo = enabled)) }
        scrcpy.resetRootFixes()
        safeLaunch {
            prefsStore.update { it.copy(rootFixVideo = enabled) }
            if (!adb.online.value) return@safeLaunch
            // Overlay fix only (manual toggle). Software decode is a separate explicit toggle.
            val applied = runCatching {
                applyVideoFixInternal(disable = enabled)
            }.getOrNull()?.isSuccess == true
            if (applied) {
                val message = if (enabled) str(R.string.vm_root_video_fixed) else str(R.string.vm_root_video_restored)
                noteAndToast(message, ToastKind.OK)
            } else {
                prefsStore.update { it.copy(rootFixVideo = previous) }
                _ui.update { it.copy(prefs = it.prefs.copy(rootFixVideo = previous)) }
                val message = str(
                    R.string.vm_root_video_needed,
                    if (enabled) str(R.string.vm_root_fix_verb_correct) else str(R.string.vm_root_fix_verb_restore),
                )
                noteAndToast(message, ToastKind.ERROR)
            }
        }
    }

    /**
     * Separate heavy toggle: force software video decode. Applied alone (never
     * bundled with the overlay fix) and reverted cleanly on failure.
     */
    fun setRootFixSoftware(enabled: Boolean) {
        val previous = prefsFlow.value.rootFixSoftwareDecode
        _ui.update { it.copy(prefs = it.prefs.copy(rootFixSoftwareDecode = enabled)) }
        safeLaunch {
            prefsStore.update { it.copy(rootFixSoftwareDecode = enabled) }
            if (!adb.online.value) return@safeLaunch
            val applied = runCatching { services.setSoftwareVideoDecode(enable = enabled) }
                .getOrNull()?.isSuccess == true
            if (applied) {
                _ui.update { it.copy(softwareDecodeOn = enabled) }
                noteAndToast(
                    str(if (enabled) R.string.vm_root_swdecode_on else R.string.vm_root_swdecode_off),
                    ToastKind.OK,
                )
            } else {
                prefsStore.update { it.copy(rootFixSoftwareDecode = previous) }
                _ui.update { it.copy(prefs = it.prefs.copy(rootFixSoftwareDecode = previous)) }
                noteAndToast(str(R.string.vm_root_swdecode_failed), ToastKind.ERROR)
            }
        }
    }

    fun setAmbientLight(enabled: Boolean) {
        _ui.update { it.copy(prefs = it.prefs.copy(ambientLight = enabled)) }
        safeLaunch { prefsStore.update { it.copy(ambientLight = enabled) } }
    }

    fun setUiBlur(enabled: Boolean) {
        _ui.update { it.copy(prefs = it.prefs.copy(uiBlur = enabled)) }
        safeLaunch { prefsStore.update { it.copy(uiBlur = enabled) } }
    }

    fun setThemeStyle(style: String) {
        _ui.update { it.copy(prefs = it.prefs.copy(themeStyle = style)) }
        safeLaunch { prefsStore.update { it.copy(themeStyle = style) } }
    }

    fun setThemeSource(source: String) {
        _ui.update { it.copy(prefs = it.prefs.copy(themeSource = source)) }
        safeLaunch { prefsStore.update { it.copy(themeSource = source) } }
    }

    fun setThemeSeed(seed: Int) {
        if (seed == 0) return
        _ui.update { if (it.prefs.themeSeed == seed) it else it.copy(prefs = it.prefs.copy(themeSeed = seed)) }
        safeLaunch { prefsStore.update { if (it.themeSeed == seed) it else it.copy(themeSeed = seed) } }
    }
    // --------------------------------------------------------- preferencias --

    fun setVerboseErrors(enabled: Boolean) {
        _ui.update {
            it.copy(
                prefs = it.prefs.copy(verboseErrors = enabled),
                errorLog = if (enabled) it.errorLog else emptyList(),
            )
        }
        safeLaunch { prefsStore.update { it.copy(verboseErrors = enabled) } }
    }

    fun notifyDiagnosticCopied() {
        toast(str(R.string.settings_diag_copied), ToastKind.OK, logError = false)
    }

    fun clearErrorLog() {
        _ui.update { it.copy(errorLog = emptyList()) }
    }

    fun setMirrorTierPin(pin: Int) {
        val clamped = pin.coerceIn(-1, 3)
        scrcpy.setTierPin(clamped)
        _ui.update { it.copy(prefs = it.prefs.copy(mirrorTierPin = clamped)) }
        safeLaunch { prefsStore.update { it.copy(mirrorTierPin = clamped) } }
        if (adb.online.value && _ui.value.prefs.mirror && scrcpy.isReady()) {
            safeLaunch { restartMirrorInternal(announce = false) }
        }
    }

    fun setMirrorEnabled(enabled: Boolean) {
        _ui.update { it.copy(prefs = it.prefs.copy(mirror = enabled)) }
        safeLaunch { prefsStore.update { it.copy(mirror = enabled) } }
        if (!enabled) {
            stopMirror()
            scrcpy.resetTier()
        } else {
            mirrorRetryAfterMs = 0L
            safeLaunch { ensureMirrorInternal() }
        }
    }

    fun refreshSettings() {
        safeLaunch { refreshSettingsInternal() }
    }

    private suspend fun refreshSettingsInternal() {
        runCatching { adb.cachedRootStatus() }.getOrNull()?.let { cached ->
            _ui.update { it.copy(rootStatus = cached) }
        }
        refreshDeviceInfoInternal()
    }

    fun wakeScreen() {
        if (_ui.value.blackout) setBlackout(false)
        sendKey(224)
    }

    fun setBlackout(on: Boolean) {
        if (!adb.online.value) {
            toast(str(R.string.vm_projector_disconnected), ToastKind.ERROR)
            return
        }
        scrcpy.setDisplayOff(on)
        if (on) {
            safeLaunch {
                _ui.update { it.copy(blackout = true) }
                val viaScrcpy = runCatching { scrcpy.setDisplayPower(false) }.getOrDefault(false)
                if (viaScrcpy) {
                    toast(str(R.string.vm_blackout_off_toast), ToastKind.OK)
                } else {
                    _ui.update { it.copy(blackout = false) }
                    toast(str(R.string.vm_blackout_failed), ToastKind.ERROR)
                }
                refreshScreenshot()
            }
        } else {
            _ui.update { it.copy(blackout = false) }
            safeLaunch {
                scrcpy.setDisplayPower(true)
                toast(str(R.string.vm_blackout_restored), ToastKind.OK)
                refreshScreenshot()
            }
        }
    }

    // ---------------------------------------------------------------- perf --

    fun refreshPerf() {
        if (!adb.online.value) return
        safeLaunch {
            refreshDeviceInfoInternal()
            refreshPerfInternal()
        }
    }

    private suspend fun refreshDeviceInfoInternal() {
        if (!adb.online.value || !deviceBusy.compareAndSet(false, true)) return
        try {
            val info = runCatching { services.deviceFullInfo() }.getOrNull() ?: return
            _ui.update { it.copy(deviceInfo = info) }
        } finally {
            deviceBusy.set(false)
        }
    }

    private suspend fun refreshPerfInternal() {
        if (!adb.online.value || !perfBusy.compareAndSet(false, true)) return
        try {
            val stats = runCatching { services.devicePerfStats() }.getOrNull() ?: return
            _ui.update { state ->
                state.copy(
                    perf = stats,
                    cpuHistory = (state.cpuHistory + stats.cpuPct).takeLast(40),
                    ramHistory = (state.ramHistory + stats.ramPct).takeLast(40),
                )
            }
        } finally {
            perfBusy.set(false)
        }
    }

    private fun Float.roundToIntCompat(): Int = if (isNaN()) 0 else Math.round(this)

    // ---------------------------------------------------------------- apps --

    fun appsShown() {
        // Trigger exactly one verification per Apps-tab entry (deduped).
        if (_ui.value.tab != Tab.APPS) return
        if (!adb.online.value) return
        if (appsVerifiedForEntry) {
            // Already verified this entry; just refresh running flags.
            safeLaunch { refreshProcessesInternal() }
            return
        }
        if (appsVerifyRunning.get()) return
        if (!isScrcpyReadyForAppsVerify()) {
            scheduleAppsVerificationWhenScrcpyReady(forceIconRefresh = false, manual = false)
            return
        }
        appsVerifiedForEntry = true
        safeLaunch { verifyAppsListOnce(forceIconRefresh = false, manual = false) }
    }

    /** Manual refresh from Apps screen button. Verifies list once and fetches only missing/new icons unless forced. */
    fun loadApps(forceIcons: Boolean = false) {
        if (!adb.online.value) {
            toast(str(R.string.vm_projector_disconnected), ToastKind.ERROR)
            return
        }
        if (_ui.value.tab != Tab.APPS) {
            _ui.update { it.copy(tab = Tab.APPS) }
        }
        // Manual action is explicit user intent; allow one verification run.
        if (appsVerifyRunning.get()) {
            // Do not lose an explicit manual request; queue a single manual verification.
            scheduleAppsVerificationWhenScrcpyReady(forceIconRefresh = forceIcons, manual = true)
            return
        }
        if (!isScrcpyReadyForAppsVerify()) {
            scheduleAppsVerificationWhenScrcpyReady(forceIconRefresh = forceIcons, manual = true)
            return
        }
        appsVerifiedForEntry = true
        safeLaunch { verifyAppsListOnce(forceIconRefresh = forceIcons, manual = true) }
    }

    private fun isScrcpyReadyForAppsVerify(): Boolean = scrcpy.isReady() || scrcpy.isControlReady()

    private fun cancelPendingAppsVerification() {
        appsVerifyPendingJob?.cancel()
        appsVerifyPendingJob = null
        appsVerifyPendingManual = false
    }

    private fun scheduleAppsVerificationWhenScrcpyReady(forceIconRefresh: Boolean, manual: Boolean) {
        val pending = appsVerifyPendingJob
        val action = AppsVerifyPolicy.pendingVerifyAction(
            hasActivePending = pending?.isActive == true,
            activePendingManual = appsVerifyPendingManual,
            incomingManual = manual,
        )
        when (action) {
            AppsVerifyPolicy.PendingVerifyAction.KEEP_EXISTING -> return
            AppsVerifyPolicy.PendingVerifyAction.REPLACE_WITH_MANUAL -> {
                pending?.cancel()
                appsVerifyPendingJob = null
                appsVerifyPendingManual = false
            }
            AppsVerifyPolicy.PendingVerifyAction.START -> Unit
        }
        appsVerifyPendingManual = manual
        appsVerifyPendingJob = safeLaunchJob {
            try {
                val timeoutMs = 60_000L
                val started = SystemClock.elapsedRealtime()
                while (currentCoroutineContext().isActive) {
                    if (_ui.value.tab != Tab.APPS) return@safeLaunchJob
                    if (!adb.online.value) return@safeLaunchJob
                    if (appsVerifiedForEntry && !manual) return@safeLaunchJob
                    if (AppsVerifyPolicy.canVerifyAppsList(
                            tabIsApps = _ui.value.tab == Tab.APPS,
                            online = adb.online.value,
                            videoReady = scrcpy.isReady(),
                            controlReady = scrcpy.isControlReady(),
                            alreadyVerifiedThisEntry = if (manual) false else appsVerifiedForEntry,
                            verifyRunning = appsVerifyRunning.get(),
                        )
                    ) {
                        // Mark verified only when gate is satisfied and we're about to verify.
                        appsVerifiedForEntry = true
                        verifyAppsListOnce(forceIconRefresh = forceIconRefresh, manual = manual)
                        return@safeLaunchJob
                    }
                    if (SystemClock.elapsedRealtime() - started > timeoutMs) return@safeLaunchJob
                    // In screenshot/control-only mode ensure the control session is being established.
                    // Never start video mirror from the apps verification path.
                    if (!scrcpy.isReady() && !scrcpy.isControlReady()) {
                        runCatching { ensureControlInternal() }
                    }
                    delay(500L)
                }
            } finally {
                if (appsVerifyPendingJob?.isActive != true) {
                    appsVerifyPendingJob = null
                    appsVerifyPendingManual = false
                }
            }
        }
    }


    private fun currentAppsDeviceKey(): String = AppsCacheStore.normalizeDeviceKey(adb.host.value)

    private fun preferredAppsCacheDeviceKey(): String {
        val adbKey = currentAppsDeviceKey()
        if (adbKey.isNotBlank()) return adbKey
        val prefKey = AppsCacheStore.normalizeDeviceKey(_ui.value.prefs.host)
        if (prefKey.isNotBlank()) return prefKey
        return appsCacheDeviceKey
    }

    private fun loadAppsCacheFromDisk(requestedKey: String? = null) {
        val token = ++appsCacheLoadToken
        val key = AppsCacheStore.normalizeDeviceKey(requestedKey ?: preferredAppsCacheDeviceKey())
        safeLaunch {
            val result = withContext(Dispatchers.IO) {
                appsCacheMutex.withLock {
                    val snapshot = AppsCacheStore.readSnapshot(appsCacheFile)
                    when {
                        snapshot == null -> Triple<AppsCacheSnapshot?, Boolean, String>(null, false, key)
                        key.isNotBlank() && snapshot.deviceKey.isNotBlank() && snapshot.deviceKey != key -> {
                            // Different device: do not reuse old list/icons.
                            runCatching { appsCacheFile.delete() }
                            clearAppsIconCacheFiles()
                            Triple(null, false, key)
                        }
                        else -> Triple(snapshot, false, key.ifBlank { snapshot.deviceKey })
                    }
                }
            }
            if (token != appsCacheLoadToken) return@safeLaunch
            val (loaded, _, resolvedKey) = result
            appsCacheSnapshot = loaded
            appsCacheLoaded = true
            if (resolvedKey.isNotBlank()) appsCacheDeviceKey = resolvedKey
            if (loaded != null) {
                val hydrated = withContext(Dispatchers.IO) { hydrateAppsFromSnapshot(loaded) }
                _ui.update { state ->
                    // Do not clobber a fresher in-memory list.
                    if (state.appsLoaded) state else state.copy(apps = hydrated, appsLoaded = true)
                }
            } else {
                // Optional migration: labels only, no fake list / no ADB.
                withContext(Dispatchers.IO) { migrateLegacyLabelsOnly() }
            }
        }
    }

    private suspend fun ensureAppsCacheLoaded() {
        if (appsCacheLoaded) return
        val key = preferredAppsCacheDeviceKey()
        val loaded = withContext(Dispatchers.IO) {
            appsCacheMutex.withLock {
                val snapshot = AppsCacheStore.readSnapshot(appsCacheFile)
                when {
                    snapshot == null -> null
                    key.isNotBlank() && snapshot.deviceKey.isNotBlank() && snapshot.deviceKey != key -> {
                        runCatching { appsCacheFile.delete() }
                        clearAppsIconCacheFiles()
                        null
                    }
                    else -> snapshot
                }
            }
        }
        appsCacheSnapshot = loaded
        appsCacheDeviceKey = key.ifBlank { loaded?.deviceKey.orEmpty() }
        appsCacheLoaded = true
        if (loaded != null && !_ui.value.appsLoaded) {
            val hydrated = withContext(Dispatchers.IO) { hydrateAppsFromSnapshot(loaded) }
            _ui.update { state -> if (state.appsLoaded) state else state.copy(apps = hydrated, appsLoaded = true) }
        }
    }

    private fun hydrateAppsFromSnapshot(snapshot: AppsCacheSnapshot): List<AppInfo> {
        loadPersistedLabelsSync()
        return snapshot.items
            .sortedBy { it.label.lowercase(Locale.ROOT).ifBlank { it.packageName.lowercase(Locale.ROOT) } }
            .map { item ->
                val icon = loadCachedIconFileByName(item.iconFile.ifBlank { AppsCacheStore.iconFileNameForPackage(item.packageName) })
                val label = item.label.takeIf { it.isNotBlank() }
                    ?: labelCache[item.packageName]
                    ?: appTitle(item.packageName)
                labelCache[item.packageName] = label
                AppInfo(
                    packageName = item.packageName,
                    activity = item.activity,
                    title = label,
                    running = false,
                    icon = icon,
                )
            }
    }

    private fun migrateLegacyLabelsOnly(): AppsCacheSnapshot? {
        val labelsFile = File(ctx.filesDir, "app_labels.properties")
        if (!labelsFile.exists()) return null
        return try {
            loadPersistedLabelsSync()
            // No reliable package list without ADB; keep labels in memory only.
            // Snapshot remains absent so first Apps verification fetches the real list.
            null
        } catch (_: Throwable) {
            null
        }
    }

    private suspend fun verifyAppsListOnce(forceIconRefresh: Boolean, manual: Boolean) {
        if (!adb.online.value) {
            if (manual) toast(str(R.string.vm_projector_disconnected), ToastKind.ERROR)
            return
        }
        if (!isScrcpyReadyForAppsVerify()) {
            // Hard gate: never list apps before scrcpy is ready.
            if (!manual) appsVerifiedForEntry = false
            scheduleAppsVerificationWhenScrcpyReady(forceIconRefresh = forceIconRefresh, manual = manual)
            return
        }
        if (_ui.value.tab != Tab.APPS && !manual) return
        if (!appsVerifyRunning.compareAndSet(false, true)) return
        val token = ++appsVerifyToken
        try {
            ensureAppsCacheLoaded()
            val key = currentAppsDeviceKey()
            val oldSnapshot = appsCacheSnapshot
            val freshApps = runCatching { services.listLaunchableApps() }.getOrNull()
            if (freshApps == null) {
                if (manual) toast(str(R.string.vm_apps_load_failed), ToastKind.ERROR)
                return
            }
            if (token != appsVerifyToken) return
            val freshEntries = freshApps.map { FreshAppEntry(it.packageName, it.activity, it.title) }
            val diff = AppsCacheStore.diffSnapshot(oldSnapshot, freshEntries) { iconName ->
                val f = iconFileForName(iconName)
                f.exists()
            }

            val now = System.currentTimeMillis()
            val oldByPkg = oldSnapshot?.items.orEmpty().associateBy { it.packageName }

            // Same package set: no icon/metadata fetch; just update verification metadata.
            if (oldSnapshot != null && diff.samePackageSet && !forceIconRefresh) {
                val updatedItems = freshEntries.map { fresh ->
                    val old = oldByPkg[fresh.packageName]
                    val existingFile = old?.iconFile?.ifBlank { AppsCacheStore.iconFileNameForPackage(fresh.packageName) }
                        ?: AppsCacheStore.iconFileNameForPackage(fresh.packageName)
                    val iconExists = iconFileForName(existingFile).exists()
                    val nextState = when {
                        iconExists && old?.iconState == IconState.OK -> IconState.OK
                        iconExists -> IconState.OK
                        old?.iconState == IconState.FAILED_TEMP -> IconState.FAILED_TEMP
                        else -> IconState.MISSING
                    }
                    (old ?: AppsCacheItem(packageName = fresh.packageName)).copy(
                        packageName = fresh.packageName,
                        activity = fresh.activity.ifBlank { old?.activity.orEmpty() },
                        label = old?.label?.takeIf { it.isNotBlank() } ?: labelCache[fresh.packageName] ?: fresh.fallbackLabel,
                        iconFile = existingFile,
                        iconState = nextState,
                        lastSeenAtEpochMs = now,
                    )
                }
                val updatedSnapshot = AppsCacheSnapshot(
                    schemaVersion = APPS_CACHE_SCHEMA_VERSION,
                    deviceKey = key,
                    lastVerifiedAtEpochMs = now,
                    listSignature = AppsCacheStore.computeListSignature(freshEntries.map { it.packageName }),
                    items = updatedItems,
                )
                // Activity changes are already applied in updatedItems (no icon/metadata fetch).
                // Only missing/failed icons are retried.
                val missingIcons = updatedItems.filter { it.iconState != IconState.OK || !iconFileForName(it.iconFile).exists() }
                if (missingIcons.isEmpty()) {
                    persistAppsSnapshot(updatedSnapshot)
                    // mergeFreshListWithCache decodes cached icons from disk:
                    // keep that off the main thread and out of _ui.update.
                    val current = _ui.value
                    val running = current.processes.map { it.name.substringBefore(':') }.toSet()
                    val merged = withContext(Dispatchers.IO) {
                        mergeFreshListWithCache(current.apps, freshEntries, updatedSnapshot, running)
                    }
                    _ui.update { state -> state.copy(apps = merged, appsLoaded = true) }
                    refreshProcessesInternal()
                    return
                }
                // Targeted repair for missing icons only.
                val repaired = repairChangedItems(
                    baseSnapshot = updatedSnapshot,
                    freshEntries = freshEntries,
                    fetchPkgs = missingIcons.map { it.packageName }.distinct(),
                    forceIcons = false,
                    now = now,
                    key = key,
                )
                persistAppsSnapshot(repaired)
                updateUiFromSnapshot(repaired, freshEntries)
                refreshProcessesInternal()
                return
            }

            // First load or real diff.
            val baseItems = LinkedHashMap<String, AppsCacheItem>()
            for (entry in freshEntries) {
                val old = oldByPkg[entry.packageName]
                val iconName = old?.iconFile?.ifBlank { AppsCacheStore.iconFileNameForPackage(entry.packageName) }
                    ?: AppsCacheStore.iconFileNameForPackage(entry.packageName)
                val iconExists = iconFileForName(iconName).exists()
                baseItems[entry.packageName] = (old ?: AppsCacheItem(packageName = entry.packageName)).copy(
                    packageName = entry.packageName,
                    activity = entry.activity.ifBlank { old?.activity.orEmpty() },
                    label = old?.label?.takeIf { it.isNotBlank() } ?: labelCache[entry.packageName] ?: entry.fallbackLabel,
                    iconFile = iconName,
                    iconState = when {
                        old == null -> IconState.MISSING
                        iconExists && old.iconState == IconState.OK -> IconState.OK
                        iconExists -> IconState.OK
                        old.iconState == IconState.FAILED_TEMP -> IconState.FAILED_TEMP
                        else -> IconState.MISSING
                    },
                    lastSeenAtEpochMs = now,
                )
            }
            // Remove icons for removed packages only.
            deleteRemovedIcons(diff.removed)

            val baseSnapshot = AppsCacheSnapshot(
                schemaVersion = APPS_CACHE_SCHEMA_VERSION,
                deviceKey = key,
                lastVerifiedAtEpochMs = now,
                listSignature = AppsCacheStore.computeListSignature(freshEntries.map { it.packageName }),
                items = baseItems.values.toList(),
            )

            val pkgsToFetch = when {
                oldSnapshot == null -> freshEntries.map { it.packageName } // initial load: all, but throttled
                forceIconRefresh -> freshEntries.map { it.packageName }.filter { pkg ->
                    val item = baseItems[pkg]
                    val iconMissing = item == null || item.iconState != IconState.OK || !iconFileForName(item.iconFile).exists()
                    iconMissing || oldByPkg[pkg] == null
                }
                else -> (diff.added.map { it.packageName } + diff.iconRetry.map { it.packageName }).distinct()
            }

            val finalSnapshot = if (pkgsToFetch.isEmpty()) {
                baseSnapshot
            } else {
                // Show base list immediately (labels/icons from cache) while fetching missing ones.
                updateUiFromSnapshot(baseSnapshot, freshEntries)
                repairChangedItems(
                    baseSnapshot = baseSnapshot,
                    freshEntries = freshEntries,
                    fetchPkgs = pkgsToFetch,
                    forceIcons = forceIconRefresh,
                    now = now,
                    key = key,
                )
            }

            persistAppsSnapshot(finalSnapshot)
            updateUiFromSnapshot(finalSnapshot, freshEntries)
            refreshProcessesInternal()
        } finally {
            appsVerifyRunning.set(false)
        }
    }

    private suspend fun repairChangedItems(
        baseSnapshot: AppsCacheSnapshot,
        freshEntries: List<FreshAppEntry>,
        fetchPkgs: List<String>,
        forceIcons: Boolean,
        now: Long,
        key: String,
    ): AppsCacheSnapshot {
        val mutable = baseSnapshot.items.associateBy { it.packageName }.toMutableMap()
        val freshByPkg = freshEntries.associateBy { it.packageName }
        val semaphore = Semaphore(2)
        withContext(Dispatchers.IO) {
            coroutineScope {
                fetchPkgs.map { pkg ->
                    async {
                        semaphore.withPermit {
                            if (!adb.online.value) return@withPermit
                            val fresh = freshByPkg[pkg] ?: return@withPermit
                            val existing = mutable[pkg]
                            val needIcon = forceIcons || existing == null || existing.iconState != IconState.OK || !iconFileForName(existing.iconFile.ifBlank { AppsCacheStore.iconFileNameForPackage(pkg) }).exists()
                            val needLabel = existing?.label.isNullOrBlank() || labelCache[pkg].isNullOrBlank()
                            var iconState = existing?.iconState ?: IconState.MISSING
                            var iconName = existing?.iconFile?.ifBlank { AppsCacheStore.iconFileNameForPackage(pkg) }
                                ?: AppsCacheStore.iconFileNameForPackage(pkg)
                            var label = existing?.label?.takeIf { it.isNotBlank() } ?: labelCache[pkg] ?: fresh.fallbackLabel

                            if (needIcon || needLabel) {
                                val meta = runCatching { services.extractAppMeta(pkg) }.getOrDefault(AppMeta(null, null))
                                if (!meta.label.isNullOrBlank()) {
                                    label = meta.label
                                    labelCache[pkg] = meta.label
                                    persistLabel(pkg, meta.label)
                                } else if (label.isBlank()) {
                                    label = fresh.fallbackLabel
                                }
                                if (needIcon) {
                                    val bytes = meta.iconBytes
                                    if (bytes != null) {
                                        val saved = saveIconCache(pkg, bytes)
                                        if (saved != null) {
                                            iconState = IconState.OK
                                            iconName = iconCacheFile(pkg).name
                                        } else {
                                            iconState = IconState.FAILED_TEMP
                                        }
                                    } else {
                                        // Keep old icon if present; otherwise mark temp failure for retry next verification.
                                        val hasExisting = iconFileForName(iconName).exists()
                                        iconState = if (hasExisting) IconState.OK else IconState.FAILED_TEMP
                                    }
                                } else if (iconFileForName(iconName).exists()) {
                                    iconState = IconState.OK
                                }
                            }

                            val updated = (existing ?: AppsCacheItem(packageName = pkg)).copy(
                                packageName = pkg,
                                activity = fresh.activity,
                                label = label,
                                iconFile = iconName,
                                iconState = iconState,
                                lastSeenAtEpochMs = now,
                            )
                            synchronized(mutable) { mutable[pkg] = updated }

                            // Progressive UI update for this package.
                            val iconBmp = if (iconState == IconState.OK) loadCachedIconFileByName(iconName) else null
                            withContext(Dispatchers.Main) {
                                _ui.update { state ->
                                    val running = state.processes.map { it.name.substringBefore(':') }.toSet()
                                    val existingList = state.apps
                                    val newList = if (existingList.any { it.packageName == pkg }) {
                                        existingList.map { app ->
                                            if (app.packageName != pkg) app else app.copy(
                                                title = label.ifBlank { app.title },
                                                activity = fresh.activity.ifBlank { app.activity },
                                                icon = iconBmp ?: app.icon,
                                            )
                                        }
                                    } else {
                                        (existingList + AppInfo(pkg, fresh.activity, label.ifBlank { fresh.fallbackLabel }, running = pkg in running, icon = iconBmp))
                                            .sortedBy { it.title.lowercase(Locale.ROOT) }
                                    }
                                    state.copy(apps = newList, appsLoaded = true)
                                }
                            }
                        }
                    }
                }.awaitAll()
            }
        }
        val ordered = freshEntries.mapNotNull { mutable[it.packageName] }
        return AppsCacheSnapshot(
            schemaVersion = APPS_CACHE_SCHEMA_VERSION,
            deviceKey = key,
            lastVerifiedAtEpochMs = now,
            listSignature = AppsCacheStore.computeListSignature(freshEntries.map { it.packageName }),
            items = ordered,
        )
    }

    private fun mergeFreshListWithCache(
        currentUi: List<AppInfo>,
        freshEntries: List<FreshAppEntry>,
        snapshot: AppsCacheSnapshot,
        running: Set<String>,
    ): List<AppInfo> {
        val uiByPkg = currentUi.associateBy { it.packageName }
        val snapByPkg = snapshot.items.associateBy { it.packageName }
        return freshEntries.map { fresh ->
            val snap = snapByPkg[fresh.packageName]
            val ui = uiByPkg[fresh.packageName]
            val label = snap?.label?.takeIf { it.isNotBlank() } ?: ui?.title ?: fresh.fallbackLabel
            val iconName = snap?.iconFile ?: AppsCacheStore.iconFileNameForPackage(fresh.packageName)
            val icon = ui?.icon ?: loadCachedIconFileByName(iconName)
            AppInfo(
                packageName = fresh.packageName,
                activity = fresh.activity.ifBlank { snap?.activity.orEmpty() },
                title = label,
                running = fresh.packageName in running,
                icon = icon,
            )
        }.sortedBy { it.title.lowercase(Locale.ROOT) }
    }

    private suspend fun updateUiFromSnapshot(snapshot: AppsCacheSnapshot, freshEntries: List<FreshAppEntry>) {
        val running = _ui.value.processes.map { it.name.substringBefore(':') }.toSet()
        val merged = withContext(Dispatchers.IO) {
            mergeFreshListWithCache(_ui.value.apps, freshEntries, snapshot, running)
        }
        _ui.update { it.copy(apps = merged, appsLoaded = true) }
    }

    private suspend fun persistAppsSnapshot(snapshot: AppsCacheSnapshot) {
        appsCacheMutex.withLock {
            withContext(Dispatchers.IO) {
                AppsCacheStore.writeSnapshotAtomic(appsCacheFile, snapshot)
            }
            appsCacheSnapshot = snapshot
            appsCacheLoaded = true
            appsCacheDeviceKey = snapshot.deviceKey
        }
    }

    private fun deleteRemovedIcons(removed: List<AppsCacheItem>) {
        if (removed.isEmpty()) return
        val dir = appsIconDir
        for (item in removed) {
            val name = item.iconFile.ifBlank { AppsCacheStore.iconFileNameForPackage(item.packageName) }
            if (!AppsCacheStore.isSafeIconFile(dir, name)) continue
            val file = File(dir, name)
            runCatching { if (file.exists()) file.delete() }
        }
    }

    private fun clearAppsIconCacheFiles() {
        val dir = appsIconDir
        val files = dir.listFiles() ?: return
        for (file in files) {
            val name = file.name ?: continue
            if (!AppsCacheStore.isSafeIconFile(dir, name)) continue
            runCatching { if (file.isFile) file.delete() }
        }
    }

    private fun iconFileForName(name: String): File = File(appsIconDir, name)

    private fun loadCachedIconFileByName(name: String): Bitmap? {
        if (name.isBlank()) return null
        val dir = appsIconDir
        if (!AppsCacheStore.isSafeIconFile(dir, name)) return null
        val f = File(dir, name)
        if (!f.exists()) return null
        return runCatching { decodeSampled(f.absolutePath) }.getOrNull()
    }

    private fun loadPersistedLabelsSync() {
        if (labelsLoaded) return
        val f = File(ctx.filesDir, "app_labels.properties")
        if (!f.exists()) {
            labelsLoaded = true
            return
        }
        runCatching {
            val props = Properties()
            f.inputStream().use { props.load(it) }
            props.stringPropertyNames().forEach { pkg ->
                labelCache[pkg] = props.getProperty(pkg).orEmpty()
            }
        }
        labelsLoaded = true
    }

    private fun applyRunningFlags(processes: List<ProcessInfo>) {
        val names = processes.map { it.name.substringBefore(':') }.toSet()
        _ui.update { state ->
            state.copy(apps = state.apps.map { app -> app.copy(running = app.packageName in names) })
        }
    }

    private suspend fun refreshProcessesInternal() {
        if (!adb.online.value) return
        val processes = runCatching { services.listProcesses() }.getOrDefault(emptyList())
        _ui.update { it.copy(processes = processes) }
        applyRunningFlags(processes)
    }

    private fun iconCacheFile(pkg: String): File {
        val dir = appsIconDir.apply { mkdirs() }
        return File(dir, AppsCacheStore.iconFileNameForPackage(pkg))
    }

    private fun decodeSampled(path: String, maxPx: Int = 144): Bitmap? {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(path, bounds)
        var sample = 1
        while (bounds.outWidth / (sample * 2) >= maxPx && bounds.outHeight / (sample * 2) >= maxPx) {
            sample *= 2
        }
        val opts = BitmapFactory.Options().apply { inSampleSize = sample }
        return BitmapFactory.decodeFile(path, opts)
    }

    private suspend fun saveIconCache(pkg: String, bytes: ByteArray): Bitmap? = withContext(Dispatchers.IO) {
        runCatching {
            val bmp = BitmapFactory.decodeByteArray(bytes, 0, bytes.size) ?: return@runCatching null
            val scaled = if (bmp.width > 144 || bmp.height > 144) {
                val scale = minOf(144f / bmp.width, 144f / bmp.height)
                Bitmap.createScaledBitmap(
                    bmp,
                    (bmp.width * scale).toInt().coerceAtLeast(1),
                    (bmp.height * scale).toInt().coerceAtLeast(1),
                    true,
                )
            } else {
                bmp
            }
            val file = iconCacheFile(pkg)
            file.parentFile?.mkdirs()
            val tmp = File(file.parentFile, file.name + ".tmp")
            tmp.outputStream().use { out -> scaled.compress(Bitmap.CompressFormat.PNG, 90, out) }
            if (!tmp.renameTo(file)) {
                tmp.copyTo(file, overwrite = true)
                tmp.delete()
            }
            if (scaled !== bmp) bmp.recycle()
            scaled
        }.getOrNull()
    }

    private suspend fun persistLabel(pkg: String, label: String) {
        labelCache[pkg] = label
        withContext(Dispatchers.IO) {
            // Called from up to two parallel repair workers: serialize the
            // read-modify-write of the whole file and replace it atomically.
            labelsMutex.withLock {
                runCatching {
                    val props = Properties()
                    labelCache.forEach { (key, value) -> props.setProperty(key, value) }
                    val file = File(ctx.filesDir, "app_labels.properties")
                    val tmp = File(ctx.filesDir, "app_labels.properties.tmp")
                    tmp.outputStream().use { props.store(it, null) }
                    if (!tmp.renameTo(file)) {
                        tmp.copyTo(file, overwrite = true)
                        tmp.delete()
                    }
                }
            }
        }
    }

    fun setAppsQuery(query: String) {
        _ui.update { it.copy(appsQuery = query) }
    }

    private fun runShellFeedback(
        command: String,
        okMessage: String,
        errorMessage: String,
        after: suspend () -> Unit = {},
    ) {
        safeLaunch {
            val result = runCatching { adb.shell(command, 120_000L) }.getOrDefault(
                ShellResult(1, "", str(R.string.vm_no_response)),
            )
            if (result.ok) {
                toast(okMessage, ToastKind.OK)
                after()
            } else {
                toast("$errorMessage ${shellDetail(result, 100)}".trim(), ToastKind.ERROR)
            }
        }
    }

    fun launchApp(app: AppInfo) {
        val nextRecent = (listOf(app.packageName) + recentFlow.value).distinct().take(50)
        _ui.update { it.copy(recentApps = nextRecent) }
        safeLaunch { prefsStore.setRecentApps(nextRecent) }
        runShellFeedback("am start -n ${shellQuote(app.activity)}", str(R.string.vm_opening_app), str(R.string.vm_app_open_failed))
    }

    fun toggleFavorite(pkg: String) {
        safeLaunch {
            val current = favoritesFlow.value
            val next = if (pkg in current) current - pkg else current + pkg
            prefsStore.setFavorites(next)
            _ui.update { it.copy(favorites = next) }
        }
    }

    /** Moves a favorite one step in the queue (delta -1/+1), like a physical queue. */
    fun moveFavorite(pkg: String, delta: Int) {
        val current = favoritesFlow.value
        val index = current.indexOf(pkg)
        if (index < 0) return
        val target = (index + delta).coerceIn(0, current.lastIndex)
        if (target == index) return
        val next = current.toMutableList().apply {
            removeAt(index)
            add(target, pkg)
        }
        _ui.update { it.copy(favorites = next) }
        safeLaunch { prefsStore.setFavorites(next) }
    }

    fun forceStopApp(pkg: String) {
        runShellFeedback(
            "am force-stop ${shellQuote(pkg)}",
            str(R.string.vm_app_stopped),
            str(R.string.vm_generic_failed),
            after = { refreshProcessesInternal() },
        )
    }

    fun uninstallApp(pkg: String) {
        runShellFeedback(
            "pm uninstall ${shellQuote(pkg)}",
            str(R.string.vm_app_uninstalled),
            str(R.string.vm_generic_failed),
            after = { loadApps() },
        )
    }

    fun refreshProcesses() {
        if (!adb.online.value) return
        safeLaunch { refreshProcessesInternal() }
    }

    fun killProcess(pid: Int) {
        val name = _ui.value.processes.firstOrNull { it.pid == pid }?.name.orEmpty()
        val base = name.substringBefore(':').lowercase(Locale.ROOT)
        if (pid <= 1 || base in protectedProcessNames || base.startsWith("android.hardware.")) {
            toast(str(R.string.vm_process_protected), ToastKind.ERROR)
            return
        }
        runShellFeedback(
            "kill -9 $pid",
            str(R.string.vm_process_killed),
            str(R.string.vm_generic_failed),
            after = { refreshProcessesInternal() },
        )
    }

    fun cleanupMemory() {
        if (!adb.online.value) {
            toast(str(R.string.vm_projector_disconnected), ToastKind.ERROR)
            return
        }
        safeLaunch {
            toast(str(R.string.vm_cleanup_memory), ToastKind.INFO)
            val msg = runCatching { services.cleanupMemory() }.getOrElse { str(R.string.vm_cleanup_failed, it.message ?: "") }
            refreshProcessesInternal()
            refreshPerf()
            toast(msg, ToastKind.OK)
        }
    }

    // --------------------------------------------------------------- files --

    private fun validRemote(path: String?): String? = normalizeRemote(path)

    private fun guardedEntry(entry: FileEntry): String? {
        val path = validRemote(entry.path) ?: run {
            toast(str(R.string.vm_folder_protected), ToastKind.ERROR)
            return null
        }
        if (isInternalRoot(path)) {
            toast(str(R.string.vm_folder_protected), ToastKind.ERROR)
            return null
        }
        return path
    }

    fun setFilesPath(path: String) {
        val normalized = validRemote(path)
        if (normalized == null) {
            toast(str(R.string.vm_use_internal_only), ToastKind.ERROR)
            return
        }
        _ui.update { it.copy(filesPath = normalized) }
        reloadFiles()
    }

    fun filesParent() {
        val current = _ui.value.filesPath
        if (isInternalRoot(current)) return
        val parent = current.substringBeforeLast('/', "").ifEmpty { "/sdcard" }
        setFilesPath(parent)
    }

    fun reloadFiles() {
        if (!adb.online.value) {
            toast(str(R.string.vm_projector_disconnected), ToastKind.ERROR)
            return
        }
        val path = validRemote(_ui.value.filesPath) ?: "/sdcard"
        safeLaunch {
            val listing = runCatching { services.listDir(path) }
            val entries = listing.getOrNull()
            if (entries == null) {
                toast(
                    str(R.string.vm_file_failed, trunc(failureDetail(listing.exceptionOrNull()), 110)),
                    ToastKind.ERROR,
                )
                return@safeLaunch
            }
            _ui.update { it.copy(files = entries, filesPath = path, filesLoaded = true) }
        }
    }

    private suspend fun displayName(uri: Uri): String? = withContext(Dispatchers.IO) {
        val cursor = runCatching {
            ctx.contentResolver.query(uri, null, null, null, null)
        }.getOrNull()
        cursor?.use {
            if (it.moveToFirst()) {
                val index = it.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                if (index >= 0) return@use it.getString(index)
            }
            uri.lastPathSegment
        } ?: uri.lastPathSegment
    }

    private fun safeFileName(name: String?): String {
        val base = name?.substringAfterLast('/').orEmpty()
        val cleaned = base.replace(Regex("[^A-Za-z0-9._-]"), "_").take(80)
        return cleaned.ifEmpty { ctx.getString(R.string.file_fallback_name) }
    }

    private suspend fun copyUriToCache(uri: Uri, hintName: String): File? =
        withContext(Dispatchers.IO) {
            runCatching {
                val file = File(ctx.cacheDir, "radba-${System.currentTimeMillis()}-${safeFileName(displayName(uri) ?: hintName)}")
                val input = ctx.contentResolver.openInputStream(uri) ?: return@runCatching null
                input.use { stream -> file.outputStream().use { output -> stream.copyTo(output) } }
                file
            }.getOrNull()
        }

    private suspend fun copyCacheToUri(file: File, uri: Uri): Boolean =
        withContext(Dispatchers.IO) {
            runCatching {
                val output = ctx.contentResolver.openOutputStream(uri) ?: return@runCatching false
                output.use { stream -> file.inputStream().use { input -> input.copyTo(stream) } }
                true
            }.getOrDefault(false)
        }

    private fun fileFeedback(result: ShellResult) {
        if (result.ok) {
            toast(str(R.string.vm_file_done), ToastKind.OK)
            reloadFiles()
        } else {
            toast(str(R.string.vm_file_failed, shellDetail(result)), ToastKind.ERROR)
        }
    }

    private fun setTransfer(label: String, fraction: Float = -1f) {
        _ui.update { it.copy(transfer = TransferUiState(label, fraction)) }
    }

    private fun clearTransfer() {
        _ui.update { it.copy(transfer = null) }
    }

    fun cancelTransfer() {
        transferJob?.cancel()
        transferJob = null
        clearTransfer()
    }

    private fun transferBusy(): Boolean {
        if (transferJob?.isActive == true) {
            toast(str(R.string.vm_transfer_busy), ToastKind.INFO)
            return true
        }
        return false
    }

    fun uploadFile(uri: Uri) {
        if (!adb.online.value) {
            toast(str(R.string.vm_projector_disconnected), ToastKind.ERROR)
            return
        }
        if (transferBusy()) return
        toast(str(R.string.vm_sending))
        val sendingLabel = str(R.string.vm_sending)
        setTransfer(sendingLabel)
        var job: Job? = null
        job = safeLaunchJob {
            try {
            val name = safeFileName(displayName(uri) ?: ctx.getString(R.string.file_fallback_name))
            val destination = validRemote("${_ui.value.filesPath.trimEnd('/')}/$name")
            if (destination == null) {
                toast(str(R.string.vm_invalid_dest_sdcard), ToastKind.ERROR)
                return@safeLaunchJob
            }
            val local = copyUriToCache(uri, name)
            if (local == null) {
                toast(str(R.string.vm_read_file_failed), ToastKind.ERROR)
                return@safeLaunchJob
            }
            try {
                val result = try {
                    adb.pushLocalFile(local, destination) { sent, total ->
                        setTransfer(
                            sendingLabel,
                            if (total > 0) (sent.toFloat() / total).coerceIn(0f, 1f) else -1f,
                        )
                    }
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (failure: Throwable) {
                    Result.failure(failure)
                }
                if (result?.isSuccess == true) {
                    toast(str(R.string.vm_file_done), ToastKind.OK)
                    reloadFiles()
                } else {
                    toast(str(R.string.vm_file_failed, trunc(failureDetail(result?.exceptionOrNull()), 110)), ToastKind.ERROR)
                }
            } finally {
                local.delete()
            }
            } finally {
                if (transferJob === job) {
                    transferJob = null
                    clearTransfer()
                }
            }
        }
        transferJob = job
    }

    fun downloadFile(entry: FileEntry, uri: Uri) {
        if (transferBusy()) return
        val path = validRemote(entry.path)
        if (path == null) {
            toast(str(R.string.vm_invalid_dest_sdcard), ToastKind.ERROR)
            return
        }
        toast(str(R.string.vm_downloading))
        val downloadingLabel = str(R.string.vm_downloading)
        setTransfer(downloadingLabel)
        var job: Job? = null
        job = safeLaunchJob {
            try {
            val local = File(ctx.cacheDir, "radba-download-${System.currentTimeMillis()}-${safeFileName(entry.name)}")
            try {
                val pulled = try {
                    adb.pullRemoteFile(path, local) { received, total ->
                        setTransfer(
                            downloadingLabel,
                            if (total > 0) (received.toFloat() / total).coerceIn(0f, 1f) else -1f,
                        )
                    }
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (failure: Throwable) {
                    Result.failure(failure)
                }
                if (pulled.isSuccess != true) {
                    toast(str(R.string.vm_file_failed, trunc(failureDetail(pulled.exceptionOrNull()), 110)), ToastKind.ERROR)
                    return@safeLaunchJob
                }
                if (copyCacheToUri(local, uri)) {
                    toast(str(R.string.vm_file_done), ToastKind.OK)
                } else {
                    toast(str(R.string.vm_save_dest_failed), ToastKind.ERROR)
                }
            } finally {
                local.delete()
            }
            } finally {
                if (transferJob === job) {
                    transferJob = null
                    clearTransfer()
                }
            }
        }
        transferJob = job
    }

    private suspend fun pushApkToTemp(local: File, remote: String, onProgress: ((Long, Long) -> Unit)? = null): Boolean =
        withContext(Dispatchers.IO) {
            val pushed = runCatching { adb.pushLocalFile(local, remote, onProgress) }.getOrNull()
            if (pushed?.isSuccess == true) return@withContext true
            if (!adb.shell(": > $remote", 30_000L).ok) return@withContext false
            // Stream-encode in 12_000-byte groups (divisible by 3, so each
            // chunk encodes independently) instead of holding the APK and
            // its Base64 form in memory at once.
            runCatching {
                var success = true
                local.inputStream().use { input ->
                    val buffer = ByteArray(12_000)
                    while (success) {
                        currentCoroutineContext().ensureActive()
                        var readTotal = 0
                        while (readTotal < buffer.size) {
                            val read = input.read(buffer, readTotal, buffer.size - readTotal)
                            if (read < 0) break
                            readTotal += read
                        }
                        if (readTotal == 0) break
                        val slice = if (readTotal == buffer.size) buffer else buffer.copyOf(readTotal)
                        val chunk = Base64.encodeToString(slice, Base64.NO_WRAP)
                        val appended = adb.shell(
                            "printf '%s' ${shellQuote(chunk)} | base64 -d >> $remote",
                            60_000L,
                        )
                        if (!appended.ok) success = false
                    }
                }
                success
            }.getOrDefault(false)
        }

    fun installApk(uri: Uri) {
        if (!adb.online.value) {
            toast(str(R.string.vm_projector_disconnected), ToastKind.ERROR)
            return
        }
        if (transferBusy()) return
        toast(str(R.string.vm_installing))
        val installingLabel = str(R.string.vm_installing)
        setTransfer(installingLabel)
        var job: Job? = null
        job = safeLaunchJob {
            try {
            val local = copyUriToCache(uri, "app.apk")
            if (local == null) {
                toast(str(R.string.vm_install_failed_read), ToastKind.ERROR)
                return@safeLaunchJob
            }
            val remote = "/data/local/tmp/radba-install.apk"
            try {
                val sentToTv = pushApkToTemp(local, remote) { sent, total ->
                    setTransfer(
                        installingLabel,
                        if (total > 0) (sent.toFloat() / total).coerceIn(0f, 1f) else -1f,
                    )
                }
                if (!sentToTv) {
                    toast(str(R.string.vm_install_failed_send), ToastKind.ERROR)
                    return@safeLaunchJob
                }
                setTransfer(installingLabel)
                val result = runCatching { adb.shell("pm install -r $remote", 900_000L) }.getOrDefault(
                    ShellResult(1, "", str(R.string.vm_no_response)),
                )
                runCatching { adb.shell("rm -f $remote") }
                val combined = "${result.stdout}\n${result.stderr}".trim()
                val installed = result.ok &&
                    combined.contains("Success", ignoreCase = true) &&
                    !combined.contains("Failure", ignoreCase = true)
                if (installed) {
                    toast(str(R.string.vm_apk_installed), ToastKind.OK)
                    loadApps()
                } else {
                    toast(
                        str(R.string.vm_install_failed_detail, trunc(combined.takeLast(110), 110)),
                        ToastKind.ERROR,
                    )
                }
            } finally {
                local.delete()
            }
            } finally {
                if (transferJob === job) {
                    transferJob = null
                    clearTransfer()
                }
            }
        }
        transferJob = job
    }

    fun renameFile(entry: FileEntry, newName: String) {
        val path = guardedEntry(entry) ?: return
        val name = newName.trim()
        if (name.isBlank() || name.contains('/')) return
        val destination = validRemote("${path.substringBeforeLast('/')}/$name")
        if (destination == null) {
            toast(str(R.string.vm_invalid_dest_sdcard), ToastKind.ERROR)
            return
        }
        safeLaunch {
            val result = runCatching {
                adb.shell("mv -f ${shellQuote(path)} ${shellQuote(destination)}", 120_000L)
            }.getOrDefault(ShellResult(1, "", str(R.string.vm_no_response)))
            fileFeedback(result)
        }
    }

    private fun copyOrMove(entry: FileEntry, target: String, move: Boolean) {
        val path = guardedEntry(entry) ?: return
        val destination = validRemote(target)
        if (destination == null) {
            toast(str(R.string.vm_invalid_dest_sdcard), ToastKind.ERROR)
            return
        }
        val command = "${if (move) "mv -f" else "cp -r"} ${shellQuote(path)} ${shellQuote(destination.trimEnd('/') + "/")}"
        safeLaunch {
            val result = runCatching { adb.shell(command, 600_000L) }.getOrDefault(
                ShellResult(1, "", str(R.string.vm_no_response)),
            )
            fileFeedback(result)
        }
    }

    fun copyFile(entry: FileEntry, target: String) = copyOrMove(entry, target, false)

    fun moveFile(entry: FileEntry, target: String) = copyOrMove(entry, target, true)

    fun deleteFile(entry: FileEntry) {
        val path = guardedEntry(entry) ?: return
        safeLaunch {
            val result = runCatching { adb.shell("rm -rf ${shellQuote(path)}", 300_000L) }.getOrDefault(
                ShellResult(1, "", str(R.string.vm_no_response)),
            )
            fileFeedback(result)
        }
    }

    fun newFolder(name: String) {
        val value = name.trim()
        if (value.isBlank() || value.contains('/')) return
        val destination = validRemote("${_ui.value.filesPath.trimEnd('/')}/$value")
        if (destination == null) {
            toast(str(R.string.vm_invalid_dest_sdcard), ToastKind.ERROR)
            return
        }
        safeLaunch {
            val result = runCatching { adb.shell("mkdir -p ${shellQuote(destination)}", 60_000L) }.getOrDefault(
                ShellResult(1, "", str(R.string.vm_no_response)),
            )
            fileFeedback(result)
        }
    }


    // ------------------------------------------------------------ terminal --

    private fun cleanTerminalLine(raw: String): String {
        var body = raw.trim()
        val low = body.lowercase(Locale.ROOT)
        when {
            low.startsWith("adb shell") -> body = body.substring("adb shell".length).trim()
            low.startsWith("adb ") -> body = body.substring(4).trim()
        }
        if (body.length >= 2 &&
            ((body.first() == '"' && body.last() == '"') || (body.first() == '\'' && body.last() == '\''))
        ) {
            body = body.substring(1, body.length - 1).trim()
        }
        return body
    }

    private fun appendTerminal(text: String, kind: TerminalKind = TerminalKind.OUTPUT) {
        _ui.update { state ->
            val lines = state.terminalLines + TerminalLine(text, kind)
            state.copy(terminalLines = if (lines.size > 1_000) lines.takeLast(1_000) else lines)
        }
    }

    fun runTerminal(command: String) {
        val raw = command.trim()
        if (raw.isEmpty() || _ui.value.terminalBusy) return
        if (terminalHistory.lastOrNull() != raw) {
            terminalHistory.add(raw)
            if (terminalHistory.size > 200) terminalHistory.subList(0, terminalHistory.size - 200).clear()
        }
        terminalIndex = -1
        _ui.update { it.copy(terminalDraft = "", terminalBusy = true) }

        if (raw.equals("cls", ignoreCase = true) || raw.equals("clear", ignoreCase = true)) {
            clearTerminal()
            _ui.update { it.copy(terminalBusy = false) }
            return
        }

        val hostCommand = raw.startsWith("!")
        val body = if (hostCommand) raw.drop(1).trim() else raw
        if (hostCommand) {
            appendTerminal(str(R.string.vm_terminal_host_unsupported), TerminalKind.ERROR)
            _ui.update { it.copy(terminalBusy = false) }
            return
        }
        val lines = body.lineSequence()
            .map { cleanTerminalLine(it) }
            .filter { it.isNotEmpty() }
            .toList()
        if (lines.isEmpty()) {
            _ui.update { it.copy(terminalBusy = false) }
            return
        }

        val runId = ++terminalRunId
        val job = safeLaunchJob {
            try {
                for (line in lines) {
                    appendTerminal("${'$'} $line", TerminalKind.COMMAND)
                    if (!adb.online.value) {
                        appendTerminal(str(R.string.vm_terminal_offline), TerminalKind.ERROR)
                        break
                    }
                    val result = try {
                        adb.shell(line, 120_000L)
                    } catch (t: CancellationException) {
                        throw t
                    } catch (t: Throwable) {
                        appendTerminal(trunc(t.message ?: str(R.string.vm_terminal_command_failed), 200), TerminalKind.ERROR)
                        break
                    }
                    val output = (result.stdout.trim() + if (result.stderr.isNotBlank()) {
                        "\n${result.stderr.trim()}"
                    } else {
                        ""
                    }).trim()
                    if (output.isNotEmpty()) {
                        appendTerminal(output, if (result.ok) TerminalKind.OUTPUT else TerminalKind.ERROR)
                    }
                    if (!result.ok) appendTerminal("[exit ${result.exitCode}]", TerminalKind.ERROR)
                }
            } finally {
                if (terminalRunId == runId) {
                    terminalJob = null
                    _ui.update { it.copy(terminalBusy = false) }
                }
            }
        }
        terminalJob = job
        if (job.isCompleted && terminalRunId == runId) terminalJob = null
    }

    fun cancelTerminal() {
        if (!_ui.value.terminalBusy) return
        terminalRunId++
        terminalJob?.cancel()
        terminalJob = null
        appendTerminal("^C", TerminalKind.SUB)
        _ui.update { it.copy(terminalBusy = false, terminalDraft = "") }
    }

    fun clearTerminal() {
        _ui.update { it.copy(terminalLines = emptyList()) }
    }

    fun terminalHistoryUp() {
        if (terminalHistory.isEmpty()) return
        terminalIndex = if (terminalIndex < 0) {
            terminalHistory.lastIndex
        } else {
            (terminalIndex - 1).coerceAtLeast(0)
        }
        _ui.update { it.copy(terminalDraft = terminalHistory[terminalIndex]) }
    }

    fun terminalHistoryDown() {
        if (terminalIndex < 0) return
        terminalIndex++
        if (terminalIndex >= terminalHistory.size) {
            terminalIndex = -1
            _ui.update { it.copy(terminalDraft = "") }
        } else {
            _ui.update { it.copy(terminalDraft = terminalHistory[terminalIndex]) }
        }
    }

    fun setTerminalDraft(value: String) {
        _ui.update { it.copy(terminalDraft = value) }
    }
}




