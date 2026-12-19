package com.radba.remoto.adb

import android.content.Context
import android.os.SystemClock
import com.radba.remoto.R
import com.radba.remoto.data.FileEntry
import com.radba.remoto.data.RootStatus
import com.radba.remoto.util.normalizeRemote
import com.radba.remoto.util.sanitizeHost
import com.radba.remoto.util.shellQuote
import com.radba.remoto.util.shellStripExitCode
import com.radba.remoto.util.splitHost
import com.radba.remoto.util.trunc
import io.github.muntashirakon.adb.AdbStream
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import java.io.ByteArrayOutputStream
import java.io.Closeable
import java.io.File
import java.io.IOException
import java.nio.charset.StandardCharsets
import java.util.Locale
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger

private const val ADB_OPEN_TIMEOUT_MS = 8_000L
private const val MAX_SHELL_OUTPUT_BYTES = 8 * 1024 * 1024
private const val ROOT_NEGATIVE_CACHE_TTL_MS = 30_000L

data class ShellResult(val exitCode: Int, val stdout: String, val stderr: String, val truncated: Boolean = false) {
    val ok: Boolean get() = exitCode == 0
}

/**
 * High level ADB client used by the rest of the app. All blocking library
 * calls are executed on Dispatchers.IO.
 */
class AdbManager(context: Context) : Closeable {
    private val appContext = context.applicationContext
    private val instanceLock = Any()

    @Volatile
    private var manager: RadbaAdbConnectionManager? = null

    val host: MutableStateFlow<String> = MutableStateFlow("")
    val online: MutableStateFlow<Boolean> = MutableStateFlow(false)

    @Volatile
    private var rootStatus: RootStatus = RootStatus()

    @Volatile
    private var rootHost: String? = null
    @Volatile private var rootCheckedAtMs = 0L
    private val rootCacheLock = Any()
    private val rootProbeLock = Mutex()
    private val connectionMutex = Mutex()

    /** Scrcpy startup/push operations must not be interrupted by health probes. */
    private val criticalDepth = AtomicInteger(0)

    suspend fun <T> withCritical(block: suspend () -> T): T {
        criticalDepth.incrementAndGet()
        try {
            return block()
        } finally {
            criticalDepth.decrementAndGet()
        }
    }

    /** Disposing a live connection performs blocking socket I/O. */
    private val closeScope = CoroutineScope(Dispatchers.IO)

    @Volatile
    private var monitorJob: Job? = null

    fun setHost(value: String) {
        val next = sanitizeHost(value) ?: return
        if (host.value != next) {
            host.value = next
            resetRootCache()
        }
    }

    suspend fun connect(host: String = this@AdbManager.host.value): Result<Unit> =
        connectionMutex.withLock { connectLocked(host) }

    private suspend fun connectLocked(host: String): Result<Unit> = withContext(Dispatchers.IO) {
        runCatching {
            val target = sanitizeHost(host) ?: throw IOException(appContext.getString(R.string.adb_invalid_address, host))
            val (address, port) = splitHost(target)
            val connection = ensureManager()
            runCatching { connection.disconnect() }
            connection.setTimeout(15_000, TimeUnit.MILLISECONDS)
            if (!connection.connect(address, port)) {
                throw IOException(appContext.getString(R.string.adb_connect_failed, target))
            }
            this@AdbManager.host.value = target
            resetRootCache()
            setOnline(true)
        }.onFailure { error ->
            if (error is CancellationException) throw error
            manager?.let { runCatching { it.disconnect() } }
            setOnline(false)
        }
    }

    suspend fun pair(pairHost: String, code: String): Result<Unit> =
        connectionMutex.withLock { pairLocked(pairHost, code) }

