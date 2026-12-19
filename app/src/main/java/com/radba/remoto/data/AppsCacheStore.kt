package com.radba.remoto.data

import java.io.File
import java.io.IOException
import java.util.Locale

enum class IconState { OK, MISSING, FAILED_TEMP }

data class AppsCacheItem(
    val packageName: String,
    val activity: String = "",
    val label: String = "",
    val iconFile: String = "",
    val iconState: IconState = IconState.MISSING,
    val lastSeenAtEpochMs: Long = 0L,
    val versionCode: Long? = null,
    val lastUpdateTime: Long? = null,
)

data class AppsCacheSnapshot(
    val schemaVersion: Int = APPS_CACHE_SCHEMA_VERSION,
    val deviceKey: String = "",
    val lastVerifiedAtEpochMs: Long = 0L,
    val listSignature: String = "",
    val items: List<AppsCacheItem> = emptyList(),
)

data class FreshAppEntry(
    val packageName: String,
    val activity: String,
    val fallbackLabel: String = "",
)

data class AppsCacheDiff(
    val added: List<FreshAppEntry> = emptyList(),
    val removed: List<AppsCacheItem> = emptyList(),
    val activityChanged: List<Pair<AppsCacheItem, FreshAppEntry>> = emptyList(),
    val iconRetry: List<AppsCacheItem> = emptyList(),
    val samePackageSet: Boolean = false,
) {
    val needsListPersistOnly: Boolean
        get() = samePackageSet && added.isEmpty() && removed.isEmpty() && activityChanged.isEmpty() && iconRetry.isEmpty()
}

const val APPS_CACHE_SCHEMA_VERSION = 1

object AppsVerifyPolicy {
    fun hasReadyScrcpySession(videoReady: Boolean, controlReady: Boolean): Boolean = videoReady || controlReady

    fun canVerifyAppsList(
        tabIsApps: Boolean,
        online: Boolean,
        videoReady: Boolean,
        controlReady: Boolean,
        alreadyVerifiedThisEntry: Boolean,
        verifyRunning: Boolean,
    ): Boolean =
        tabIsApps &&
            online &&
            hasReadyScrcpySession(videoReady, controlReady) &&
            !alreadyVerifiedThisEntry &&
            !verifyRunning

    fun shouldDeferAppsVerification(
        tabIsApps: Boolean,
        online: Boolean,
        videoReady: Boolean,
        controlReady: Boolean,
        alreadyVerifiedThisEntry: Boolean,
        verifyRunning: Boolean,
    ): Boolean =
        tabIsApps &&
            online &&
            !hasReadyScrcpySession(videoReady, controlReady) &&
            !alreadyVerifiedThisEntry &&
            !verifyRunning

    enum class PendingVerifyAction { START, KEEP_EXISTING, REPLACE_WITH_MANUAL }

    fun pendingVerifyAction(
        hasActivePending: Boolean,
        activePendingManual: Boolean,
        incomingManual: Boolean,
    ): PendingVerifyAction = when {
        !hasActivePending -> PendingVerifyAction.START
        incomingManual && !activePendingManual -> PendingVerifyAction.REPLACE_WITH_MANUAL
        else -> PendingVerifyAction.KEEP_EXISTING
    }
}

object AppsCacheStore {

    fun normalizeDeviceKey(host: String): String {
        val trimmed = host.trim().lowercase(Locale.ROOT)
        if (trimmed.isEmpty()) return ""
        return trimmed
    }

    fun iconFileNameForPackage(pkg: String): String =
        pkg.replace(Regex("[^a-zA-Z0-9._-]"), "_") + ".png"

    fun computeListSignature(packages: Collection<String>): String {
        if (packages.isEmpty()) return "empty"
        val sorted = packages.map { it.trim() }.filter { it.isNotEmpty() }.sorted()
        var hash = 1125899906842597L // FNV-1a 64-bit offset basis
        for (pkg in sorted) {
            for (ch in pkg) {
                hash = hash xor ch.code.toLong()
                hash *= 1099511628211L
            }
            hash = hash xor 0xffL
            hash *= 1099511628211L
        }
        return "fnv1a64:${sorted.size}:${hash.toULong().toString(16)}"
    }

