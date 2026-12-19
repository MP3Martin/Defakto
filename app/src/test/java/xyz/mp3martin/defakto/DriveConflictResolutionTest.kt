package xyz.mp3martin.defakto

import kotlinx.coroutines.runBlocking
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import xyz.mp3martin.defakto.data.DrivePullOutcome
import xyz.mp3martin.defakto.data.ensureSeededCore
import xyz.mp3martin.defakto.data.ensureTaxStatusesForEntryYearsCore
import xyz.mp3martin.defakto.data.md5Hex
import xyz.mp3martin.defakto.data.planDriveSync
import xyz.mp3martin.defakto.data.reconcileRemoteSync
import xyz.mp3martin.defakto.data.db.Entry
import xyz.mp3martin.defakto.data.db.TaxYearStatus
import xyz.mp3martin.defakto.data.remote.DriveClient
import java.time.LocalDate

class DriveConflictResolutionTest {

    private val older = "2026-12-16T12:45:00.000Z"
    private val newer = "2026-12-16T12:53:48.000Z"

    @Test
    fun `unacknowledged same-device upload reconciles to idle and clears pending dirty`() {
        val plan = planDriveSync(
            remoteModified = newer,
            lastSynced = older,
            localDirty = true,
            restorePending = false,
            remoteMd5 = "abc123",
            localMd5 = "abc123",
            remoteDeviceId = "device-a",
            localDeviceId = "device-a",
            remoteLocalRevision = "7",
            currentLocalRevision = 7,
            snapshotRevision = 7,
        )
        assertEquals(DrivePullOutcome.IDLE, plan.outcome)
        assertTrue(plan.persistBaseline)
        assertTrue(plan.clearDirty)
        assertFalse(plan.setRestorePending)
        assertFalse(plan.pullRemote)
    }

    @Test
    fun `matching provenance heals a pending restore even without md5`() {
        val plan = planDriveSync(
            remoteModified = newer,
            lastSynced = older,
            localDirty = true,
            restorePending = true,
            remoteMd5 = null,
            localMd5 = "local-hash",
            remoteDeviceId = "device-a",
            localDeviceId = "device-a",
            remoteLocalRevision = "7",
            currentLocalRevision = 7,
            snapshotRevision = 7,
        )
        assertEquals(DrivePullOutcome.IDLE, plan.outcome)
        assertTrue(plan.persistBaseline)
        assertTrue(plan.clearDirty)
        assertFalse(plan.setRestorePending)
    }

    @Test
    fun `genuine two-device divergence sets restore pending`() {
        val plan = planDriveSync(
            remoteModified = newer,
            lastSynced = older,
            localDirty = true,
            restorePending = false,
            remoteMd5 = "remote-hash",
            localMd5 = "local-hash",
            remoteDeviceId = "device-b",
            localDeviceId = "device-a",
            remoteLocalRevision = "9",
            currentLocalRevision = 7,
            snapshotRevision = 7,
        )
        assertEquals(DrivePullOutcome.CONFLICT, plan.outcome)
        assertTrue(plan.setRestorePending)
        assertFalse(plan.persistBaseline)
        assertFalse(plan.clearDirty)
        assertFalse(plan.pullRemote)
    }

    @Test
    fun `clean local state restores newer differing remote`() {
        val plan = planDriveSync(
            remoteModified = newer,
            lastSynced = older,
            localDirty = false,
            restorePending = false,
            remoteMd5 = "remote-hash",
            localMd5 = "local-hash",
            remoteDeviceId = "device-b",
            localDeviceId = "device-a",
            remoteLocalRevision = "9",
            currentLocalRevision = 7,
            snapshotRevision = 7,
        )
        assertEquals(DrivePullOutcome.PULLED, plan.outcome)
        assertTrue(plan.pullRemote)
        assertFalse(plan.setRestorePending)
    }

    @Test
    fun `matching content does not clear dirty when revision advanced during snapshot`() {
        val plan = planDriveSync(
            remoteModified = newer,
            lastSynced = older,
            localDirty = true,
            restorePending = false,
            remoteMd5 = "abc123",
            localMd5 = "abc123",
            remoteDeviceId = "device-a",
            localDeviceId = "device-a",
            remoteLocalRevision = "8",
            currentLocalRevision = 8,
            snapshotRevision = 7,
        )
        assertEquals(DrivePullOutcome.IDLE, plan.outcome)
        assertTrue(plan.persistBaseline)
        assertFalse(plan.clearDirty)
    }