    private suspend fun pairLocked(pairHost: String, code: String): Result<Unit> = withContext(Dispatchers.IO) {
        runCatching {
            val (address, port) = splitHost(pairHost.trim())
            if (address.isBlank()) throw IOException(appContext.getString(R.string.adb_invalid_pair_host))
            val cleanedCode = code.trim()
            if (cleanedCode.isEmpty()) throw IOException(appContext.getString(R.string.adb_empty_pair_code))
            val connection = ensureManager()
            if (!connection.pair(address, port, cleanedCode)) {
                throw IOException(appContext.getString(R.string.adb_pair_failed, pairHost))
            }
        }.onFailure { error ->
            if (error is CancellationException) throw error
        }
    }

    suspend fun reconnect(): Result<Unit> = withContext(Dispatchers.IO) {
        connectionMutex.withLock {
            manager?.let { runCatching { it.disconnect() } }
            setOnline(false)
            connectLocked(host.value)
        }
    }

    fun startMonitor(
        scope: CoroutineScope,
        controlAlive: () -> Boolean = { false },
        isForeground: () -> Boolean = { true },
        onStatus: ((Boolean) -> Unit)? = null,
        onOnlineChange: ((Boolean) -> Unit)? = null,
    ) {
        stopMonitor()
        var lastEmitted: Boolean? = null
        var lastPing = 0L
        var lastReconnect = 0L
        var lastWatchdog = 0L
        var wasCritical = false
        var pingFailures = 0
        var watchdogFailures = 0
        monitorJob = scope.launch(Dispatchers.IO) {
            while (isActive) {
                val now = System.currentTimeMillis()
                val connected = online.value && manager?.isConnected == true
                val critical = criticalDepth.get() > 0
                val controlLive = runCatching { controlAlive() }.getOrDefault(false)
                val foreground = runCatching { isForeground() }.getOrDefault(true)
                if (wasCritical && !critical) {
                    // Give the freshly started session a grace period instead of
                    // firing both probes back-to-back in the next iteration.
                    lastPing = now
                    lastWatchdog = now
                }
                wasCritical = critical
                if (!connected && online.value && !critical) setOnline(false)

                if (foreground && connected && !critical && !controlLive && now - lastPing >= 3_000L) {
                    lastPing = now
                    val probe = shell("echo ok", 8_000)
                    val stillCritical = criticalDepth.get() > 0 ||
                        runCatching { controlAlive() }.getOrDefault(false)
                    if (!stillCritical && (!probe.ok || !probe.stdout.contains("ok"))) {
                        // One slow probe on a busy device is not a dead link.
                        pingFailures++
                        if (pingFailures >= 2) {
                            pingFailures = 0
                            manager?.let { runCatching { it.disconnect() } }
                            setOnline(false)
                        }
                    } else {
                        pingFailures = 0
                    }
                }
                if (foreground && criticalDepth.get() == 0 && !online.value && host.value.isNotBlank() &&
                    !runCatching { controlAlive() }.getOrDefault(false) &&
                    now - lastReconnect >= 10_000L
                ) {
                    lastReconnect = now
                    reconnect()
                }
                if (foreground && online.value && criticalDepth.get() == 0 &&
                    !runCatching { controlAlive() }.getOrDefault(false) &&
                    now - lastWatchdog >= 20_000L
                ) {
                    lastWatchdog = now
                    val probe = shell("echo watchdog", 10_000)
                    val stillCritical = criticalDepth.get() > 0 ||
                        runCatching { controlAlive() }.getOrDefault(false)
                    if (!stillCritical && (!probe.ok || !probe.stdout.contains("watchdog"))) {
                        watchdogFailures++
                        if (watchdogFailures >= 2) {
                            watchdogFailures = 0
                            manager?.let { runCatching { it.disconnect() } }
                            setOnline(false)
                        }
                    } else {
                        watchdogFailures = 0
                    }
                }
                if (lastEmitted != online.value) {
                    lastEmitted = online.value
                    onStatus?.invoke(online.value)
                    onOnlineChange?.invoke(online.value)
                }
                delay(1_000L)
            }
        }
    }

    fun stopMonitor() {
        monitorJob?.cancel()
        monitorJob = null
    }