    fun readSnapshot(file: File, nowMs: Long = System.currentTimeMillis()): AppsCacheSnapshot? {
        if (!file.exists()) return null
        val text = try {
            file.readText(Charsets.UTF_8)
        } catch (_: Throwable) {
            quarantineCorrupt(file, nowMs)
            return null
        }
        return parseSnapshot(text).getOrElse {
            quarantineCorrupt(file, nowMs)
            null
        }
    }

    fun parseSnapshot(text: String): Result<AppsCacheSnapshot> = runCatching {
        val parser = JsonParser(text)
        val root = parser.parseObject()
        val schema = (root["schemaVersion"] as? Number)?.toInt() ?: -1
        if (schema != APPS_CACHE_SCHEMA_VERSION) error("unsupported schemaVersion=$schema")
        val deviceKey = root["deviceKey"] as? String ?: ""
        val lastVerifiedAtEpochMs = (root["lastVerifiedAtEpochMs"] as? Number)?.toLong() ?: 0L
        val listSignature = root["listSignature"] as? String ?: ""
        val itemsAny = root["items"] as? List<*> ?: emptyList<Any?>()
        val items = ArrayList<AppsCacheItem>(itemsAny.size)
        for (entry in itemsAny) {
            val obj = entry as? Map<*, *> ?: continue
            val pkg = (obj["packageName"] as? String)?.trim().orEmpty()
            if (pkg.isEmpty()) continue
            val iconState = parseIconState(obj["iconState"] as? String)
            items.add(
                AppsCacheItem(
                    packageName = pkg,
                    activity = (obj["activity"] as? String).orEmpty(),
                    label = (obj["label"] as? String).orEmpty(),
                    iconFile = (obj["iconFile"] as? String).orEmpty().ifBlank { iconFileNameForPackage(pkg) },
                    iconState = iconState,
                    lastSeenAtEpochMs = (obj["lastSeenAtEpochMs"] as? Number)?.toLong() ?: 0L,
                    versionCode = (obj["versionCode"] as? Number)?.toLong(),
                    lastUpdateTime = (obj["lastUpdateTime"] as? Number)?.toLong(),
                ),
            )
        }
        AppsCacheSnapshot(
            schemaVersion = schema,
            deviceKey = deviceKey,
            lastVerifiedAtEpochMs = lastVerifiedAtEpochMs,
            listSignature = listSignature,
            items = items,
        )
    }

    fun serializeSnapshot(snapshot: AppsCacheSnapshot): String {
        val sb = StringBuilder(1024 + snapshot.items.size * 96)
        sb.append('{')
        field(sb, "schemaVersion", snapshot.schemaVersion).append(',')
        field(sb, "deviceKey", snapshot.deviceKey).append(',')
        field(sb, "lastVerifiedAtEpochMs", snapshot.lastVerifiedAtEpochMs).append(',')
        field(sb, "listSignature", snapshot.listSignature).append(',')
        sb.append("\"items\":[")
        snapshot.items.forEachIndexed { index, item ->
            if (index > 0) sb.append(',')
            sb.append('{')
            field(sb, "packageName", item.packageName).append(',')
            field(sb, "activity", item.activity).append(',')
            field(sb, "label", item.label).append(',')
            field(sb, "iconFile", item.iconFile).append(',')
            field(sb, "iconState", item.iconState.name).append(',')
            field(sb, "lastSeenAtEpochMs", item.lastSeenAtEpochMs).append(',')
            fieldNullableLong(sb, "versionCode", item.versionCode).append(',')
            fieldNullableLong(sb, "lastUpdateTime", item.lastUpdateTime)
            sb.append('}')
        }
        sb.append("]}")
        return sb.toString()
    }

    fun writeSnapshotAtomic(file: File, snapshot: AppsCacheSnapshot) {
        val parent = file.parentFile ?: throw IOException("missing parent for ${file.path}")
        if (!parent.exists() && !parent.mkdirs() && !parent.exists()) {
            throw IOException("cannot create ${parent.path}")
        }
        val tmp = File(parent, file.name + ".tmp")
        val bytes = serializeSnapshot(snapshot).toByteArray(Charsets.UTF_8)
        var fos: java.io.FileOutputStream? = null
        try {
            fos = java.io.FileOutputStream(tmp, false)
            fos.write(bytes)
            fos.flush()
            try {
                fos.fd.sync()
            } catch (_: Throwable) {
                // Best effort; rename still gives atomic replacement on most filesystems.
            }
            fos.close()
            fos = null
            if (!tmp.renameTo(file)) {
                // Windows may fail rename when target exists; fallback to copy+delete.
                tmp.copyTo(file, overwrite = true)
                if (!tmp.delete() && tmp.exists()) {
                    // stale tmp is harmless
                }
            }
        } finally {
            try { fos?.close() } catch (_: Throwable) {}
            if (tmp.exists() && file.exists()) {
                // cleanup leftover tmp when copy fallback was used
                if (tmp.length() == bytes.size.toLong()) {
                    runCatching { tmp.delete() }
                }
            }
        }
    }

