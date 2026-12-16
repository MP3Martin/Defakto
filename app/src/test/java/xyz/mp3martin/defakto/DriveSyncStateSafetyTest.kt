package xyz.mp3martin.defakto

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import xyz.mp3martin.defakto.data.DrivePullOutcome
import xyz.mp3martin.defakto.data.driveSyncCheckClearsStaleError
import xyz.mp3martin.defakto.data.driveSyncCheckErrorToPersist
import xyz.mp3martin.defakto.data.driveSyncErrorForDisplay
import xyz.mp3martin.defakto.data.isCancellationFailure
import xyz.mp3martin.defakto.data.isTransientNetworkFailure
import xyz.mp3martin.defakto.data.persistableWorkerDriveError
import xyz.mp3martin.defakto.data.planDriveSync
import xyz.mp3martin.defakto.data.reconcileRemoteSync
import xyz.mp3martin.defakto.data.runCatchingDrive
import xyz.mp3martin.defakto.data.shouldSetRestorePendingOnRootSetup
import xyz.mp3martin.defakto.data.remote.DriveApiException
import xyz.mp3martin.defakto.data.remote.DriveFile
import xyz.mp3martin.defakto.data.remote.isStaleTransientDriveError
import xyz.mp3martin.defakto.data.remote.looksLikeTransientDriveError
import xyz.mp3martin.defakto.domain.AppStrings
import java.io.IOException
import java.net.SocketTimeoutException
import java.net.UnknownHostException

class DriveSyncStateSafetyTest {

    private val older = "2026-12-16T12:45:00.000Z"
    private val newer = "2026-12-16T12:53:48.000Z"

    @Test
    fun `interrupted matching upload md5 advances baseline and clears dirty only for same generation`() {
        val plan = planDriveSync(
            remoteModified = newer,
            lastSynced = older,
            localDirty = true,
            restorePending = false,
            remoteMd5 = "snapshot-hash",
            localMd5 = "local-hash-after-edit",
            remoteDeviceId = "device-b",
            localDeviceId = "device-a",
            remoteLocalRevision = null,
            currentLocalRevision = 8,
            snapshotRevision = 7,
            inFlightUploadMd5 = "snapshot-hash",
            inFlightUploadGeneration = 5L,
            currentDirtyGeneration = 5L,
        )
        assertEquals(DrivePullOutcome.IDLE, plan.outcome)
        assertTrue(plan.persistBaseline)
        assertTrue(plan.clearDirty)
        assertFalse(plan.setRestorePending)
        assertFalse(plan.enqueueBackup)
        assertFalse(plan.pullRemote)
    }

    @Test
    fun `interrupted upload with newer local edits keeps dirty and queues backup instead of restore prompt`() = runBlocking {
        val plan = planDriveSync(
            remoteModified = newer,
            lastSynced = older,
            localDirty = true,
            restorePending = true,
            remoteMd5 = "snapshot-hash",
            localMd5 = "local-hash-after-edit",
            remoteDeviceId = "device-b",
            localDeviceId = "device-a",
            remoteLocalRevision = null,
            currentLocalRevision = 8,
            snapshotRevision = 7,
            inFlightUploadMd5 = "SNAPSHOT-HASH",
            inFlightUploadGeneration = 5L,
            currentDirtyGeneration = 6L,
        )
        assertEquals(DrivePullOutcome.IDLE, plan.outcome)
        assertTrue(plan.persistBaseline)
        assertFalse(plan.clearDirty)
        assertFalse(plan.setRestorePending)
        assertTrue(plan.enqueueBackup)

        var persistedBaseline = false
        var persistedClearDirty: Boolean? = null
        var restorePendingSet: Boolean? = null
        var backupQueued = false
        val outcome = reconcileRemoteSync(
            lastSynced = older,
            localDirty = true,
            restorePending = true,
            localDeviceId = "device-a",
            fetchRemote = {
                DriveFile(
                    id = "db-1",
                    name = "defakto.db",
                    modifiedTime = newer,
                    md5Checksum = "snapshot-hash",
                )
            },
            readSnapshotRevision = { 7L },
            snapshotLocalMd5 = { "local-hash-after-edit" },
            readCurrentRevision = { 8L },
            persistBaseline = { _, _, _ -> persistedBaseline = true; persistedClearDirty = false },
            setRestorePending = { restorePendingSet = it },
            pullRemote = { error("must not pull over newer local edits") },
            inFlightUploadMd5 = "snapshot-hash",
            inFlightUploadGeneration = 5L,
            currentDirtyGeneration = 6L,
            enqueueBackup = { backupQueued = true },
        )
        assertEquals(DrivePullOutcome.IDLE, outcome)
        assertTrue(persistedBaseline)
        assertEquals(false, persistedClearDirty)
        assertNull(restorePendingSet)
        assertTrue(backupQueued)
    }

