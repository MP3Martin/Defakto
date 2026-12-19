package xyz.mp3martin.defakto.data

import android.content.Context
import android.util.Log
import androidx.room.withTransaction
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import xyz.mp3martin.defakto.data.db.AppSettings
import xyz.mp3martin.defakto.data.db.Client
import xyz.mp3martin.defakto.data.db.DefaktoDatabase
import xyz.mp3martin.defakto.data.db.Entry
import xyz.mp3martin.defakto.data.db.EntryKind
import xyz.mp3martin.defakto.data.db.InvoiceItem
import xyz.mp3martin.defakto.data.db.PaymentMethod
import xyz.mp3martin.defakto.data.db.PendingDriveDelete
import xyz.mp3martin.defakto.data.db.TaxRuleRow
import xyz.mp3martin.defakto.data.db.TaxYearStatus
import xyz.mp3martin.defakto.data.pdf.InvoicePdfRenderer
import xyz.mp3martin.defakto.data.pdf.InvoicePdfData
import xyz.mp3martin.defakto.data.remote.DRIVE_LOG_TAG
import xyz.mp3martin.defakto.data.remote.DriveApiException
import xyz.mp3martin.defakto.data.remote.DriveBackupCandidate
import xyz.mp3martin.defakto.data.remote.DriveChildrenResult
import xyz.mp3martin.defakto.data.remote.DriveClient
import xyz.mp3martin.defakto.data.remote.DriveReauthRequiredException
import xyz.mp3martin.defakto.data.remote.looksLikeTransientDriveError
import xyz.mp3martin.defakto.data.remote.DriveDeleteOutcome
import xyz.mp3martin.defakto.data.remote.DriveFile
import xyz.mp3martin.defakto.data.remote.GoogleDriveAuth
import xyz.mp3martin.defakto.data.remote.PendingRootCleanup
import xyz.mp3martin.defakto.domain.AppStrings
import xyz.mp3martin.defakto.domain.Numbering
import xyz.mp3martin.defakto.domain.TaxRules
import xyz.mp3martin.defakto.work.WorkScheduler
import java.io.File
import java.io.IOException
import java.security.MessageDigest
import java.time.LocalDate
import java.util.UUID

private val immediateDriveDeleteScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

/** Outcome of [DefaktoRepository.syncFromDriveIfNewer]. */
enum class DrivePullOutcome { IDLE, BASELINE_INITIALIZED, PULLED, CONFLICT }

/** Result of `pushDbNow()`: whether defakto.db was actually uploaded or safely skipped. */
enum class DrivePushResult { UPLOADED, SKIPPED_PENDING_RESTORE, SKIPPED_EMPTY_LOCAL }

/** Outcome of processing the offline Drive delete queue. */
internal data class DriveDeleteFlushOutcome(
    val done: Boolean,
    val lastError: Throwable? = null,
)

/** Result of deciding how to reconcile a remote defakto.db against local state. */
internal data class DriveSyncPlan(
    val outcome: DrivePullOutcome,
    val persistBaseline: Boolean = false,
    val clearDirty: Boolean = false,
    val setRestorePending: Boolean = false,
    val pullRemote: Boolean = false,
    val enqueueBackup: Boolean = false,
)

/** True for transient DNS/socket/HTTP failures that should not become sticky user-visible errors. */
internal fun isTransientNetworkFailure(t: Throwable): Boolean {
    var current: Throwable? = t
    while (current != null) {
        when (current) {
            is java.net.UnknownHostException -> return true
            is java.net.SocketTimeoutException -> return true
            is java.net.ConnectException -> return true
            is java.net.NoRouteToHostException -> return true
            is java.io.InterruptedIOException -> return true
            is java.net.SocketException -> return true
            is DriveApiException -> if (current.httpCode == 429 || current.httpCode == 500 ||
                current.httpCode == 502 || current.httpCode == 503 || current.httpCode == 504
            ) return true
        }
        current = current.cause
    }
    return false
}

/** Short localized text for display; raw DNS/socket exception text is never exposed. */
internal fun driveSyncErrorForDisplay(t: Throwable, language: String, fallback: String): String {
    val strings = AppStrings.forLanguage(language)
    return when {
        t is DriveReauthRequiredException -> t.message?.takeIf { it.isNotBlank() } ?: fallback
        isTransientNetworkFailure(t) -> strings.syncMsgNetworkError
        t is DriveApiException -> t.message?.takeIf { it.isNotBlank() } ?: fallback
        else -> fallback
    }
}

/** Sanitizes a persisted legacy/raw error message for Drive settings display. */
internal fun displayDriveSyncError(message: String, language: String, fallback: String): String {
    val clean = message.trim()
    return when {
        clean.isBlank() -> fallback
        looksLikeTransientDriveError(clean) -> AppStrings.forLanguage(language).syncMsgNetworkError
        else -> clean
    }
}

/** Error text to persist after a foreground sync check; transient/cancellation errors stay silent. */
internal fun driveSyncCheckErrorToPersist(t: Throwable, language: String, fallback: String): String? {
    if (isCancellationFailure(t) || isTransientNetworkFailure(t)) return null
    return driveSyncErrorForDisplay(t, language, fallback)
}

/** A successful IDLE Drive contact clears any stale sync error banner. */
internal fun driveSyncCheckClearsStaleError(outcome: DrivePullOutcome): Boolean =
    outcome == DrivePullOutcome.IDLE

/** Worker error text policy: transient failures stay silent until repeated attempts. */
internal fun persistableWorkerDriveError(
    t: Throwable,
    language: String,
    fallback: String,
    runAttemptCount: Int,
    transientThreshold: Int = 3,
): String? {
    if (isCancellationFailure(t)) return null
    if (isTransientNetworkFailure(t) && runAttemptCount < transientThreshold) return null
    return driveSyncErrorForDisplay(t, language, fallback)
}

/** Like runCatching, but always rethrows coroutine cancellation / OkHttp Canceled failures. */
internal suspend fun <T> runCatchingDrive(block: suspend () -> T): Result<T> =
    try {
        Result.success(block())
    } catch (e: Throwable) {
        if (isCancellationFailure(e)) throw e
        Result.failure(e)
    }

/** Automated root healing must never turn an existing defakto.db into a restore prompt. */
internal fun shouldSetRestorePendingOnRootSetup(allowRestorePrompt: Boolean, existingDb: Boolean): Boolean =
    allowRestorePrompt && existingDb

internal fun effectiveJobItemsForPromotion(
    jobItems: List<InvoiceItem>,
    isVatPayer: Boolean,
    defaultVatRatePercent: Int,
): List<InvoiceItem> = if (isVatPayer) {
    jobItems.map { if (it.vatRatePercent == 0) it.copy(vatRatePercent = defaultVatRatePercent) else it }
} else {
    jobItems
}

internal suspend fun replacePromotedInvoiceItems(
    entryId: String,
    items: List<InvoiceItem>,
    deleteForEntry: suspend (String) -> Unit,
    upsertAll: suspend (List<InvoiceItem>) -> Unit,
) {
    deleteForEntry(entryId)
    upsertAll(items)
}

internal fun pendingDriveDeleteFromEntrySnapshot(
    staleEntry: Entry,
    latestEntry: Entry?,
): PendingDriveDelete? {
    fun prefer(latest: String?, stale: String?): String? =
        latest?.takeIf { it.isNotBlank() } ?: stale?.takeIf { it.isNotBlank() }

    val pdfFileId = prefer(latestEntry?.drivePdfFileId, staleEntry.drivePdfFileId)
    val subfolderId = prefer(latestEntry?.driveSubfolderId, staleEntry.driveSubfolderId)
    if (pdfFileId == null && subfolderId == null) return null
    return PendingDriveDelete(
        drivePdfFileId = pdfFileId,
        driveSubfolderId = subfolderId,
        folderName = prefer(latestEntry?.driveSubfolderName, staleEntry.driveSubfolderName).orEmpty(),
    )
}

internal fun pendingDeleteFlushWithoutDriveResult(
    rows: List<PendingDriveDelete>,
    accountEmail: String?,
): Boolean = if (rows.isEmpty()) true else accountEmail.isNullOrBlank()

internal fun md5Hex(bytes: ByteArray): String {
    val digest = MessageDigest.getInstance("MD5").digest(bytes)
    return digest.joinToString("") { "%02x".format(it.toInt() and 0xff) }
}

internal fun isRemoteNewerTimestamp(remoteModified: String, lastSynced: String): Boolean {
    val remoteInstant = runCatching { java.time.Instant.parse(remoteModified) }.getOrNull()
    val lastInstant = runCatching { java.time.Instant.parse(lastSynced) }.getOrNull()
    return if (remoteInstant != null && lastInstant != null) {
        remoteInstant.isAfter(lastInstant)
    } else {
        // Drive timestamps are ISO-8601 UTC, so lexical order matches
        // chronological order when parsing is unavailable.
        remoteModified > lastSynced
    }
}

/**
 * Content-verified Drive sync decision. A remote timestamp newer than the stored
 * baseline is only a conflict when the local DB is dirty and the remote content
 * differs from a clean local snapshot (or same-device provenance differs).
 */