    fun diffSnapshot(current: AppsCacheSnapshot?, fresh: List<FreshAppEntry>, iconExists: (String) -> Boolean = { false }): AppsCacheDiff {
        val currentItems = current?.items.orEmpty()
        val currentByPkg = LinkedHashMap<String, AppsCacheItem>(currentItems.size)
        for (item in currentItems) {
            if (item.packageName.isNotBlank()) currentByPkg[item.packageName] = item
        }
        val freshByPkg = LinkedHashMap<String, FreshAppEntry>(fresh.size)
        for (entry in fresh) {
            if (entry.packageName.isNotBlank()) freshByPkg[entry.packageName] = entry
        }

        val added = ArrayList<FreshAppEntry>()
        val removed = ArrayList<AppsCacheItem>()
        val activityChanged = ArrayList<Pair<AppsCacheItem, FreshAppEntry>>()
        val iconRetry = ArrayList<AppsCacheItem>()

        for ((pkg, entry) in freshByPkg) {
            val existing = currentByPkg[pkg]
            if (existing == null) {
                added.add(entry)
            } else {
                if (existing.activity != entry.activity && entry.activity.isNotBlank()) {
                    activityChanged.add(existing to entry)
                }
                val missingIcon = existing.iconState == IconState.FAILED_TEMP ||
                    existing.iconFile.isBlank() ||
                    !iconExists(existing.iconFile)
                if (missingIcon) iconRetry.add(existing)
            }
        }
        for ((pkg, item) in currentByPkg) {
            if (!freshByPkg.containsKey(pkg)) removed.add(item)
        }

        val samePackageSet = added.isEmpty() && removed.isEmpty()
        return AppsCacheDiff(
            added = added,
            removed = removed,
            activityChanged = activityChanged,
            iconRetry = iconRetry,
            samePackageSet = samePackageSet,
        )
    }

    fun isSafeIconFile(iconDir: File, iconFileName: String): Boolean {
        if (iconFileName.isBlank()) return false
        if (iconFileName.contains('/') || iconFileName.contains('\\')) return false
        if (iconFileName.contains("..")) return false
        val file = File(iconDir, iconFileName)
        val dirPath = runCatching { iconDir.canonicalPath }.getOrNull() ?: return false
        val filePath = runCatching { file.canonicalPath }.getOrNull() ?: return false
        return filePath == dirPath + File.separator + iconFileName
    }

    private fun parseIconState(value: String?): IconState = when (value?.uppercase(Locale.ROOT)) {
        "OK" -> IconState.OK
        "FAILED_TEMP" -> IconState.FAILED_TEMP
        else -> IconState.MISSING
    }

    private fun quarantineCorrupt(file: File, nowMs: Long) {
        val bad = File(file.parentFile, file.name + ".bad-$nowMs")
        try {
            if (!file.renameTo(bad)) {
                file.copyTo(bad, overwrite = true)
                file.delete()
            }
        } catch (_: Throwable) {
            // If quarantine fails, do not crash; caller treats as missing.
        }
    }

    private fun field(sb: StringBuilder, name: String, value: String): StringBuilder {
        sb.append('"').append(escapeJson(name)).append('"').append(':')
        sb.append('"').append(escapeJson(value)).append('"')
        return sb
    }

    private fun field(sb: StringBuilder, name: String, value: Long): StringBuilder {
        sb.append('"').append(escapeJson(name)).append('"').append(':').append(value)
        return sb
    }

    private fun field(sb: StringBuilder, name: String, value: Int): StringBuilder {
        sb.append('"').append(escapeJson(name)).append('"').append(':').append(value)
        return sb
    }

