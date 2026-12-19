package com.radba.remoto.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import kotlin.io.path.createTempDirectory

class AppsCacheStoreTest {

    @Test
    fun roundtripSnapshot() {
        val dir = createTempDirectory(prefix = "radba-apps-cache").toFile()
        try {
            val file = File(dir, "apps_cache_v1.json")
            val snapshot = AppsCacheSnapshot(
                schemaVersion = 1,
                deviceKey = "192.168.0.10:5555",
                lastVerifiedAtEpochMs = 123456789L,
                listSignature = AppsCacheStore.computeListSignature(listOf("com.b", "com.a")),
                items = listOf(
                    AppsCacheItem(
                        packageName = "com.a",
                        activity = "com.a/.Main",
                        label = "App A",
                        iconFile = "com.a.png",
                        iconState = IconState.OK,
                        lastSeenAtEpochMs = 100L,
                        versionCode = 7,
                        lastUpdateTime = 99L,
                    ),
                    AppsCacheItem(
                        packageName = "com.b",
                        activity = "com.b/.Main",
                        label = "App B",
                        iconFile = "com.b.png",
                        iconState = IconState.FAILED_TEMP,
                        lastSeenAtEpochMs = 101L,
                    ),
                ),
            )
            AppsCacheStore.writeSnapshotAtomic(file, snapshot)
            assertTrue(file.exists())
            val loaded = AppsCacheStore.readSnapshot(file, nowMs = 999L)
            assertNotNull(loaded)
            assertEquals(snapshot.deviceKey, loaded!!.deviceKey)
            assertEquals(snapshot.lastVerifiedAtEpochMs, loaded.lastVerifiedAtEpochMs)
            assertEquals(snapshot.listSignature, loaded.listSignature)
            assertEquals(2, loaded.items.size)
            assertEquals("com.a", loaded.items[0].packageName)
            assertEquals("App A", loaded.items[0].label)
            assertEquals(IconState.OK, loaded.items[0].iconState)
            assertEquals(7L, loaded.items[0].versionCode)
            assertEquals(IconState.FAILED_TEMP, loaded.items[1].iconState)
        } finally {
            dir.deleteRecursively()
        }
    }

    @Test
    fun atomicWriteLeavesValidFinalFile() {
        val dir = createTempDirectory(prefix = "radba-apps-cache").toFile()
        try {
            val file = File(dir, "apps_cache_v1.json")
            val snapshot = AppsCacheSnapshot(deviceKey = "host:5555", listSignature = "x", items = emptyList())
            AppsCacheStore.writeSnapshotAtomic(file, snapshot)
            val tmp = File(dir, "apps_cache_v1.json.tmp")
            assertFalse("tmp should not remain", tmp.exists())
            val loaded = AppsCacheStore.readSnapshot(file)
            assertNotNull(loaded)
            assertEquals("host:5555", loaded!!.deviceKey)
        } finally {
            dir.deleteRecursively()
        }
    }

    @Test
    fun corruptJsonIsQuarantinedAndReturnsNull() {
        val dir = createTempDirectory(prefix = "radba-apps-cache").toFile()
        try {
            val file = File(dir, "apps_cache_v1.json")
            file.writeText("{not json")
            val loaded = AppsCacheStore.readSnapshot(file, nowMs = 1234L)
            assertNull(loaded)
            assertFalse(file.exists())
            val bad = File(dir, "apps_cache_v1.json.bad-1234")
            assertTrue(bad.exists())
        } finally {
            dir.deleteRecursively()
        }
    }

    @Test
    fun unknownSchemaIsQuarantined() {
        val dir = createTempDirectory(prefix = "radba-apps-cache").toFile()
        try {
            val file = File(dir, "apps_cache_v1.json")
            file.writeText("""{"schemaVersion":99,"deviceKey":"h","items":[]}""")
            val loaded = AppsCacheStore.readSnapshot(file, nowMs = 55L)
            assertNull(loaded)
            assertTrue(File(dir, "apps_cache_v1.json.bad-55").exists())
        } finally {
            dir.deleteRecursively()
        }
    }