    @Test
    fun `startup seeding and tax status initialization leave dirty state untouched`() = runBlocking {
        val calls = mutableListOf<String>()
        ensureSeededCore(
            loadSettings = { null },
            upsertSettings = { calls.add("settings") },
            rulesCount = { 0 },
            upsertRules = { calls.add("rules:${it.size}") },
        )
        val statuses = mutableMapOf<Int, TaxYearStatus>()
        val inserted = ensureTaxStatusesForEntryYearsCore(
            loadEntries = {
                listOf(
                    Entry(
                        id = "e1",
                        kind = "INVOICE",
                        issueDate = LocalDate.of(2025, 3, 1),
                        paidDate = LocalDate.of(2025, 4, 1),
                    ),
                    Entry(
                        id = "j1",
                        kind = "JOB",
                        issueDate = LocalDate.of(2024, 1, 1),
                    ),
                )
            },
            hasStatus = { statuses.containsKey(it) },
            insertStatus = {
                statuses[it.year] = it
                calls.add("status:${it.year}")
            },
        )
        assertEquals(1, inserted)
        assertEquals(setOf(2025), statuses.keys)
        assertEquals(listOf("settings", "rules:3", "status:2025"), calls)
    }

    @Test
    fun `md5 helper returns lowercase hex digest`() {
        assertEquals("d41d8cd98f00b204e9800998ecf8427e", md5Hex(ByteArray(0)))
    }

    private fun driveHttp(
        authHeaders: MutableList<String?>,
        responseBody: String,
    ): OkHttpClient = OkHttpClient.Builder().addInterceptor { chain ->
        val request = chain.request()
        val auth = request.header("Authorization")
        authHeaders.add(auth)
        if (auth == "Bearer expired") {
            Response.Builder()
                .request(request)
                .protocol(Protocol.HTTP_1_1)
                .code(401)
                .message("Unauthorized")
                .body(
                    """{"error":{"code":401,"message":"Request had invalid authentication credentials."}}"""
                        .toResponseBody("application/json".toMediaType())
                )
                .build()
        } else {
            Response.Builder()
                .request(request)
                .protocol(Protocol.HTTP_1_1)
                .code(200)
                .message("OK")
                .body(responseBody.toResponseBody("application/json".toMediaType()))
                .build()
        }
    }.build()

    @Test
    fun `http 401 triggers one token refresh and retries Drive call`() = runBlocking {
        val authHeaders = mutableListOf<String?>()
        var refreshes = 0
        val body = """{"files":[{"id":"db-1","name":"defakto.db","modifiedTime":"$newer","md5Checksum":"abc123"}]}"""
        val client = DriveClient(
            tokenProvider = { "expired" },
            refreshAccessToken = { stale ->
                assertEquals("expired", stale)
                refreshes++
                "fresh"
            },
            http = driveHttp(authHeaders, body),
        )
        val remote = client.findByName("root", "defakto.db")
        assertNotNull(remote)
        assertEquals("db-1", remote?.id)
        assertEquals("abc123", remote?.md5Checksum)
        assertEquals(1, refreshes)
        assertEquals(listOf("Bearer expired", "Bearer fresh"), authHeaders)
    }

    @Test
    fun `startup 401 with restore pending self-heals when remote md5 matches local`() = runBlocking {
        val authHeaders = mutableListOf<String?>()
        var refreshes = 0
        val body = """{"files":[{"id":"db-1","name":"defakto.db","modifiedTime":"$newer","md5Checksum":"abc123"}]}"""
        val client = DriveClient(
            tokenProvider = { "expired" },
            refreshAccessToken = { stale ->
                assertEquals("expired", stale)
                refreshes++
                "fresh"
            },
            http = driveHttp(authHeaders, body),
        )
        var restorePending = true
        var dirty = true
        var persistedModified: String? = null
        var persistedMd5: String? = null
        var persistedClearDirty: Boolean? = null
        var pulled = false
        val outcome = reconcileRemoteSync(
            lastSynced = older,
            localDirty = true,
            restorePending = restorePending,
            localDeviceId = "device-a",
            fetchRemote = { client.findByName("root", "defakto.db") },
            readSnapshotRevision = { 7L },
            snapshotLocalMd5 = { "abc123" },
            readCurrentRevision = { 7L },
            persistBaseline = { modifiedTime, md5, clearDirty ->
                persistedModified = modifiedTime
                persistedMd5 = md5
                persistedClearDirty = clearDirty
                restorePending = false
                if (clearDirty) dirty = false
            },
            setRestorePending = { restorePending = it },
            pullRemote = { pulled = true },
        )
        assertEquals(DrivePullOutcome.IDLE, outcome)
        assertEquals(1, refreshes)
        assertEquals(listOf("Bearer expired", "Bearer fresh"), authHeaders)
        assertFalse(restorePending)
        assertFalse(dirty)
        assertEquals(newer, persistedModified)
        assertEquals("abc123", persistedMd5)
        assertEquals(true, persistedClearDirty)
        assertFalse(pulled)
    }
}