internal fun planDriveSync(
    remoteModified: String,
    lastSynced: String,
    localDirty: Boolean,
    restorePending: Boolean,
    remoteMd5: String?,
    localMd5: String,
    remoteDeviceId: String?,
    localDeviceId: String,
    remoteLocalRevision: String?,
    currentLocalRevision: Long,
    snapshotRevision: Long,
    inFlightUploadMd5: String? = null,
    inFlightUploadGeneration: Long? = null,
    currentDirtyGeneration: Long = 0L,
): DriveSyncPlan {
    val contentMatchesLocal =
        (remoteMd5 != null && remoteMd5.equals(localMd5, ignoreCase = true)) ||
            (remoteDeviceId != null &&
                remoteDeviceId == localDeviceId &&
                remoteLocalRevision == currentLocalRevision.toString())
    val clearDirty = localDirty && currentLocalRevision == snapshotRevision
    val remoteNewer = lastSynced.isBlank() || isRemoteNewerTimestamp(remoteModified, lastSynced)
    val interruptedOwnUpload = remoteNewer &&
        !inFlightUploadMd5.isNullOrBlank() &&
        remoteMd5 != null &&
        remoteMd5.equals(inFlightUploadMd5, ignoreCase = true)

    if (interruptedOwnUpload) {
        val generationMatches =
            inFlightUploadGeneration != null && currentDirtyGeneration == inFlightUploadGeneration
        return DriveSyncPlan(
            outcome = DrivePullOutcome.IDLE,
            persistBaseline = true,
            clearDirty = localDirty && generationMatches,
            enqueueBackup = localDirty && !generationMatches,
        )
    }

    if (restorePending) {
        return if (contentMatchesLocal) {
            DriveSyncPlan(
                outcome = DrivePullOutcome.IDLE,
                persistBaseline = true,
                clearDirty = clearDirty,
            )
        } else {
            DriveSyncPlan(outcome = DrivePullOutcome.IDLE)
        }
    }
    if (lastSynced.isBlank()) {
        return when {
            contentMatchesLocal -> DriveSyncPlan(
                outcome = DrivePullOutcome.IDLE,
                persistBaseline = true,
                clearDirty = clearDirty,
            )
            !localDirty -> DriveSyncPlan(
                outcome = DrivePullOutcome.BASELINE_INITIALIZED,
                persistBaseline = true,
            )
            else -> DriveSyncPlan(outcome = DrivePullOutcome.IDLE)
        }
    }
    if (!remoteNewer) {
        return DriveSyncPlan(outcome = DrivePullOutcome.IDLE)
    }
    return when {
        contentMatchesLocal -> DriveSyncPlan(
            outcome = DrivePullOutcome.IDLE,
            persistBaseline = true,
            clearDirty = clearDirty,
        )
        !localDirty -> DriveSyncPlan(
            outcome = DrivePullOutcome.PULLED,
            pullRemote = true,
        )
        else -> DriveSyncPlan(
            outcome = DrivePullOutcome.CONFLICT,
            setRestorePending = true,
        )
    }
}

internal fun invoiceYearsFor(entries: List<Entry>): Set<Int> =
    entries.filter { it.isInvoice }
        .flatMap { e -> listOfNotNull(e.issueDate.year, e.paidDate?.year, e.duzpDate?.year) }
        .toSet()

internal suspend fun ensureSeededCore(
    loadSettings: suspend () -> AppSettings?,
    upsertSettings: suspend (AppSettings) -> Unit,
    rulesCount: suspend () -> Int,
    upsertRules: suspend (List<TaxRuleRow>) -> Unit,
) {
    if (loadSettings() == null) upsertSettings(AppSettings())
    if (rulesCount() == 0) {
        val rows = (2025..2027).map { y ->
            val r = TaxRules.forYear(y)
            TaxRuleRow(
                year = y,
                dpfoRevenueThresholdCzk = r.dpfoRevenueThresholdCzk,
                csszSideActivityProfitLimitCzk = r.csszSideActivityProfitLimitCzk,
                vatTurnoverLimitCzk = r.vatTurnoverLimitCzk,
                vatTurnoverMandatoryLimitCzk = r.vatTurnoverMandatoryLimitCzk,
                basicTaxpayerCreditCzk = r.basicTaxpayerCreditCzk,
                flatRate60CapCzk = r.flatRate60CapCzk,
            )
        }
        upsertRules(rows)
    }
}

internal suspend fun ensureTaxStatusesForEntryYearsCore(
    loadEntries: suspend () -> List<Entry>,
    hasStatus: suspend (Int) -> Boolean,
    insertStatus: suspend (TaxYearStatus) -> Unit,
): Int {
    var inserted = 0
    for (year in invoiceYearsFor(loadEntries())) {
        if (!hasStatus(year)) {
            insertStatus(TaxYearStatus(year = year))
            inserted++
        }
    }
    return inserted
}

internal suspend fun ensureTaxStatusForYearIfEntriesCore(
    year: Int,
    loadEntries: suspend () -> List<Entry>,
    getStatus: suspend (Int) -> TaxYearStatus?,
    insertStatus: suspend (TaxYearStatus) -> Unit,
): TaxYearStatus? {
    val hasEntries = loadEntries().any { e ->
        e.isInvoice && (e.issueDate.year == year || e.paidDate?.year == year || e.duzpDate?.year == year)
    }
    if (!hasEntries) return getStatus(year)
    getStatus(year)?.let { return it }
    val created = TaxYearStatus(year = year)
    insertStatus(created)
    return created
}

/**
 * End-to-end remote-vs-local reconciliation once a remote DriveFile metadata
 * object is available. The fetch callback is where DriveClient obtains/refreshes
 * its access token, so a 401 refresh transparently feeds into this decision.
 */
internal suspend fun reconcileRemoteSync(
    lastSynced: String,
    localDirty: Boolean,
    restorePending: Boolean,
    localDeviceId: String,
    fetchRemote: suspend () -> DriveFile?,
    readSnapshotRevision: suspend () -> Long,
    snapshotLocalMd5: suspend () -> String,
    readCurrentRevision: suspend () -> Long,
    persistBaseline: suspend (modifiedTime: String, md5: String?, clearDirty: Boolean) -> Unit,
    setRestorePending: suspend (Boolean) -> Unit,
    pullRemote: suspend () -> Unit,
    inFlightUploadMd5: String? = null,
    inFlightUploadGeneration: Long? = null,
    currentDirtyGeneration: Long = 0L,
    enqueueBackup: suspend () -> Unit = {},
): DrivePullOutcome {
    val remote = fetchRemote() ?: return DrivePullOutcome.IDLE
    val remoteModified = remote.modifiedTime?.takeIf { it.isNotBlank() } ?: return DrivePullOutcome.IDLE
    val snapshotRevision = readSnapshotRevision()
    val localMd5 = snapshotLocalMd5()
    val currentRevision = readCurrentRevision()
    val plan = planDriveSync(
        remoteModified = remoteModified,
        lastSynced = lastSynced,
        localDirty = localDirty,
        restorePending = restorePending,
        remoteMd5 = remote.md5Checksum,
        localMd5 = localMd5,
        remoteDeviceId = remote.appProperties["deviceId"],
        localDeviceId = localDeviceId,
        remoteLocalRevision = remote.appProperties["localRevision"],
        currentLocalRevision = currentRevision,
        snapshotRevision = snapshotRevision,
        inFlightUploadMd5 = inFlightUploadMd5,
        inFlightUploadGeneration = inFlightUploadGeneration,
        currentDirtyGeneration = currentDirtyGeneration,
    )
    if (plan.persistBaseline) {
        persistBaseline(remoteModified, remote.md5Checksum, plan.clearDirty)
    }
    if (plan.setRestorePending) {
        setRestorePending(true)
    }
    if (plan.enqueueBackup) {
        enqueueBackup()
    }
    if (plan.pullRemote) {
        pullRemote()
    }
    return plan.outcome
}

/** Default app-owned backup folder in Google Drive (My Drive/Defakto). */
const val DEFAULT_DRIVE_ROOT_FOLDER = "Defakto"

/** Serializes Drive DB/delete/entry operations across all repository instances/workers. */
internal val driveSyncMutex = Mutex()

/**
 * Live multi-step Drive task text shown in the Drive settings tab. Supports
 * nested tasks so a cleanup step inside a backup/sync restores the outer text.
 */
object DriveTaskTracker {
    private val lock = Any()
    private data class Active(val id: Long, var text: String?)
    private var nextId = 0L
    private val stack = mutableListOf<Active>()
    private val _task = MutableStateFlow<String?>(null)
    val task: StateFlow<String?> = _task.asStateFlow()

    fun start(text: String?): Long = synchronized(lock) {
        val id = ++nextId
        stack.add(Active(id, text))
        publishLocked()
        id
    }

    fun update(id: Long, text: String?) = synchronized(lock) {
        val item = stack.firstOrNull { it.id == id }
        if (item != null) {
            item.text = text
            publishLocked()
        }
    }

    fun finish(id: Long) = synchronized(lock) {
        stack.removeAll { it.id == id }
        publishLocked()
    }

    fun clear() = synchronized(lock) {
        stack.clear()
        _task.value = null
    }

    private fun publishLocked() {
        _task.value = stack.lastOrNull { it.text != null }?.text
    }
}

internal data class RootSwitchDecision(val promptRestore: Boolean, val migrateFolders: Boolean)

/** Decides whether switching to a new backup root needs a restore prompt or folder migration. */
internal fun planRootSwitch(oldRootId: String?, newRootId: String, existingDbFileId: String?): RootSwitchDecision {
    val changingRoot = !oldRootId.isNullOrBlank() && oldRootId != newRootId
    return when {
        !changingRoot -> RootSwitchDecision(promptRestore = false, migrateFolders = false)
        !existingDbFileId.isNullOrBlank() -> RootSwitchDecision(promptRestore = true, migrateFolders = false)
        else -> RootSwitchDecision(promptRestore = false, migrateFolders = true)
    }
}

internal data class RootMigrationResult(val moved: Int, val requeued: Int)

/**
 * Moves each entry's Drive subfolder into the new root's Invoices folder.
 * A 404 means the folder is already gone, so its stale ids are cleared and a
 * fresh PDF sync is queued for that entry.
 */
internal suspend fun migrateDriveSubfolders(
    entries: List<Entry>,
    oldInvoicesId: String?,
    newInvoicesId: String,
    moveItem: suspend (fileId: String, oldParentId: String, newParentId: String) -> Unit,
    clearDriveIds: suspend (Entry) -> Unit,
    enqueuePdfSync: (entryId: String) -> Unit,
): RootMigrationResult {
    var moved = 0
    var requeued = 0
    for (entry in entries) {
        val folderId = entry.driveSubfolderId?.takeIf { it.isNotBlank() } ?: continue
        if (oldInvoicesId.isNullOrBlank()) {
            clearDriveIds(entry)
            enqueuePdfSync(entry.id)
            requeued++
            continue
        }
        try {
            moveItem(folderId, oldInvoicesId, newInvoicesId)
            moved++
        } catch (e: DriveApiException) {
            if (e.httpCode == 404) {
                clearDriveIds(entry)
                enqueuePdfSync(entry.id)
                requeued++
            } else {
                throw e
            }
        }
    }
    return RootMigrationResult(moved, requeued)
}

internal data class OldRootCleanupResult(
    val deletedDb: Boolean,
    val deletedInvoices: Boolean,
    val deletedRoot: Boolean,
    val completed: Boolean,
)