    @Test
    fun diffSameSetMeansNoFetch() {
        val current = AppsCacheSnapshot(
            deviceKey = "h",
            items = listOf(
                AppsCacheItem("com.a", activity = "com.a/.A", label = "A", iconFile = "com.a.png", iconState = IconState.OK),
                AppsCacheItem("com.b", activity = "com.b/.B", label = "B", iconFile = "com.b.png", iconState = IconState.OK),
            ),
        )
        val fresh = listOf(
            FreshAppEntry("com.b", "com.b/.B", "B"),
            FreshAppEntry("com.a", "com.a/.A", "A"),
        )
        val diff = AppsCacheStore.diffSnapshot(current, fresh) { true }
        assertTrue(diff.samePackageSet)
        assertTrue(diff.added.isEmpty())
        assertTrue(diff.removed.isEmpty())
        assertTrue(diff.activityChanged.isEmpty())
        assertTrue(diff.iconRetry.isEmpty())
        assertTrue(diff.needsListPersistOnly)
    }

    @Test
    fun diffAddedRemovedAndIconRetry() {
        val current = AppsCacheSnapshot(
            deviceKey = "h",
            items = listOf(
                AppsCacheItem("com.keep", activity = "com.keep/.A", label = "Keep", iconFile = "com.keep.png", iconState = IconState.OK),
                AppsCacheItem("com.remove", activity = "com.remove/.A", label = "Remove", iconFile = "com.remove.png", iconState = IconState.OK),
                AppsCacheItem("com.retry", activity = "com.retry/.A", label = "Retry", iconFile = "com.retry.png", iconState = IconState.FAILED_TEMP),
            ),
        )
        val fresh = listOf(
            FreshAppEntry("com.keep", "com.keep/.A", "Keep"),
            FreshAppEntry("com.retry", "com.retry/.A", "Retry"),
            FreshAppEntry("com.new", "com.new/.A", "New"),
        )
        val diff = AppsCacheStore.diffSnapshot(current, fresh) { name -> name != "com.retry.png" }
        assertEquals(listOf("com.new"), diff.added.map { it.packageName })
        assertEquals(listOf("com.remove"), diff.removed.map { it.packageName })
        assertFalse(diff.samePackageSet)
        assertEquals(listOf("com.retry"), diff.iconRetry.map { it.packageName })
    }

    @Test
    fun diffActivityChangedDoesNotForceIconFetch() {
        val current = AppsCacheSnapshot(
            deviceKey = "h",
            items = listOf(
                AppsCacheItem("com.a", activity = "com.a/.Old", label = "A", iconFile = "com.a.png", iconState = IconState.OK),
            ),
        )
        val fresh = listOf(FreshAppEntry("com.a", "com.a/.New", "A"))
        val diff = AppsCacheStore.diffSnapshot(current, fresh) { true }
        assertTrue(diff.samePackageSet)
        assertEquals(1, diff.activityChanged.size)
        assertTrue(diff.iconRetry.isEmpty())
        assertFalse(diff.needsListPersistOnly)
    }

    @Test
    fun iconFileSafetyBlocksTraversal() {
        val dir = createTempDirectory(prefix = "radba-icons").toFile()
        try {
            assertTrue(AppsCacheStore.isSafeIconFile(dir, "com.a.png"))
            assertFalse(AppsCacheStore.isSafeIconFile(dir, "../evil.png"))
            assertFalse(AppsCacheStore.isSafeIconFile(dir, "sub/evil.png"))
            assertFalse(AppsCacheStore.isSafeIconFile(dir, "..\\evil.png"))
            assertFalse(AppsCacheStore.isSafeIconFile(dir, ""))
        } finally {
            dir.deleteRecursively()
        }
    }