    /**
     * libadb waits on Object.wait() inside openStream without a timeout and holds
     * its manager lock. Run it on an interruptible thread so a dead adbd cannot
     * freeze every later ADB operation.
     */
    suspend fun openStream(destination: String): AdbStream = withContext(Dispatchers.IO) {
        val connection = manager
            ?: throw IOException(appContext.getString(R.string.adb_client_not_initialized))
        if (!connection.isConnected) throw IOException(appContext.getString(R.string.adb_disconnected))
        val deferred = CompletableDeferred<AdbStream>()
        val opener = Thread({
            try {
                val stream = connection.openStream(destination)
                // A5: if the awaiter already timed out, nobody else owns
                // this late stream — close it instead of leaking it.
                if (!deferred.complete(stream)) closeQuietly(stream)
            } catch (error: Throwable) {
                deferred.completeExceptionally(error)
            }
        }, "adb-open").apply { isDaemon = true }
        opener.start()
        try {
            withTimeout(ADB_OPEN_TIMEOUT_MS) { deferred.await() }
        } catch (error: TimeoutCancellationException) {
            opener.interrupt()
            throw IOException(appContext.getString(R.string.adb_stream_timeout, destination))
        } catch (error: CancellationException) {
            opener.interrupt()
            throw error
        }
    }

    suspend fun shell(command: String, timeoutMs: Long = 60_000): ShellResult =
        withContext(Dispatchers.IO) {
            val stream = try {
                openStream("shell:$command")
            } catch (error: CancellationException) {
                throw error
            } catch (error: Exception) {
                return@withContext ShellResult(1, "", error.message ?: appContext.getString(R.string.adb_unavailable))
            }
            val output = ByteArrayOutputStream()
            val buffer = ByteArray(16 * 1024)
            val expired = AtomicBoolean(false)
            val truncated = AtomicBoolean(false)
            // Detached from the caller's job: an outer timeout must not cancel the
            // watchdog that unblocks a stream.read() stuck in Object.wait().
            val watchdog = closeScope.launch {
                delay(timeoutMs.coerceAtLeast(1L))
                expired.set(true)
                closeQuietly(stream)
            }
            var readFailure: String? = null
            try {
                while (true) {
                    val count = stream.read(buffer, 0, buffer.size)
                    if (count <= 0) break
                    if (output.size() + count > MAX_SHELL_OUTPUT_BYTES) {
                        truncated.set(true)
                        break
                    }
                    output.write(buffer, 0, count)
                }
            } catch (error: CancellationException) {
                throw error
            } catch (error: Exception) {
                if (!expired.get()) {
                    val message = error.message.orEmpty()
                    if (!message.contains("Stream closed", ignoreCase = true)) {
                        readFailure = message.ifEmpty { error.javaClass.simpleName }
                    }
                }
            } finally {
                watchdog.cancel()
                closeQuietly(stream)
            }
            val decoded = shellStripExitCode(output.toByteArray())
            val text = String(decoded.data, StandardCharsets.UTF_8)
            val stderr = when {
                expired.get() -> appContext.getString(R.string.adb_shell_timeout)
                readFailure != null -> readFailure!!
                else -> ""
            }
            ShellResult(
                if (stderr.isEmpty() && !truncated.get()) decoded.exitCode else 1,
                text,
                stderr,
                truncated.get(),
            )
        }

    suspend fun rootShell(command: String, timeoutMs: Long = 20_000): ShellResult {
        val status = checkRoot()
        if (status.available != true) {
            return ShellResult(1, "", status.detail)
        }
        return when (status.mode) {
            "direct" -> shell(command, timeoutMs)
            "su" -> {
                val first = shell("su -c ${shellQuote(command)}", timeoutMs)
                val text = (first.stdout + " " + first.stderr).lowercase(Locale.ROOT)
                val looksLikeCliError = listOf("usage", "invalid", "unknown option")
                    .any { text.contains(it) }
                if (!first.ok && looksLikeCliError) {
                    val second = shell("su 0 sh -c ${shellQuote(command)}", timeoutMs)
                    if (second.ok) {
                        setRootCache(
                            RootStatus(true, "su0", "su 0 sh -c (uid=0)"),
                            host.value,
                            SystemClock.elapsedRealtime(),
                        )
                    }
                    second
                } else first
            }
            "su0" -> shell("su 0 sh -c ${shellQuote(command)}", timeoutMs)
            else -> ShellResult(1, "", status.detail)
        }
    }