/** True for coroutine cancellation or OkHttp's "Canceled" IO error. */
internal fun isCancellationFailure(t: Throwable): Boolean {
    var current: Throwable? = t
    while (current != null) {
        if (current is CancellationException) return true
        if (current is java.io.IOException &&
            current.message?.contains("Canceled", ignoreCase = true) == true
        ) return true
        current = current.cause
    }
    return false
}

/**
 * Best-effort cleanup after an old backup root was migrated away from.
 * Removes the old defakto.db, its (now usually empty) Invoices folder, and the
 * auto-created default Defakto root when it has no remaining user files.
 * 403/404 outcomes are safe no-ops; custom user root folders are never deleted.
 * [OldRootCleanupResult.completed] stays false only for transient/retryable
 * failures so the pending cleanup can be retried later.
 */
internal suspend fun cleanupOldRootAfterMigration(
    oldRootId: String?,
    oldRootName: String?,
    oldInvoicesId: String?,
    findDb: suspend (parentId: String, name: String) -> DriveFile?,
    deleteFile: suspend (fileId: String) -> DriveDeleteOutcome,
): OldRootCleanupResult {
    if (oldRootId.isNullOrBlank()) return OldRootCleanupResult(false, false, false, completed = true)
    var completed = true
    var deletedDb = false
    try {
        val oldDb = findDb(oldRootId, DriveClient.DB_NAME)
        if (oldDb != null) {
            when (deleteFile(oldDb.id)) {
                DriveDeleteOutcome.DELETED -> deletedDb = true
                DriveDeleteOutcome.NOT_FOUND, DriveDeleteOutcome.FORBIDDEN -> Unit
                DriveDeleteOutcome.RETRY -> completed = false
            }
        }
    } catch (e: CancellationException) {
        throw e
    } catch (e: DriveApiException) {
        if (e.httpCode != 404) completed = false
    } catch (_: Throwable) {
        completed = false
    }
    var deletedInvoices = false
    if (!oldInvoicesId.isNullOrBlank()) {
        try {
            when (deleteFile(oldInvoicesId)) {
                DriveDeleteOutcome.DELETED -> deletedInvoices = true
                DriveDeleteOutcome.NOT_FOUND, DriveDeleteOutcome.FORBIDDEN -> Unit
                DriveDeleteOutcome.RETRY -> completed = false
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: DriveApiException) {
            if (e.httpCode != 404) completed = false
        } catch (_: Throwable) {
            completed = false
        }
    }
    var deletedRoot = false
    if (oldRootName == DriveClient.ROOT_FOLDER) {
        try {
            when (deleteFile(oldRootId)) {
                DriveDeleteOutcome.DELETED -> deletedRoot = true
                DriveDeleteOutcome.NOT_FOUND, DriveDeleteOutcome.FORBIDDEN -> Unit
                DriveDeleteOutcome.RETRY -> completed = false
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: DriveApiException) {
            if (e.httpCode != 404) completed = false
        } catch (_: Throwable) {
            completed = false
        }
    }
    return OldRootCleanupResult(deletedDb, deletedInvoices, deletedRoot, completed)
}

/** Result of advancing one queued Drive delete row; null row means the row can be removed. */
data class PendingDeleteStep(val row: PendingDriveDelete?, val retry: Boolean)

/** Guard: never start syncing an entry while queued Drive deletes remain. */
internal fun ensureNoPendingDriveDeletes(remaining: List<PendingDriveDelete>, targetFolderName: String = "") {
    val blocking = remaining.any { it.folderName.isBlank() || it.folderName == targetFolderName }
    if (blocking) {
        throw IllegalStateException("Pending Drive deletes incomplete")
    }
}

/**
 * Computes the archive name for a non-empty folder that returned 403 on delete:
 * "[Deleted] name", "[Deleted 2] name", ... until free.
 */
internal suspend fun nextDeletedFolderName(
    baseName: String,
    exists: suspend (String) -> Boolean,
): String {
    var suffix = 1
    while (true) {
        val candidate = if (suffix == 1) "[Deleted] $baseName" else "[Deleted $suffix] $baseName"
        if (!exists(candidate)) return candidate
        suffix++
    }
}

/** Expected invoice PDF name from the Drive subfolder's `date_displayNumber[_client]` name. */
internal fun expectedInvoicePdfFileName(folderName: String): String? {
    val parts = folderName.split('_')
    if (parts.size < 2 || parts[0].isBlank()) return null
    val displayNumber = parts[1].takeIf { it.isNotBlank() } ?: return null
    return "$displayNumber.pdf"
}

/**
 * ls-first delete state machine. When a subfolder exists, list its children:
 * - only the invoice PDF (or empty): delete the folder atomically in one call;
 * - user-added files or 403 on listing: delete the PDF with a Room checkpoint,
 *   then archive the folder as "[Deleted] ..." so user files are preserved;
 * - 403 on direct folder delete: delete the PDF, then archive the folder;
 * - 404 on listing: folder and PDF are already gone;
 * - RETRY keeps the row queued without deleting anything.
 * A blank subfolder id (legacy root-level PDF) deletes just the PDF.
 */
internal suspend fun advancePendingDelete(
    row: PendingDriveDelete,
    delete: suspend (String) -> DriveDeleteOutcome,
    listChildren: suspend (String) -> DriveChildrenResult,
    checkpoint: suspend (PendingDriveDelete) -> Unit = {},
    archivedNameExists: suspend (String) -> Boolean = { false },
    renameFolder: suspend (String, String) -> Boolean = { _, _ -> true },
): PendingDeleteStep {
    var current = row

    suspend fun deletePdfAndCheckpoint(): PendingDeleteStep? {
        val pdfId = current.drivePdfFileId?.takeIf { it.isNotBlank() } ?: return null
        return when (delete(pdfId)) {
            DriveDeleteOutcome.RETRY -> PendingDeleteStep(current, retry = true)
            DriveDeleteOutcome.DELETED, DriveDeleteOutcome.NOT_FOUND, DriveDeleteOutcome.FORBIDDEN -> {
                current = current.copy(drivePdfFileId = null)
                checkpoint(current)
                null
            }
        }
    }

    suspend fun archiveFolder(folderId: String): Boolean {
        val baseName = current.folderName.ifBlank { folderId }
        val archivedName = nextDeletedFolderName(baseName, archivedNameExists)
        return try {
            renameFolder(folderId, archivedName)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Throwable) {
            false
        }
    }

    val folderId = current.driveSubfolderId?.takeIf { it.isNotBlank() }
    if (folderId == null) {
        deletePdfAndCheckpoint()?.let { return it }
    } else {
        when (val listing = listChildren(folderId)) {
            DriveChildrenResult.NotFound -> {
                current = current.copy(drivePdfFileId = null, driveSubfolderId = null)
            }
            DriveChildrenResult.Retry -> return PendingDeleteStep(current, retry = true)
            DriveChildrenResult.Forbidden -> {
                deletePdfAndCheckpoint()?.let { return it }
                if (!archiveFolder(folderId)) return PendingDeleteStep(current, retry = true)
                current = current.copy(driveSubfolderId = null)
            }
            is DriveChildrenResult.Success -> {
                val expectedPdfName = expectedInvoicePdfFileName(current.folderName)
                val pdfId = current.drivePdfFileId?.takeIf { it.isNotBlank() }
                val onlyInvoicePdfChildren = listing.children.all { child ->
                    child.id == pdfId ||
                        (!child.isFolder && expectedPdfName != null && child.name == expectedPdfName)
                }
                if (onlyInvoicePdfChildren) {
                    when (delete(folderId)) {
                        DriveDeleteOutcome.RETRY -> return PendingDeleteStep(current, retry = true)
                        DriveDeleteOutcome.DELETED, DriveDeleteOutcome.NOT_FOUND ->
                            current = current.copy(drivePdfFileId = null, driveSubfolderId = null)
                        DriveDeleteOutcome.FORBIDDEN -> {
                            deletePdfAndCheckpoint()?.let { return it }
                            if (!archiveFolder(folderId)) return PendingDeleteStep(current, retry = true)
                            current = current.copy(driveSubfolderId = null)
                        }
                    }
                } else {
                    deletePdfAndCheckpoint()?.let { return it }
                    if (!archiveFolder(folderId)) return PendingDeleteStep(current, retry = true)
                    current = current.copy(driveSubfolderId = null)
                }
            }
        }
    }
    val done = current.drivePdfFileId.isNullOrBlank() && current.driveSubfolderId.isNullOrBlank()
    return PendingDeleteStep(if (done) null else current, retry = false)
}

/**
 * Resolves the Drive subfolder for an entry with no stored driveSubfolderId:
 * adopts an existing unowned folder matching desiredName, otherwise creates desiredName.
 */
internal suspend fun planDriveSubfolder(
    entry: Entry,
    desiredName: String,
    invoicesFolderId: String,
    findFolder: suspend (String, String) -> DriveFile?,
    isFolderBound: suspend (String, String) -> Boolean,
    createFolder: suspend (String, String) -> DriveFile,
): Entry {
    if (entry.driveSubfolderId != null) return entry
    val existing = findFolder(invoicesFolderId, desiredName)
    if (existing != null && !isFolderBound(existing.id, entry.id)) {
        return entry.copy(
            driveSubfolderId = existing.id,
            driveSubfolderName = existing.name.ifBlank { desiredName },
        )
    }
    val folder = createFolder(desiredName, invoicesFolderId)
    return entry.copy(driveSubfolderId = folder.id, driveSubfolderName = desiredName)
}

/**
 * Keeps an existing entry folder in sync: renames it when needed, and if the
 * rename returns HTTP 404 (folder deleted in Drive), clears stale ids and
 * recreates/adopts the folder cleanly.
 */
internal suspend fun prepareDriveSubfolder(
    entry: Entry,
    desiredName: String,
    invoicesFolderId: String,
    findFolder: suspend (String, String) -> DriveFile?,
    isFolderBound: suspend (String, String) -> Boolean,
    createFolder: suspend (String, String) -> DriveFile,
    renameFolder: suspend (String, String) -> Unit,
): Entry {
    if (entry.driveSubfolderId == null) {
        return planDriveSubfolder(entry, desiredName, invoicesFolderId, findFolder, isFolderBound, createFolder)
    }
    if (entry.driveSubfolderName != desiredName && entry.driveSubfolderName.isNotBlank()) {
        return try {
            renameFolder(entry.driveSubfolderId, desiredName)
            entry.copy(driveSubfolderName = desiredName)
        } catch (e: DriveApiException) {
            if (e.httpCode == 404) {
                val cleared = entry.copy(driveSubfolderId = null, driveSubfolderName = "", drivePdfFileId = null)
                planDriveSubfolder(cleared, desiredName, invoicesFolderId, findFolder, isFolderBound, createFolder)
            } else throw e
        }
    }
    return entry
}

/**
 * Resolves the PDF id for an entry: keeps its own id, adopts an unowned existing
 * PDF of the same name inside its folder, or returns null to trigger upload.
 */
internal suspend fun planDrivePdfId(
    entry: Entry,
    pdfName: String,
    findFile: suspend (String, String) -> DriveFile?,
    isPdfBound: suspend (String, String) -> Boolean,
): String? {
    entry.drivePdfFileId?.takeIf { it.isNotBlank() }?.let { return it }
    val folderId = entry.driveSubfolderId ?: return null
    val existing = findFile(folderId, pdfName) ?: return null
    return if (!isPdfBound(existing.id, entry.id)) existing.id else null
}

/**
 * Uploads/updates the invoice PDF with 404 recovery:
 * - updateFileContent 404 clears the stale drivePdfFileId and uploads a fresh PDF;
 * - an upload 404 (stale folder id) recreates the folder once and uploads again.
 */
internal suspend fun syncDrivePdf(
    entry: Entry,
    pdfName: String,
    pdfBytes: ByteArray,
    findFile: suspend (String, String) -> DriveFile?,
    isPdfBound: suspend (String, String) -> Boolean,
    updateFile: suspend (String, ByteArray) -> Unit,
    uploadFile: suspend (String, ByteArray) -> String,
    recreateFolder: suspend () -> Entry,
): Entry {
    var current = entry
    val existingId = try {
        planDrivePdfId(current, pdfName, findFile, isPdfBound)
    } catch (e: DriveApiException) {
        if (e.httpCode == 404) null else throw e
    }
    if (existingId != null) {
        try {
            updateFile(existingId, pdfBytes)
            return current.copy(drivePdfFileId = existingId)
        } catch (e: DriveApiException) {
            if (e.httpCode == 404) {
                current = current.copy(drivePdfFileId = null)
            } else throw e
        }
    }
    val folderId = current.driveSubfolderId
    if (folderId != null) {
        try {
            return current.copy(drivePdfFileId = uploadFile(folderId, pdfBytes))
        } catch (e: DriveApiException) {
            if (e.httpCode != 404) throw e
        }
    }
    val recreated = recreateFolder().copy(drivePdfFileId = null)
    val newFolderId = recreated.driveSubfolderId ?: return recreated
    return recreated.copy(drivePdfFileId = uploadFile(newFolderId, pdfBytes))
}

class DefaktoRepository(private val appContext: Context) {
    val db: DefaktoDatabase = DefaktoDatabase.get(appContext)
    val settingsDao get() = db.settingsDao()
    val clientDao get() = db.clientDao()
    val entryDao get() = db.entryDao()
    val itemDao get() = db.itemDao()
    val taxDao get() = db.taxDao()
    val pendingDriveDeleteDao get() = db.pendingDriveDeleteDao()

    val settings: Flow<AppSettings?> = settingsDao.observe()
    val clients: Flow<List<Client>> = clientDao.observeAll()
    val entries: Flow<List<Entry>> = entryDao.observeAll()
    val taxStatuses: Flow<List<TaxYearStatus>> = taxDao.observeStatuses()
    val taxRules: Flow<List<TaxRuleRow>> = taxDao.observeRules()

    suspend fun itemsOf(entryId: String): List<InvoiceItem> = itemDao.listForEntry(entryId)
    suspend fun entryById(id: String): Entry? = entryDao.getById(id)
    suspend fun currentSettings(): AppSettings = settingsDao.get() ?: AppSettings().also { settingsDao.upsert(it) }

    fun driveClient(): DriveClient? {
        if (GoogleDriveAuth.accountEmail(appContext) == null) return null
        return DriveClient(
            tokenProvider = { GoogleDriveAuth.getToken(appContext) },
            refreshAccessToken = { staleToken -> GoogleDriveAuth.refreshToken(appContext, staleToken) },
            languageProvider = { currentSettings().appLanguage },
        )
    }

    suspend fun ensureSeeded() = withContext(Dispatchers.IO) {
        ensureSeededCore(
            loadSettings = { settingsDao.get() },
            upsertSettings = { settingsDao.upsert(it) },
            rulesCount = { taxDao.rulesCount() },
            upsertRules = { taxDao.upsertRules(it) },
        )
    }

    private suspend fun touchSettings(transform: (AppSettings) -> AppSettings) {
        val cur = currentSettings()
        settingsDao.upsert(transform(cur).copy(updatedAt = System.currentTimeMillis()))
        settingsDao.bumpRevision()
    }

    /** Snapshots the current supplier (AppSettings) details onto an entry for stable PDF rendering. */
    private fun Entry.snapshotSupplierFrom(s: AppSettings): Entry = copy(
        supplierName = s.name,
        supplierIssuerName = s.issuerName,
        supplierIco = s.ico,
        supplierDic = s.dic.orEmpty(),
        supplierStreet = s.street,
        supplierCity = s.city,
        supplierZip = s.zip,
        supplierEmail = s.email,
        supplierPhone = s.phone,
        supplierBankAccount = s.bankAccount,
        supplierIban = s.iban,
        supplierSwift = s.swift,
        supplierRegisterNote = s.registerNote,
        supplierIsVatPayer = s.isVatPayer,
        supplierConstantSymbol = s.constantSymbol,
        supplierPdfLanguage = s.pdfLanguage,
    )

    /** Marks the local DB dirty since the last successful Drive upload/pull. */
    private fun markLocalDirty() {
        GoogleDriveAuth.markLocalDirtySinceSync(appContext)
    }

    /** Every user-data write marks the DB dirty; linked accounts also queue a backup upload. */
    private suspend fun onLocalDataChanged() {
        markLocalDirty()
        if (currentSettings().driveRootFolderId != null) WorkScheduler.enqueueBackup(appContext)
    }

    suspend fun saveSettings(settings: AppSettings, enqueueBackup: Boolean = true) {
        settingsDao.upsert(settings.copy(updatedAt = System.currentTimeMillis()))
        settingsDao.bumpRevision()
        // Even backup-suppressed saves (e.g. notification snooze) are local
        // changes that must not be silently overwritten by a remote pull.
        markLocalDirty()
        if (enqueueBackup && settings.driveRootFolderId != null) WorkScheduler.enqueueBackup(appContext)
    }

    suspend fun updateSettings(transform: (AppSettings) -> AppSettings) {
        touchSettings(transform)
        onLocalDataChanged()
    }

    suspend fun saveClient(client: Client) {
        clientDao.upsert(client.copy(updatedAt = System.currentTimeMillis()))
        settingsDao.bumpRevision()
        onLocalDataChanged()
    }

    suspend fun deleteClient(id: String) {
        clientDao.deleteById(id)
        settingsDao.bumpRevision()
        onLocalDataChanged()
    }

    suspend fun nextInvoiceSequence(year: Int): Int {
        val from = LocalDate.of(year, 1, 1)
        val to = from.plusYears(1)
        val activeMax = entryDao.maxSequenceForYear(EntryKind.INVOICE.name, from, to)
        return Numbering.nextGapFreeSequence(activeMax)
    }

    suspend fun nextJobSequence(): Int =
        Numbering.nextGapFreeSequence(entryDao.maxJobSequence())

    /**
     * Creates or updates an entry plus its items in a single transaction.
     * Assigns the next gap-free sequence/display number on creation.
     */
    suspend fun saveEntry(entry: Entry, items: List<InvoiceItem>): Entry = withContext(Dispatchers.IO) {
        val settings = currentSettings()
        var saved = entry
        db.withTransaction {
            val existing = if (entry.id.isNotBlank()) entryDao.getById(entry.id) else null
            if (existing == null) {
                val isInvoice = entry.kind == EntryKind.INVOICE.name
                val seq = if (isInvoice) nextInvoiceSequence(entry.issueDate.year) else nextJobSequence()
                val display = if (isInvoice) {
                    Numbering.formatInvoiceNumber(settings.invoiceNumberFormat, entry.issueDate.year, seq)
                } else {
                    Numbering.formatJobNumber(seq)
                }
                saved = entry.copy(
                    id = entry.id.ifBlank { UUID.randomUUID().toString() },
                    sequenceNumber = seq,
                    jobSequenceNumber = if (isInvoice) 0 else seq,
                    displayNumber = display,
                    variableSymbol = Numbering.variableSymbolFor(display, isInvoice),
                    driveSubfolderName = Numbering.subfolderName(entry.issueDate, display, entry.clientName),
                    createdAt = System.currentTimeMillis(),
                    updatedAt = System.currentTimeMillis(),
                )
            } else {
                var updated = entry.copy(
                    sequenceNumber = existing.sequenceNumber,
                    jobSequenceNumber = existing.jobSequenceNumber,
                    displayNumber = existing.displayNumber,
                    variableSymbol = existing.variableSymbol,
                    drivePdfFileId = existing.drivePdfFileId,
                    driveSubfolderId = existing.driveSubfolderId,
                    createdAt = existing.createdAt,
                    updatedAt = System.currentTimeMillis(),
                )
                // Renumber only when a JOB edit keeps its identity; display never changes on edit.
                updated = updated.copy(
                    driveSubfolderName = Numbering.subfolderName(updated.issueDate, updated.displayNumber, updated.clientName)
                )
                saved = updated
            }
            // Refresh the supplier snapshot on every create/edit so the local
            // PDF always renders with the supplier details as of this save.
            saved = saved.snapshotSupplierFrom(settings)
            val isVatPayer = settings.isVatPayer
            val breakdown = xyz.mp3martin.defakto.domain.VatCalculator.breakdown(
                items.map { it.lineTotalHalere to if (isVatPayer) it.vatRatePercent else 0 },
                isVatPayer,
            )
            saved = saved.copy(totalHalere = breakdown.grossHalere, baseAmountHalere = breakdown.baseHalere)
            if (saved.displayNumber.isNotBlank() &&
                entryDao.countDuplicateDisplayNumber(saved.kind, saved.displayNumber, saved.id) > 0
            ) {
                error(
                    if (settings.appLanguage == "en") "A document with number ${saved.displayNumber} already exists."
                    else "Doklad s číslem ${saved.displayNumber} už existuje."
                )
            }
            entryDao.upsert(saved)
            itemDao.deleteForEntry(saved.id)
            itemDao.upsertAll(
                items.mapIndexed { idx, item ->
                    item.copy(
                        id = item.id.ifBlank { UUID.randomUUID().toString() },
                        entryId = saved.id, position = idx,
                        vatRatePercent = if (isVatPayer) item.vatRatePercent else 0,
                    )
                }
            )
        }
        settingsDao.bumpRevision()
        onLocalDataChanged()
        // Background Drive mirror of the PDF (and subfolder); local rendering
        // never waits for the network.
        if (currentSettings().driveInvoicesFolderId != null) {
            WorkScheduler.enqueuePdfSync(appContext, saved.id)
        }
        saved
    }

    // Payment status is local metadata only: it must never call
    // syncEntryToDrive or regenerate/upload the invoice PDF. Only the DB backup
    // is refreshed.
    suspend fun markPaid(entryId: String, paid: Boolean) {
        entryDao.setPaid(entryId, paid, if (paid) LocalDate.now() else null)
        settingsDao.bumpRevision()
        onLocalDataChanged()
    }

    /** Promotes a JOB to a fully numbered INVOICE (local part; Drive PDF mirror enqueued). */
    suspend fun promoteJobToInvoice(job: Entry): Entry = withContext(Dispatchers.IO) {
        require(job.kind == EntryKind.JOB.name) { "Only a JOB can be promoted" }
        val settings = currentSettings()
        val seq = nextInvoiceSequence(job.issueDate.year)
        val display = Numbering.formatInvoiceNumber(settings.invoiceNumberFormat, job.issueDate.year, seq)
        // For VAT payers, give items without a rate the default rate and recompute totals.
        val jobItems = itemDao.listForEntry(job.id)
        val effectiveItems = effectiveJobItemsForPromotion(
            jobItems = jobItems,
            isVatPayer = settings.isVatPayer,
            defaultVatRatePercent = settings.defaultVatRatePercent,
        )
        val breakdown = xyz.mp3martin.defakto.domain.VatCalculator.breakdown(
            effectiveItems.map { it.lineTotalHalere to if (settings.isVatPayer) it.vatRatePercent else 0 },
            settings.isVatPayer,
        )
        val promoted = job.copy(
            kind = EntryKind.INVOICE.name,
            sequenceNumber = seq,
            displayNumber = display,
            variableSymbol = Numbering.variableSymbolFor(display, true),
            dueDate = job.dueDate ?: job.issueDate.plusDays(settings.defaultDueDays.toLong()),
            paymentMethod = job.paymentMethod.ifBlank { PaymentMethod.BANK_TRANSFER.name },
            driveSubfolderName = Numbering.promotedSubfolderName(
                job.driveSubfolderName.ifBlank { Numbering.subfolderName(job.issueDate, job.displayNumber, job.clientName) },
                job.displayNumber, display,
            ),
            drivePdfFileId = null,
            totalHalere = breakdown.grossHalere,
            baseAmountHalere = breakdown.baseHalere,
            updatedAt = System.currentTimeMillis(),
        ).snapshotSupplierFrom(settings)
        db.withTransaction {
            if (entryDao.countDuplicateDisplayNumber(EntryKind.INVOICE.name, display, promoted.id) > 0) {
                error(
                    if (settings.appLanguage == "en") "A document with number $display already exists."
                    else "Doklad s číslem $display už existuje."
                )
            }
            entryDao.upsert(promoted)
            replacePromotedInvoiceItems(
                entryId = promoted.id,
                items = effectiveItems,
                deleteForEntry = itemDao::deleteForEntry,
                upsertAll = itemDao::upsertAll,
            )
        }
        settingsDao.bumpRevision()
        onLocalDataChanged()
        if (currentSettings().driveInvoicesFolderId != null) {
            WorkScheduler.enqueuePdfSync(appContext, promoted.id)
        }
        promoted
    }

    suspend fun saveTaxStatus(status: TaxYearStatus) {
        taxDao.upsertStatus(status)
        settingsDao.bumpRevision()
        onLocalDataChanged()
    }

    /**
     * Creates a default TaxYearStatus for [year] only when that year has invoices.
     * Startup/TaxScreen auto-initialization is synthetic state and must not mark
     * the DB dirty, bump localRevision or enqueue a backup.
     */
    suspend fun ensureTaxStatusForYearIfEntries(year: Int): TaxYearStatus? = withContext(Dispatchers.IO) {
        ensureTaxStatusForYearIfEntriesCore(
            year = year,
            loadEntries = { entryDao.listAll() },
            getStatus = { taxDao.getStatus(it) },
            insertStatus = { taxDao.upsertStatus(it) },
        )
    }

    /** Auto-initializes TaxYearStatus rows for years touched by invoices without dirtying the DB. */
    suspend fun ensureTaxStatusesForEntryYears(): Unit = withContext(Dispatchers.IO) {
        ensureTaxStatusesForEntryYearsCore(
            loadEntries = { entryDao.listAll() },
            hasStatus = { taxDao.getStatus(it) != null },
            insertStatus = { taxDao.upsertStatus(it) },
        )
    }

    suspend fun saveTaxRules(rules: List<TaxRuleRow>) {
        taxDao.upsertRules(rules)
        settingsDao.bumpRevision()
        onLocalDataChanged()
    }

    // ---------- Google Drive ----------

    data class RootSetup(
        val invoicesFolderId: String,
        val existingDbFileId: String?,
        val noOp: Boolean = false,
    )
    data class PreparedBackup(
        val db: DefaktoDatabase,
        val settings: AppSettings,
        val rootId: String,
        val drive: DriveClient,
        val snapshotRevision: Long,
        val dirtyGeneration: Long,
        val bytes: ByteArray,
        val md5: String,
    )

    internal suspend fun <T> withDriveSyncLock(block: suspend () -> T): T =
        driveSyncMutex.withLock { block() }

    private fun dbAppProperties(snapshotRevision: Long): Map<String, String> = mapOf(
        "deviceId" to GoogleDriveAuth.deviceId(appContext),
        "localRevision" to snapshotRevision.toString(),
    )

    private suspend fun uploadDbBytes(
        drive: DriveClient,
        existingFileId: String?,
        bytes: ByteArray,
        rootId: String,
        snapshotRevision: Long,
    ): DriveFile {
        val appProperties = dbAppProperties(snapshotRevision)
        return if (existingFileId != null) {
            drive.updateFileContent(
                existingFileId,
                "application/x-sqlite3",
                bytes,
                appProperties = appProperties,
            )
        } else {
            drive.uploadFile(
                DriveClient.DB_NAME,
                "application/x-sqlite3",
                bytes,
                rootId,
                appProperties = appProperties,
            )
        }
    }

    private suspend fun snapshotDbBytes(name: String): ByteArray {
        val snapshot = File(appContext.cacheDir, "backup/$name")
        DefaktoDatabase.snapshotFile(appContext, snapshot)
        return snapshot.readBytes()
    }

    val pendingDriveDeleteCount: Flow<Int> = pendingDriveDeleteDao.observeCount()

    /**
     * Finds or creates the app-owned "Defakto" folder in My Drive root and
     * links it as the backup root, detecting an existing defakto.db inside.
     */
    suspend fun discoverDriveBackups(): List<DriveBackupCandidate> = withContext(Dispatchers.IO) {
        val drive = driveClient() ?: error("Nejste přihlášeni ke Google Disku")
        drive.discoverDriveBackups()
    }

    suspend fun linkDefaultRootFolder(folderName: String = DEFAULT_DRIVE_ROOT_FOLDER): RootSetup = withContext(Dispatchers.IO) {
        val strings = AppStrings.forLanguage(currentSettings().appLanguage)
        val taskId = DriveTaskTracker.start(strings.driveTaskCreatingFolderFmt.format(folderName))
        try {
            val drive = driveClient() ?: error("Nejste přihlášeni ke Google Disku")
            val folder = drive.findByName("root", folderName) ?: drive.createFolder(folderName, "root")
            switchRootFolder(folder.id, folder.name.ifBlank { folderName })
        } finally {
            DriveTaskTracker.finish(taskId)
        }
    }

    private suspend fun setupRootFolder(
        rootId: String,
        rootName: String,
        allowRestorePrompt: Boolean = true,
    ): RootSetup = withContext(Dispatchers.IO) {
        val drive = driveClient() ?: error("Nejste přihlášeni ke Google Disku")
        val invoices = drive.ensureFolder(DriveClient.INVOICES_FOLDER, rootId)
        val existingDb = drive.findByName(rootId, DriveClient.DB_NAME)
        // Baseline for later newer-remote detection (blank when the folder has no backup yet).
        GoogleDriveAuth.setRemoteBaseline(
            appContext,
            modifiedTime = existingDb?.modifiedTime,
            md5 = existingDb?.md5Checksum,
            restorePending = shouldSetRestorePendingOnRootSetup(allowRestorePrompt, existingDb != null),
        )
        touchSettings {
            it.copy(driveRootFolderId = rootId, driveRootFolderName = rootName, driveInvoicesFolderId = invoices.id)
        }
        RootSetup(invoices.id, existingDb?.id)
    }

    /**
     * Switches the linked backup root. If the target already contains defakto.db,
     * it only links it so the UI can show the restore/overwrite prompt before
     * touching anything. Otherwise it migrates existing invoice subfolders into
     * the new Invoices/ folder and lets the caller upload a fresh backup.
     */
    suspend fun switchRootFolder(newRootId: String, newRootName: String): RootSetup = withContext(Dispatchers.IO) {
        driveSyncMutex.withLock {
            val old = currentSettings()
            if (old.driveRootFolderId == newRootId) {
                // Re-selecting the already linked folder is a clean no-op.
                return@withLock RootSetup(
                    invoicesFolderId = old.driveInvoicesFolderId.orEmpty(),
                    existingDbFileId = null,
                    noOp = true,
                )
            }
            if (old.driveRootFolderId.isNullOrBlank()) {
                return@withLock setupRootFolder(newRootId, newRootName)
            }
            val drive = driveClient() ?: error("Nejste přihlášeni ke Google Disku")
            val existingDb = drive.findByName(newRootId, DriveClient.DB_NAME)
            val decision = planRootSwitch(old.driveRootFolderId, newRootId, existingDb?.id)
            if (!decision.migrateFolders) {
                return@withLock setupRootFolder(newRootId, newRootName)
            }
            val strings = AppStrings.forLanguage(old.appLanguage)
            val entries = entryDao.listAll()
            val hasFolders = entries.any { !it.driveSubfolderId.isNullOrBlank() }
            val taskId = if (hasFolders) DriveTaskTracker.start(strings.driveTaskMovingFolders) else null
            try {
                val newInvoices = drive.ensureFolder(DriveClient.INVOICES_FOLDER, newRootId)
                migrateDriveSubfolders(
                    entries = entries,
                    oldInvoicesId = old.driveInvoicesFolderId,
                    newInvoicesId = newInvoices.id,
                    moveItem = { fileId, oldParentId, newParentId -> drive.moveItem(fileId, oldParentId, newParentId) },
                    clearDriveIds = { entry ->
                        entryDao.upsert(
                            entry.copy(
                                driveSubfolderId = null,
                                driveSubfolderName = "",
                                drivePdfFileId = null,
                                updatedAt = System.currentTimeMillis(),
                            )
                        )
                        settingsDao.bumpRevision()
                    },
                    enqueuePdfSync = { entryId -> WorkScheduler.enqueuePdfSync(appContext, entryId) },
                )
                GoogleDriveAuth.setRemoteBaseline(
                    appContext,
                    modifiedTime = null,
                    md5 = null,
                    restorePending = false,
                )
                touchSettings {
                    it.copy(
                        driveRootFolderId = newRootId,
                        driveRootFolderName = newRootName,
                        driveInvoicesFolderId = newInvoices.id,
                    )
                }
                GoogleDriveAuth.setPendingRootCleanup(
                    appContext,
                    PendingRootCleanup(
                        oldRootId = old.driveRootFolderId.orEmpty(),
                        oldInvoicesId = old.driveInvoicesFolderId,
                        oldRootName = old.driveRootFolderName.orEmpty(),
                    ),
                )
                RootSetup(newInvoices.id, null)
            } finally {
                taskId?.let(DriveTaskTracker::finish)
            }
        }
    }

    internal suspend fun healDriveRootLocked() {
        val settings = currentSettings()
        val drive = driveClient() ?: return
        val rootName = settings.driveRootFolderName.orEmpty().ifBlank { DEFAULT_DRIVE_ROOT_FOLDER }
        val folder = drive.findByName("root", rootName) ?: drive.createFolder(rootName, "root")
        setupRootFolder(folder.id, folder.name.ifBlank { rootName }, allowRestorePrompt = false)
    }

    /** Recreates/re-links the default Drive root when it was deleted on Drive. */
    suspend fun healDriveRoot(): Unit = withContext(Dispatchers.IO) {
        driveSyncMutex.withLock { healDriveRootLocked() }
    }

    suspend fun pushDbNow(force: Boolean = false): DrivePushResult = withContext(Dispatchers.IO) {
        driveSyncMutex.withLock {
            val strings = AppStrings.forLanguage(currentSettings().appLanguage)
            val taskId = DriveTaskTracker.start(strings.driveTaskBackingUp)
            try {
                val settings = currentSettings()
                val rootId = settings.driveRootFolderId ?: error("Není vybraná složka na Google Disku")
                val drive = driveClient() ?: error("Nejste přihlášeni ke Google Disku")
                val existing = drive.findByName(rootId, DriveClient.DB_NAME)
                if (!force && existing != null) {
                    val freshEmpty = !settings.onboarded ||
                        (entryDao.count() == 0 && settings.name.isBlank())
                    if (GoogleDriveAuth.isRestorePending(appContext)) {
                        return@withLock DrivePushResult.SKIPPED_PENDING_RESTORE
                    }
                    if (freshEmpty) {
                        // Never silently overwrite a remote backup from a brand-new
                        // empty local DB without explicit user confirmation (force).
                        return@withLock DrivePushResult.SKIPPED_EMPTY_LOCAL
                    }
                }
                val snapshotRevision = currentSettings().localRevision
                val snapshotDirtyGeneration = GoogleDriveAuth.localDirtyGeneration(appContext)
                val bytes = snapshotDbBytes("defakto.db")
                val snapshotMd5 = md5Hex(bytes)
                GoogleDriveAuth.setInFlightUpload(appContext, snapshotMd5, snapshotDirtyGeneration)
                val uploaded = uploadDbBytes(drive, existing?.id, bytes, rootId, snapshotRevision)
                // Persist the SharedPrefs baseline synchronously before the Room
                // lastSyncedAt write so the DB timestamp can never run ahead.
                val revisionAfter = currentSettings().localRevision
                val generationAfter = GoogleDriveAuth.localDirtyGeneration(appContext)
                GoogleDriveAuth.markDbSynced(
                    appContext,
                    uploaded.modifiedTime,
                    uploaded.md5Checksum,
                    clearDirty = revisionAfter == snapshotRevision && generationAfter == snapshotDirtyGeneration,
                )
                settingsDao.setLastSyncedAt(System.currentTimeMillis())
                GoogleDriveAuth.clearLastDriveSyncError(appContext)
                finishPendingRootCleanupLocked()
                DrivePushResult.UPLOADED
            } finally {
                DriveTaskTracker.finish(taskId)
            }
        }
    }

    private suspend fun finishPendingRootCleanupLocked() {
        val pending = GoogleDriveAuth.pendingRootCleanup(appContext) ?: return
        val drive = driveClient() ?: return
        val result = cleanupOldRootAfterMigration(
            oldRootId = pending.oldRootId,
            oldRootName = pending.oldRootName,
            oldInvoicesId = pending.oldInvoicesId,
            findDb = { parentId, name -> drive.findByName(parentId, name) },
            deleteFile = { fileId -> drive.deleteFile(fileId) },
        )
        if (result.completed) GoogleDriveAuth.clearPendingRootCleanup(appContext)
    }

    /**
     * Cleans up the old backup location after a successful post-migration DB
     * upload: stale defakto.db, old Invoices folder, and the auto-created default
     * Defakto root only when it is empty. Always best effort.
     */
    suspend fun finishPendingRootCleanup(): Unit = withContext(Dispatchers.IO) {
        driveSyncMutex.withLock { finishPendingRootCleanupLocked() }
    }

    /**
     * Links entries restored from an older DB to invoice folders/PDFs that
     * already exist in the remote Invoices/ folder, without re-uploading them.
     */
    private suspend fun reconcileRestoredInvoiceLinksLocked(): Boolean {
        val settings = currentSettings()
        val invoicesId = settings.driveInvoicesFolderId?.takeIf { it.isNotBlank() } ?: return false
        val entries = entryDao.listAll()
        val hasMissingLinks = entries.any { e ->
            e.driveSubfolderId.isNullOrBlank() || (e.isInvoice && e.drivePdfFileId.isNullOrBlank())
        }
        if (!hasMissingLinks) return false
        val drive = driveClient() ?: return false
        val remoteFolders = drive.listChildrenOrEmpty(invoicesId, foldersOnly = true)
        val remoteFolderByName = remoteFolders.associateBy { it.name }
        val remoteFolderIds = remoteFolders.map { it.id }.toSet()
        var changed = false

        for (entry in entries) {
            val currentFolderId = entry.driveSubfolderId?.takeIf { it.isNotBlank() }
            val folderLinked = currentFolderId != null && currentFolderId in remoteFolderIds
            if (folderLinked && (!entry.isInvoice || !entry.drivePdfFileId.isNullOrBlank())) continue

            var current = entry
            val desiredName = Numbering.subfolderName(entry.issueDate, entry.displayNumber, entry.clientName)
                .let { if (entry.driveSubfolderName.isNotBlank() && entry.kind == EntryKind.JOB.name) entry.driveSubfolderName else it }
            if (!folderLinked) {
                val matched = remoteFolderByName[desiredName]
                    ?: entry.driveSubfolderName.takeIf { it.isNotBlank() }?.let { remoteFolderByName[it] }
                if (matched != null) {
                    current = current.copy(
                        driveSubfolderId = matched.id,
                        driveSubfolderName = matched.name.ifBlank { desiredName },
                    )
                }
            }
            val folderId = current.driveSubfolderId?.takeIf { it.isNotBlank() }
            if (current.isInvoice && current.drivePdfFileId.isNullOrBlank() && folderId != null) {
                val pdf = runCatchingDrive { drive.findByName(folderId, "${current.displayNumber}.pdf") }.getOrNull()
                if (pdf != null && !pdf.isFolder && entryDao.countByDrivePdfFileId(pdf.id, current.id) == 0) {
                    current = current.copy(drivePdfFileId = pdf.id)
                }
            }
            if (current != entry) {
                entryDao.upsert(current.copy(updatedAt = System.currentTimeMillis()))
                changed = true
            }
        }
        if (changed) settingsDao.bumpRevision()
        return changed
    }

    /**
     * Startup/reconnect reconciliation: link restored remote invoice files,
     * queue pending deletes, a DB backup when dirty or links changed, and PDF
     * mirrors for entries that genuinely still need one.
     */
    suspend fun reconcileDriveState(): Unit = withContext(Dispatchers.IO) {
        val settings = currentSettings()
        if (settings.driveRootFolderId.isNullOrBlank() ||
            GoogleDriveAuth.accountEmail(appContext).isNullOrBlank()
        ) return@withContext
        val linkedExisting = runCatchingDrive {
            driveSyncMutex.withLock { reconcileRestoredInvoiceLinksLocked() }
        }.onFailure {
            Log.e(DRIVE_LOG_TAG, "Reconciling restored Drive files failed: ${it.message}", it)
        }.getOrDefault(false)
        if (pendingDriveDeleteDao.getAll().isNotEmpty()) {
            WorkScheduler.enqueueDriveDelete(appContext)
        }
        if (GoogleDriveAuth.isLocalDirtySinceSync(appContext)) {
            WorkScheduler.enqueueBackup(appContext, keepExisting = true)
        } else if (linkedExisting) {
            WorkScheduler.enqueueBackup(appContext, immediate = true)
        }
        entryDao.listAll().forEach { e ->
            if (e.driveSubfolderId.isNullOrBlank() || (e.isInvoice && e.drivePdfFileId.isNullOrBlank())) {
                WorkScheduler.enqueuePdfSync(appContext, e.id)
            }
        }
    }

    /** Re-queues retryable Drive work after a manual "Retry now" in Drive settings. */
    suspend fun enqueueDriveRetry() = withContext(Dispatchers.IO) {
        val settings = currentSettings()
        if (settings.driveRootFolderId.isNullOrBlank()) return@withContext
        if (pendingDriveDeleteDao.getAll().isNotEmpty()) {
            WorkScheduler.enqueueDriveDelete(appContext)
        }
        entryDao.listAll().forEach { e ->
            if (e.driveSubfolderId.isNullOrBlank() || (e.isInvoice && e.drivePdfFileId.isNullOrBlank())) {
                WorkScheduler.enqueuePdfSync(appContext, e.id)
            }
        }
        WorkScheduler.enqueueBackup(appContext, immediate = true)
    }

    internal suspend fun prepareBackupSnapshotLocked(): PreparedBackup? {
        flushPendingDriveDeletesLocked()
        val db = DefaktoDatabase.get(appContext)
        val settings = db.settingsDao().get() ?: return null
        val rootId = settings.driveRootFolderId ?: return null
        if (GoogleDriveAuth.isRestorePending(appContext)) return null
        val drive = driveClient() ?: return null
        val snapshotRevision = db.settingsDao().get()?.localRevision ?: settings.localRevision
        val dirtyGeneration = GoogleDriveAuth.localDirtyGeneration(appContext)
        val bytes = snapshotDbBytes("defakto.db")
        return PreparedBackup(
            db = db,
            settings = settings,
            rootId = rootId,
            drive = drive,
            snapshotRevision = snapshotRevision,
            dirtyGeneration = dirtyGeneration,
            bytes = bytes,
            md5 = md5Hex(bytes),
        )
    }

    suspend fun prepareBackupSnapshot(): PreparedBackup? = withContext(Dispatchers.IO) {
        driveSyncMutex.withLock { prepareBackupSnapshotLocked() }
    }

    /**
     * Uploads a prepared snapshot and durably records the baseline. Must be
     * called while holding [driveSyncMutex] (e.g. from BackupWorker via
     * [withDriveSyncLock]).
     */
    internal suspend fun uploadBackupLocked(prepared: PreparedBackup): DriveFile {
        val existing = prepared.drive.findByName(prepared.rootId, DriveClient.DB_NAME)
        GoogleDriveAuth.setInFlightUpload(appContext, prepared.md5, prepared.dirtyGeneration)
        val uploaded = uploadDbBytes(
            drive = prepared.drive,
            existingFileId = existing?.id,
            bytes = prepared.bytes,
            rootId = prepared.rootId,
            snapshotRevision = prepared.snapshotRevision,
        )
        // Persist the SharedPrefs baseline synchronously before the Room
        // lastSyncedAt write so the DB timestamp can never run ahead.
        val revisionAfter = prepared.db.settingsDao().get()?.localRevision ?: prepared.snapshotRevision
        val generationAfter = GoogleDriveAuth.localDirtyGeneration(appContext)
        GoogleDriveAuth.markDbSynced(
            appContext,
            uploaded.modifiedTime,
            uploaded.md5Checksum,
            clearDirty = revisionAfter == prepared.snapshotRevision && generationAfter == prepared.dirtyGeneration,
        )
        prepared.db.settingsDao().setLastSyncedAt(System.currentTimeMillis())
        GoogleDriveAuth.clearLastDriveSyncError(appContext)
        finishPendingRootCleanupLocked()
        return uploaded
    }

    /** Restores defakto.db from Drive. Caller must restart the process afterwards. */
    suspend fun restoreDbFromDrive(): Unit = withContext(Dispatchers.IO) {
        driveSyncMutex.withLock { restoreDbFromDriveLocked() }
    }

    private suspend fun restoreDbFromDriveLocked() {
        GoogleDriveAuth.clearInFlightUpload(appContext)
        val strings = AppStrings.forLanguage(currentSettings().appLanguage)
        val taskId = DriveTaskTracker.start(strings.driveTaskRestoringDatabase)
        try {
            WorkScheduler.cancelAllDriveWork(appContext)
            val settings = currentSettings()
            val rootId = settings.driveRootFolderId ?: error("Není vybraná složka na Google Disku")
            val drive = driveClient() ?: error("Nejste přihlášeni ke Google Disku")
            val remote = drive.findByName(rootId, DriveClient.DB_NAME) ?: error("Na Google Disku nebyla nalezena záloha.")
            val bytes = drive.downloadBytes(remote.id)
            require(bytes.isNotEmpty()) { "Stažená záloha je prázdná." }
            val localFile = DefaktoDatabase.dbFile(appContext)
            if (localFile.exists()) {
                val safety = File(appContext.filesDir, "defakto_before_restore_${System.currentTimeMillis()}.db")
                safety.parentFile?.mkdirs()
                runCatching { DefaktoDatabase.snapshotFile(appContext, safety) }
                    .onFailure { android.util.Log.e("DefaktoDrive", "Pre-restore safety snapshot failed", it) }
            }
            DefaktoDatabase.close()
            localFile.parentFile?.mkdirs()
            val tmp = File(localFile.parentFile, "defakto_restore.tmp")
            tmp.writeBytes(bytes)
            if (!tmp.renameTo(localFile)) {
                tmp.delete()
                throw IOException("Could not replace local database during restore")
            }
            GoogleDriveAuth.markDbSynced(
                appContext,
                remote.modifiedTime,
                remote.md5Checksum,
                clearDirty = true,
            )
            GoogleDriveAuth.clearLastDriveSyncError(appContext)
            // Re-enqueue Drive work that the restored DB may still need.
            val db = DefaktoDatabase.get(appContext)
            // Keep the folder the user just selected, even when the backup predates it.
            if (!settings.driveRootFolderId.isNullOrBlank()) {
                val restoredSettings = db.settingsDao().get() ?: AppSettings()
                db.settingsDao().upsert(
                    restoredSettings.copy(
                        driveRootFolderId = settings.driveRootFolderId,
                        driveRootFolderName = settings.driveRootFolderName,
                        driveInvoicesFolderId = settings.driveInvoicesFolderId ?: restoredSettings.driveInvoicesFolderId,
                        updatedAt = System.currentTimeMillis(),
                    )
                )
                db.settingsDao().bumpRevision()
            }
            // A restored snapshot is not a pending local change. Clear any stale
            // dirty flag from before the restore so status settles to Synced once
            // the restored DB/links are reconciled.
            GoogleDriveAuth.setLocalDirtySinceSync(appContext, false)
            if (db.pendingDriveDeleteDao().getAll().isNotEmpty()) {
                WorkScheduler.enqueueDriveDelete(appContext)
            }
            WorkScheduler.enqueueBackup(appContext, immediate = true)
        } finally {
            DriveTaskTracker.finish(taskId)
        }
    }

    /**
     * Checks the remote defakto.db against the last synced baseline and content
     * MD5/provenance. A newer remote is only a conflict when local is dirty and
     * the remote bytes differ from the local snapshot. Network/API failures are
     * surfaced to the caller instead of being swallowed into IDLE.
     */
    suspend fun syncFromDriveIfNewer(): DrivePullOutcome = withContext(Dispatchers.IO) {
        driveSyncMutex.withLock {
            val settings = currentSettings()
            val rootId = settings.driveRootFolderId ?: return@withLock DrivePullOutcome.IDLE
            val drive = driveClient() ?: return@withLock DrivePullOutcome.IDLE
            val lastSynced = GoogleDriveAuth.lastSyncedRemoteModifiedTime(appContext)
            val dirty = GoogleDriveAuth.isLocalDirtySinceSync(appContext)
            val restorePending = GoogleDriveAuth.isRestorePending(appContext)
            reconcileRemoteSync(
                lastSynced = lastSynced,
                localDirty = dirty,
                restorePending = restorePending,
                localDeviceId = GoogleDriveAuth.deviceId(appContext),
                fetchRemote = { drive.findByName(rootId, DriveClient.DB_NAME) },
                readSnapshotRevision = { currentSettings().localRevision },
                snapshotLocalMd5 = { md5Hex(snapshotDbBytes("local_check.db")) },
                readCurrentRevision = { currentSettings().localRevision },
                persistBaseline = { modifiedTime, md5, clearDirty ->
                    GoogleDriveAuth.markDbSynced(appContext, modifiedTime, md5, clearDirty)
                },
                setRestorePending = { GoogleDriveAuth.setRestorePending(appContext, it) },
                pullRemote = { restoreDbFromDriveLocked() },
                inFlightUploadMd5 = GoogleDriveAuth.inFlightUploadMd5(appContext),
                inFlightUploadGeneration = GoogleDriveAuth.inFlightUploadGeneration(appContext),
                currentDirtyGeneration = GoogleDriveAuth.localDirtyGeneration(appContext),
                enqueueBackup = { WorkScheduler.enqueueBackup(appContext, immediate = true) },
            )
        }
    }

    fun exportDbCopy(): File {
        val dest = File(appContext.cacheDir, "export/defakto.db")
        dest.parentFile?.mkdirs()
        return DefaktoDatabase.snapshotFile(appContext, dest)
    }

    private fun scheduleImmediateDriveDeleteFlush() {
        immediateDriveDeleteScope.launch {
            runCatching { flushPendingDriveDeletes() }
                .onFailure { if (!isCancellationFailure(it)) Log.e(DRIVE_LOG_TAG, "Immediate Drive delete flush failed: ${it.message}", it) }
        }
    }

    /**
     * Processes queued Drive deletions under a process-wide mutex (PDF first,
     * then subfolder; non-empty folders returning 403 are archived as
     * "[Deleted] name"). Returns true when no row needs an immediate retry.
     */
    suspend fun flushPendingDriveDeletes(): Boolean = flushPendingDriveDeletesOutcome().done

    internal suspend fun flushPendingDriveDeletesOutcome(): DriveDeleteFlushOutcome = withContext(Dispatchers.IO) {
        val outcome = driveSyncMutex.withLock { flushPendingDriveDeletesLockedWithOutcome() }
        if (outcome.done) GoogleDriveAuth.clearLastDriveSyncError(appContext)
        outcome
    }

    private suspend fun flushPendingDriveDeletesLocked(): Boolean =
        flushPendingDriveDeletesLockedWithOutcome().done

    private suspend fun flushPendingDriveDeletesLockedWithOutcome(): DriveDeleteFlushOutcome {
        val rows = pendingDriveDeleteDao.getAll()
        if (rows.isEmpty()) return DriveDeleteFlushOutcome(done = true)
        val drive = driveClient() ?: return DriveDeleteFlushOutcome(
            done = pendingDeleteFlushWithoutDriveResult(
                rows = rows,
                accountEmail = GoogleDriveAuth.accountEmail(appContext),
            ),
        )
        val strings = AppStrings.forLanguage(currentSettings().appLanguage)
        val invoicesId = currentSettings().driveInvoicesFolderId?.takeIf { it.isNotBlank() }
        val taskId = DriveTaskTracker.start(strings.driveTaskCleaningDeleted)
        try {
            var allDone = true
            var lastError: Throwable? = null
            for (row in rows) {
                val step = try {
                    advancePendingDelete(
                        row = row,
                        delete = { fileId -> drive.deleteFile(fileId) },
                        listChildren = { folderId -> drive.listChildren(folderId) },
                        checkpoint = { updated -> pendingDriveDeleteDao.update(updated) },
                        archivedNameExists = { name ->
                            invoicesId != null && drive.findByName(invoicesId, name) != null
                        },
                        renameFolder = { folderId, archivedName ->
                            renameArchivedFolder(drive, folderId, archivedName)
                        },
                    )
                } catch (e: xyz.mp3martin.defakto.data.remote.DriveReauthRequiredException) {
                    throw e
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Throwable) {
                    if (isCancellationFailure(e)) throw e
                    android.util.Log.e("DefaktoDrive", "Pending drive delete failed for row ${row.id}", e)
                    lastError = e
                    allDone = false
                    continue
                }
                if (step.retry) {
                    allDone = false
                    if (step.row != null && step.row != row) pendingDriveDeleteDao.update(step.row)
                } else if (step.row == null) {
                    pendingDriveDeleteDao.deleteById(row.id)
                } else {
                    pendingDriveDeleteDao.update(step.row)
                }
            }
            return DriveDeleteFlushOutcome(done = allDone, lastError = lastError)
        } finally {
            DriveTaskTracker.finish(taskId)
        }
    }

    /** Renames a non-empty folder before archiving; 404 means it is already gone. */
    private suspend fun renameArchivedFolder(drive: DriveClient, folderId: String, archivedName: String): Boolean {
        return try {
            drive.renameFile(folderId, archivedName)
            true
        } catch (e: DriveApiException) {
            if (e.httpCode == 404) {
                true
            } else {
                android.util.Log.e("DefaktoDrive", "Archiving folder $folderId failed: ${e.message}", e)
                false
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Throwable) {
            if (isCancellationFailure(e)) throw e
            android.util.Log.e("DefaktoDrive", "Archiving folder $folderId failed", e)
            false
        }
    }

    /** Clears queued Drive deletions on sign-out so IDs never cross accounts. */
    suspend fun clearPendingDriveDeletes() = withContext(Dispatchers.IO) {
        driveSyncMutex.withLock { pendingDriveDeleteDao.clearAll() }
    }

    /**
     * Syncs one entry to Drive: ensures its subfolder inside Invoices/ and,
     * for invoices, (re)generates + uploads/overwrites `<displayNumber>.pdf`.
     * Adopts existing unowned subfolders/PDFs instead of creating duplicates,
     * and recovers from stale folder/PDF IDs deleted in Drive (HTTP 404).
     * Runs on PdfSyncWorker as a background mirror; local PDF rendering never
     * depends on it. Returns the entry with Drive ids persisted, or the
     * original entry when Drive is not configured (app works fully offline).
     */
    suspend fun syncEntryToDrive(entry: Entry, items: List<InvoiceItem>, healAttempted: Boolean = false): Entry = withContext(Dispatchers.IO) {
        try {
            driveSyncMutex.withLock {
                flushPendingDriveDeletesLocked()
                ensureNoPendingDriveDeletes(pendingDriveDeleteDao.getAll(), entry.driveSubfolderName)
                val latest = entryDao.getById(entry.id) ?: return@withLock entry
                val freshItems = itemDao.listForEntry(entry.id)
                val originalSubfolderId = latest.driveSubfolderId
                val originalPdfFileId = latest.drivePdfFileId
                val settings = currentSettings()
                val invoicesId = settings.driveInvoicesFolderId ?: return@withLock latest
                val drive = driveClient() ?: return@withLock latest
                var current = latest
                val desiredName = Numbering.subfolderName(latest.issueDate, latest.displayNumber, latest.clientName)
                    .let { if (latest.driveSubfolderName.isNotBlank() && latest.kind == EntryKind.JOB.name) latest.driveSubfolderName else it }
                val findFolder: suspend (String, String) -> DriveFile? = { parentId, name -> drive.findByName(parentId, name) }
                val isFolderBound: suspend (String, String) -> Boolean = { folderId, excludeId ->
                    entryDao.countByDriveSubfolderId(folderId, excludeId) > 0
                }
                val createFolder: suspend (String, String) -> DriveFile = { name, parentId -> drive.createFolder(name, parentId) }
                val planFolder: suspend (Entry) -> Entry = { target ->
                    planDriveSubfolder(
                        entry = target,
                        desiredName = desiredName,
                        invoicesFolderId = invoicesId,
                        findFolder = findFolder,
                        isFolderBound = isFolderBound,
                        createFolder = createFolder,
                    )
                }
                current = prepareDriveSubfolder(
                    entry = current,
                    desiredName = desiredName,
                    invoicesFolderId = invoicesId,
                    findFolder = findFolder,
                    isFolderBound = isFolderBound,
                    createFolder = createFolder,
                    renameFolder = { folderId, name -> drive.renameFile(folderId, name) },
                )
                if (current.isInvoice) {
                    val pdfName = "${current.displayNumber}.pdf"
                    val pdfEntry = current
                    val pdfBytes = InvoicePdfRenderer.render(InvoicePdfData(settings, pdfEntry, freshItems))
                    current = syncDrivePdf(
                        entry = pdfEntry,
                        pdfName = pdfName,
                        pdfBytes = pdfBytes,
                        findFile = { parentId, name -> drive.findByName(parentId, name) },
                        isPdfBound = { fileId, excludeId -> entryDao.countByDrivePdfFileId(fileId, excludeId) > 0 },
                        updateFile = { fileId, bytes -> drive.updateFileContent(fileId, "application/pdf", bytes, pdfName) },
                        uploadFile = { folderId, bytes -> drive.uploadFile(pdfName, "application/pdf", bytes, folderId).id },
                        recreateFolder = {
                            planFolder(pdfEntry.copy(driveSubfolderId = null, driveSubfolderName = "", drivePdfFileId = null))
                        },
                    )
                }
                // If the row was deleted while network calls were in flight, do not
                // resurrect it; queue a Drive delete for whatever was uploaded.
                if (entryDao.getById(entry.id) == null) {
                    val pdfFileId = current.drivePdfFileId?.takeIf { it.isNotBlank() }
                    val subfolderId = current.driveSubfolderId?.takeIf { it.isNotBlank() }
                    if (pdfFileId != null || subfolderId != null) {
                        pendingDriveDeleteDao.insert(
                            PendingDriveDelete(
                                drivePdfFileId = pdfFileId,
                                driveSubfolderId = subfolderId,
                                folderName = current.driveSubfolderName,
                            )
                        )
                        scheduleImmediateDriveDeleteFlush()
                    }
                    WorkScheduler.enqueueDriveDelete(appContext)
                    return@withLock current
                }
                val idsChanged = current.driveSubfolderId != originalSubfolderId || current.drivePdfFileId != originalPdfFileId
                if (idsChanged) settingsDao.bumpRevision()
                entryDao.upsert(current.copy(updatedAt = System.currentTimeMillis()))
                if (idsChanged && currentSettings().driveRootFolderId != null) {
                    WorkScheduler.enqueueBackup(appContext)
                }
                GoogleDriveAuth.clearLastDriveSyncError(appContext)
                current
            }
        } catch (e: DriveApiException) {
            if (!healAttempted && e.httpCode == 404) {
                healDriveRoot()
                return@withContext syncEntryToDrive(entry, items, true)
            }
            throw e
        }
    }

    suspend fun listSubfolderFiles(entry: Entry): List<xyz.mp3martin.defakto.data.remote.DriveFile> {
        val drive = driveClient() ?: return emptyList()
        val folderId = entry.driveSubfolderId ?: return emptyList()
        return drive.listChildrenOrEmpty(folderId)
    }

    suspend fun uploadToSubfolder(entry: Entry, fileName: String, mimeType: String, bytes: ByteArray) {
        val drive = driveClient() ?: error(xyz.mp3martin.defakto.domain.AppStrings.forLanguage(currentSettings().appLanguage).msgNotSignedInDrive)
        val folderId = entry.driveSubfolderId ?: error(xyz.mp3martin.defakto.domain.AppStrings.forLanguage(currentSettings().appLanguage).msgNoDriveFolder)
        drive.uploadFile(fileName.ifBlank { "soubor" }, mimeType.ifBlank { "application/octet-stream" }, bytes, folderId)
    }

    /**
     * Local-first PDF bytes: always renders locally from the entry (with its
     * supplier snapshot), so View/Share/Download are instant and identical
     * online and offline. Drive holds only a background mirror copy.
     */
    suspend fun downloadPdfBytes(entry: Entry): ByteArray {
        val settings = currentSettings()
        val items = itemsOf(entry.id)
        return InvoicePdfRenderer.render(InvoicePdfData(settings, entry, items))
    }

    /**
     * Deletes the local entry immediately and queues a PDF-first Drive delete
     * (pending_drive_deletes) so offline deletions sync automatically later.
     */
    suspend fun smartDelete(entry: Entry) = withContext(Dispatchers.IO) {
        driveSyncMutex.withLock {
            val latest = entryDao.getById(entry.id)
            val pending = pendingDriveDeleteFromEntrySnapshot(entry, latest)
            val queued = pending != null
            db.withTransaction {
                if (pending != null) pendingDriveDeleteDao.insert(pending)
                entryDao.deleteById(entry.id)
            }
            if (queued) scheduleImmediateDriveDeleteFlush()
            settingsDao.bumpRevision()
            WorkScheduler.cancelPdfSync(appContext, entry.id)
            if (queued) WorkScheduler.enqueueDriveDelete(appContext)
            onLocalDataChanged()
            Unit
        }
    }
}