    private fun fieldNullableLong(sb: StringBuilder, name: String, value: Long?): StringBuilder {
        sb.append('"').append(escapeJson(name)).append('"').append(':')
        if (value == null) sb.append("null") else sb.append(value)
        return sb
    }

    private fun escapeJson(value: String): String {
        val out = StringBuilder(value.length + 8)
        for (ch in value) {
            when (ch) {
                '\\' -> out.append("\\\\")
                '"' -> out.append("\\\"")
                '\n' -> out.append("\\n")
                '\r' -> out.append("\\r")
                '\t' -> out.append("\\t")
                else -> if (ch.code < 0x20) out.append(String.format(Locale.US, "\\u%04x", ch.code)) else out.append(ch)
            }
        }
        return out.toString()
    }
}

/** Minimal JSON parser for the controlled apps cache schema. */
private class JsonParser(private val src: String) {
    private var i = 0

    fun parseObject(): Map<String, Any?> {
        skipWs(); expect('{'); skipWs()
        val map = LinkedHashMap<String, Any?>()
        if (peek() == '}') { i++; return map }
        while (true) {
            skipWs()
            val key = parseString()
            skipWs(); expect(':')
            val value = parseValue()
            map[key] = value
            skipWs()
            val c = peek()
            if (c == ',') { i++; continue }
            if (c == '}') { i++; break }
            error("expected , or } at $i")
        }
        return map
    }

    private fun parseArray(): List<Any?> {
        expect('['); skipWs()
        val list = ArrayList<Any?>()
        if (peek() == ']') { i++; return list }
        while (true) {
            val v = parseValue()
            list.add(v)
            skipWs()
            val c = peek()
            if (c == ',') { i++; continue }
            if (c == ']') { i++; break }
            error("expected , or ] at $i")
        }
        return list
    }

    private fun parseValue(): Any? {
        skipWs()
        return when (peek()) {
            '{' -> parseObject()
            '[' -> parseArray()
            '"' -> parseString()
            't' -> { expectLiteral("true"); true }
            'f' -> { expectLiteral("false"); false }
            'n' -> { expectLiteral("null"); null }
            '-', in '0'..'9' -> parseNumber()
            else -> error("unexpected char '${peek()}' at $i")
        }
    }

    private fun parseString(): String {
        expect('"')
        val sb = StringBuilder()
        while (i < src.length) {
            val ch = src[i++]
            when (ch) {
                '"' -> return sb.toString()
                '\\' -> {
                    if (i >= src.length) error("bad escape")
                    when (val esc = src[i++]) {
                        '"', '\\', '/' -> sb.append(esc)
                        'n' -> sb.append('\n')
                        'r' -> sb.append('\r')
                        't' -> sb.append('\t')
                        'b' -> sb.append('\b')
                        'f' -> sb.append('\u000C')
                        'u' -> {
                            if (i + 4 > src.length) error("bad unicode")
                            val hex = src.substring(i, i + 4)
                            sb.append(hex.toInt(16).toChar())
                            i += 4
                        }
                        else -> error("bad escape $esc")
                    }
                }
                else -> sb.append(ch)
            }
        }
        error("unterminated string")
    }

    private fun parseNumber(): Number {
        val start = i
        if (peek() == '-') i++
        while (i < src.length && src[i].isDigit()) i++
        var isDecimal = false
        if (i < src.length && src[i] == '.') { isDecimal = true; i++; while (i < src.length && src[i].isDigit()) i++ }
        if (i < src.length && (src[i] == 'e' || src[i] == 'E')) {
            isDecimal = true; i++
            if (i < src.length && (src[i] == '+' || src[i] == '-')) i++
            while (i < src.length && src[i].isDigit()) i++
        }
        val raw = src.substring(start, i)
        return if (isDecimal) raw.toDouble() else raw.toLongOrNull() ?: raw.toDouble()
    }

    private fun expectLiteral(lit: String) {
        if (!src.regionMatches(i, lit, 0, lit.length)) error("expected $lit at $i")
        i += lit.length
    }

    private fun skipWs() { while (i < src.length && src[i].isWhitespace()) i++ }
    private fun peek(): Char = if (i < src.length) src[i] else '\u0000'
    private fun expect(c: Char) { skipWs(); if (i >= src.length || src[i] != c) error("expected $c at $i"); i++ }
}