    @Test
    fun `automated root heal never sets restore pending`() {
        assertFalse(shouldSetRestorePendingOnRootSetup(allowRestorePrompt = false, existingDb = true))
        assertFalse(shouldSetRestorePendingOnRootSetup(allowRestorePrompt = false, existingDb = false))
        assertTrue(shouldSetRestorePendingOnRootSetup(allowRestorePrompt = true, existingDb = true))
        assertFalse(shouldSetRestorePendingOnRootSetup(allowRestorePrompt = true, existingDb = false))
    }

    @Test
    fun `transient unknown host sync check error is not persisted and idle clears stale error`() {
        val strings = AppStrings.forLanguage("cs")
        val error = UnknownHostException("Unable to resolve host \"www.googleapis.com\": No address associated with hostname")
        assertTrue(isTransientNetworkFailure(error))
        assertNull(driveSyncCheckErrorToPersist(error, "cs", strings.syncErrorTitle))
        assertTrue(driveSyncCheckClearsStaleError(DrivePullOutcome.IDLE))
        assertFalse(driveSyncCheckClearsStaleError(DrivePullOutcome.CONFLICT))
        assertFalse(driveSyncCheckClearsStaleError(DrivePullOutcome.PULLED))
        assertFalse(driveSyncCheckClearsStaleError(DrivePullOutcome.BASELINE_INITIALIZED))
    }

    @Test
    fun `transient classification covers socket and retryable http errors`() {
        assertTrue(isTransientNetworkFailure(SocketTimeoutException("timeout")))
        assertTrue(isTransientNetworkFailure(DriveApiException(503, message = "503: unavailable")))
        assertTrue(isTransientNetworkFailure(DriveApiException(429, message = "429: too many")))
        assertFalse(isTransientNetworkFailure(DriveApiException(404, message = "404: not found")))
        assertFalse(isTransientNetworkFailure(IllegalStateException("not signed in")))
    }

    @Test
    fun `cancellation propagates through guarded drive blocks and is not persisted`() = runBlocking {
        assertTrue(isCancellationFailure(IOException("Canceled")))
        var propagated = false
        try {
            runCatchingDrive<Unit> { throw CancellationException("cancelled") }
        } catch (e: CancellationException) {
            propagated = true
        }
        assertTrue(propagated)
        val strings = AppStrings.forLanguage("en")
        assertNull(persistableWorkerDriveError(CancellationException("cancelled"), "en", strings.syncMsgError, 3))
        assertNull(driveSyncCheckErrorToPersist(CancellationException("cancelled"), "en", strings.syncErrorTitle))
    }

    @Test
    fun `worker transient failure hides raw host text until repeated attempts then shows localized friendly text`() {
        val strings = AppStrings.forLanguage("en")
        val raw = UnknownHostException("Unable to resolve host \"www.googleapis.com\": No address associated with hostname")
        val fallback = strings.syncMsgError
        assertNull(persistableWorkerDriveError(raw, "en", fallback, runAttemptCount = 0))
        assertNull(persistableWorkerDriveError(raw, "en", fallback, runAttemptCount = 2))
        val message = persistableWorkerDriveError(raw, "en", fallback, runAttemptCount = 3)
        assertEquals(strings.syncMsgNetworkError, message)
        assertFalse(message.orEmpty().contains("UnknownHostException", ignoreCase = true))
        assertFalse(message.orEmpty().contains("googleapis", ignoreCase = true))
        assertEquals(strings.syncMsgNetworkError, driveSyncErrorForDisplay(raw, "en", fallback))
    }

    @Test
    fun `legacy transient error text is sanitized and stale transient prefs expire`() {
        assertTrue(looksLikeTransientDriveError("Unable to resolve host \"www.googleapis.com\""))
        assertTrue(looksLikeTransientDriveError("java.net.UnknownHostException"))
        assertFalse(looksLikeTransientDriveError("403: Permission denied"))
        val strings = AppStrings.forLanguage("cs")
        assertEquals(
            strings.syncMsgNetworkError,
            driveSyncErrorForDisplay(UnknownHostException("www.googleapis.com"), "cs", strings.syncErrorTitle),
        )
        assertTrue(isStaleTransientDriveError(transient = true, errorAt = 1_000L, now = 1_000L + 10 * 60 * 1000L))
        assertFalse(isStaleTransientDriveError(transient = true, errorAt = 1_000L, now = 1_000L + 1_000L))
        assertFalse(isStaleTransientDriveError(transient = false, errorAt = 0L, now = 10_000_000L))
    }
}