    fun cachedRootStatus(): RootStatus {
        val cached = rootStatus
        if (rootHost != host.value || cached.available == null) {
            return RootStatus(null, null, cached.detail)
        }
        // Negative results expire so a root granted later is detected
        // without waiting for a host change; positives stay per host.
        if (cached.available == false &&
            SystemClock.elapsedRealtime() - rootCheckedAtMs < ROOT_NEGATIVE_CACHE_TTL_MS
        ) {
            return cached
        }
        if (cached.available == false) return RootStatus(null, null, cached.detail)
        return cached
    }

    suspend fun checkRoot(force: Boolean = false): RootStatus {
        if (!force) {
            val cached = cachedRootStatus()
            if (cached.available != null) return cached
        }
        return rootProbeLock.withLock {
            if (!force) {
                val cached = cachedRootStatus()
                if (cached.available != null) return@withLock cached
            }
            val probeHost = host.value
            var mode: String? = null
            var detail = appContext.getString(R.string.root_access_unavailable)

            val direct = shell("id -u 2>/dev/null || id", 5_000)
            val directOut = direct.stdout.trim()
            if (direct.ok && (directOut == "0" || directOut.contains("uid=0"))) {
                mode = "direct"
                detail = "uid=0 (adbd root)"
            } else {
                val su = shell("su -c ${shellQuote("id")}", 5_000)
                val suOut = su.stdout.trim()
                if (su.ok && suOut.contains("uid=0")) {
                    mode = "su"
                    detail = "su -c (uid=0)"
                } else {
                    val su0 = shell("su 0 sh -c ${shellQuote("id")}", 5_000)
                    val su0Out = su0.stdout.trim()
                    if (su0.ok && su0Out.contains("uid=0")) {
                        mode = "su0"
                        detail = "su 0 sh -c (uid=0)"
                    } else {
                        val raw = (su0.stdout + " " + su0.stderr).trim()
                            .ifEmpty { (su.stdout + " " + su.stderr).trim() }
                            .ifEmpty { direct.stderr.trim() }
                            .lowercase(Locale.ROOT)
                        detail = when {
                            (raw.contains("tempo esgotado") || raw.contains("timed out")) -> appContext.getString(R.string.root_check_timeout)
                            raw.contains("denied") || raw.contains("permission") || raw.contains("refused") ->
                                appContext.getString(R.string.root_denied)
                            raw.contains("not found") || raw.contains("inaccessible") || raw.contains("no such") ->
                                appContext.getString(R.string.root_su_missing)
                            raw.isNotEmpty() -> trunc(raw, 70)
                            else -> appContext.getString(R.string.root_uid_not_zero)
                        }
                    }
                }
            }

            val result = RootStatus(mode != null, mode, detail)
            setRootCache(result, probeHost, SystemClock.elapsedRealtime())
            result
        }
    }

    suspend fun remoteFileSize(path: String): Long? = withContext(Dispatchers.IO) {
        runCatching { AdbSync.stat(this@AdbManager, requireAbsoluteRemote(path))?.size }
            .onFailure { if (it is CancellationException) throw it }
            .getOrNull()
    }