    @Test
    fun verifyPolicyRequiresAppsOnlineScrcpySessionAndNotDuplicate() {
        assertTrue(AppsVerifyPolicy.canVerifyAppsList(tabIsApps = true, online = true, videoReady = true, controlReady = false, alreadyVerifiedThisEntry = false, verifyRunning = false))
        assertTrue(AppsVerifyPolicy.canVerifyAppsList(tabIsApps = true, online = true, videoReady = false, controlReady = true, alreadyVerifiedThisEntry = false, verifyRunning = false))
        assertFalse(AppsVerifyPolicy.canVerifyAppsList(tabIsApps = false, online = true, videoReady = true, controlReady = true, alreadyVerifiedThisEntry = false, verifyRunning = false))
        assertFalse(AppsVerifyPolicy.canVerifyAppsList(tabIsApps = true, online = false, videoReady = true, controlReady = true, alreadyVerifiedThisEntry = false, verifyRunning = false))
        assertFalse(AppsVerifyPolicy.canVerifyAppsList(tabIsApps = true, online = true, videoReady = false, controlReady = false, alreadyVerifiedThisEntry = false, verifyRunning = false))
        assertFalse(AppsVerifyPolicy.canVerifyAppsList(tabIsApps = true, online = true, videoReady = true, controlReady = true, alreadyVerifiedThisEntry = true, verifyRunning = false))
        assertFalse(AppsVerifyPolicy.canVerifyAppsList(tabIsApps = true, online = true, videoReady = true, controlReady = true, alreadyVerifiedThisEntry = false, verifyRunning = true))
    }

    @Test
    fun verifyPolicyDefersOnlyWhenWaitingForAnyScrcpySession() {
        assertTrue(AppsVerifyPolicy.shouldDeferAppsVerification(tabIsApps = true, online = true, videoReady = false, controlReady = false, alreadyVerifiedThisEntry = false, verifyRunning = false))
        assertFalse(AppsVerifyPolicy.shouldDeferAppsVerification(tabIsApps = true, online = true, videoReady = false, controlReady = true, alreadyVerifiedThisEntry = false, verifyRunning = false))
        assertFalse(AppsVerifyPolicy.shouldDeferAppsVerification(tabIsApps = true, online = true, videoReady = true, controlReady = false, alreadyVerifiedThisEntry = false, verifyRunning = false))
        assertFalse(AppsVerifyPolicy.shouldDeferAppsVerification(tabIsApps = false, online = true, videoReady = false, controlReady = false, alreadyVerifiedThisEntry = false, verifyRunning = false))
        assertFalse(AppsVerifyPolicy.shouldDeferAppsVerification(tabIsApps = true, online = false, videoReady = false, controlReady = false, alreadyVerifiedThisEntry = false, verifyRunning = false))
        assertFalse(AppsVerifyPolicy.shouldDeferAppsVerification(tabIsApps = true, online = true, videoReady = false, controlReady = false, alreadyVerifiedThisEntry = true, verifyRunning = false))
    }

    @Test
    fun pendingManualRefreshReplacesNonManualPending() {
        assertEquals(AppsVerifyPolicy.PendingVerifyAction.START, AppsVerifyPolicy.pendingVerifyAction(hasActivePending = false, activePendingManual = false, incomingManual = false))
        assertEquals(AppsVerifyPolicy.PendingVerifyAction.START, AppsVerifyPolicy.pendingVerifyAction(hasActivePending = false, activePendingManual = false, incomingManual = true))
        assertEquals(AppsVerifyPolicy.PendingVerifyAction.KEEP_EXISTING, AppsVerifyPolicy.pendingVerifyAction(hasActivePending = true, activePendingManual = true, incomingManual = false))
        assertEquals(AppsVerifyPolicy.PendingVerifyAction.KEEP_EXISTING, AppsVerifyPolicy.pendingVerifyAction(hasActivePending = true, activePendingManual = true, incomingManual = true))
        assertEquals(AppsVerifyPolicy.PendingVerifyAction.KEEP_EXISTING, AppsVerifyPolicy.pendingVerifyAction(hasActivePending = true, activePendingManual = false, incomingManual = false))
        assertEquals(AppsVerifyPolicy.PendingVerifyAction.REPLACE_WITH_MANUAL, AppsVerifyPolicy.pendingVerifyAction(hasActivePending = true, activePendingManual = false, incomingManual = true))
    }
}