    /**
     * Binary push without the ADB `sync:` service. The JAR is written through a
     * shell stream to a temporary file and only then moved into place, so a
     * failed transfer can never leave a partial server behind.
     */
    suspend fun pushBytesViaShell(bytes: ByteArray, remotePath: String): Result<Unit> =
        withContext(Dispatchers.IO) {
            runCatching {
                val path = requireAbsoluteRemote(remotePath)
                val temp = "$path.tmp"
                val stream = openStream("shell:cat > ${shellQuote(temp)}")
                val done = AtomicBoolean(false)
                val watchdogScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
                val watchdog = watchdogScope.launch {
                    delay(25_000L)
                    if (!done.get()) closeQuietly(stream)
                }
                val buffer = ByteArray(1024)
                val drain = launch(Dispatchers.IO) {
                    try {
                        while (true) {
                            if (stream.read(buffer, 0, buffer.size) <= 0) break
                        }
                    } catch (_: Exception) {
                        // The stream is closed in finally; output is only a trailer.
                    }
                }
                try {
                    var offset = 0
                    while (offset < bytes.size) {
                        val count = minOf(16 * 1024, bytes.size - offset)
                        stream.write(bytes, offset, count)
                        stream.flush()
                        offset += count
                    }
                    stream.close()
                    // The write deadline covers transfer only. A slow trailer must
                    // not discard a complete JAR or leave an orphan .tmp behind.
                    done.set(true)
                    runCatching { withTimeout(5_000L) { drain.join() } }
                    drain.cancel()
                    val move = shell(
                        "mv -f ${shellQuote(temp)} ${shellQuote(path)} && chmod 0644 ${shellQuote(path)}",
                        8_000L,
                    )
                    if (!move.ok) {
                        throw IOException(appContext.getString(R.string.adb_push_finalize_failed, move.stderr.ifBlank { move.stdout }))
                    }
                } finally {
                    done.set(true)
                    watchdog.cancel()
                    watchdogScope.cancel()
                    drain.cancel()
                    closeQuietly(stream)
                }
            }.onFailure { if (it is CancellationException) throw it }
        }

    suspend fun pushLocalFile(
        local: File,
        remotePath: String,
        onProgress: ((Long, Long) -> Unit)? = null,
    ): Result<Unit> =
        withContext(Dispatchers.IO) {
            runCatching {
                if (!local.isFile) throw IOException(appContext.getString(R.string.adb_local_file_missing, local.path))
                AdbSync.pushFile(this@AdbManager, requireAbsoluteRemote(remotePath), 0b110100100, local, onProgress)
            }.onFailure { if (it is CancellationException) throw it }
        }

    suspend fun pullRemoteFile(
        remotePath: String,
        local: File,
        onProgress: ((Long, Long) -> Unit)? = null,
    ): Result<Unit> =
        withContext(Dispatchers.IO) {
            runCatching {
                AdbSync.pull(this@AdbManager, requireAbsoluteRemote(remotePath), local, onProgress)
            }.onFailure { if (it is CancellationException) throw it }
        }

    override fun close() {
        stopMonitor()
        val connection = synchronized(instanceLock) {
            val current = manager
            manager = null
            current
        }
        setOnline(false)
        if (connection != null) {
            closeScope.launch { runCatching { connection.close() } }
        }
    }

    private fun ensureManager(): RadbaAdbConnectionManager {
        manager?.let { return it }
        return synchronized(instanceLock) {
            manager?.let { return@synchronized it }
            val created = RadbaAdbConnectionManager(appContext)
            manager = created
            created
        }
    }

    private fun setOnline(value: Boolean) {
        if (online.value != value) online.value = value
    }

    private fun resetRootCache() {
        synchronized(rootCacheLock) {
            rootStatus = RootStatus()
            rootHost = null
        }
    }

    /** Keeps status/host/timestamp consistent no matter which thread updates them. */
    private fun setRootCache(status: RootStatus, probeHost: String, checkedAtMs: Long) {
        synchronized(rootCacheLock) {
            rootStatus = status
            rootHost = probeHost
            rootCheckedAtMs = checkedAtMs
        }
    }

    private fun requireAbsoluteRemote(path: String): String {
        val trimmed = path.trim()
        if (!trimmed.startsWith("/")) throw IOException(appContext.getString(R.string.adb_invalid_remote_path, path))
        val parts = trimmed.split("/").filter { it.isNotEmpty() && it != "." }
        if (parts.any { it == ".." }) throw IOException(appContext.getString(R.string.adb_invalid_remote_path, path))
        return "/" + parts.joinToString("/")
    }

    internal fun closeQuietly(stream: AdbStream?) {
        if (stream == null) return
        runCatching { if (!stream.isClosed) stream.close() }
    }
}
