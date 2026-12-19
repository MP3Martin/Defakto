package xyz.mp3martin.defakto.work

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.ExistingWorkPolicy
import androidx.work.ForegroundInfo
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.OutOfQuotaPolicy
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import androidx.work.workDataOf
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import xyz.mp3martin.defakto.MainActivity
import xyz.mp3martin.defakto.R
import xyz.mp3martin.defakto.data.DefaktoRepository
import xyz.mp3martin.defakto.data.DriveTaskTracker
import xyz.mp3martin.defakto.data.isCancellationFailure
import xyz.mp3martin.defakto.data.isTransientNetworkFailure
import xyz.mp3martin.defakto.data.persistableWorkerDriveError
import xyz.mp3martin.defakto.data.db.DefaktoDatabase
import xyz.mp3martin.defakto.data.db.TaxYearStatus
import xyz.mp3martin.defakto.data.remote.DRIVE_LOG_TAG
import xyz.mp3martin.defakto.data.remote.DriveApiException
import xyz.mp3martin.defakto.data.remote.DriveClient
import xyz.mp3martin.defakto.data.remote.GoogleDriveAuth
import xyz.mp3martin.defakto.domain.AppStrings
import xyz.mp3martin.defakto.domain.HealthInsurer
import xyz.mp3martin.defakto.domain.TaxMode
import xyz.mp3martin.defakto.domain.TaxRules
import java.io.File
import java.time.LocalDate
import java.time.LocalDateTime
import java.util.concurrent.TimeUnit

object NotificationChannels {
    const val REMINDERS = "reminders"
    const val SYNC = "sync"

    fun ensure(context: Context) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val nm = context.getSystemService(NotificationManager::class.java)
            nm.createNotificationChannel(
                NotificationChannel(REMINDERS, "Podání přehledů", NotificationManager.IMPORTANCE_HIGH).apply {
                    description = "Denní připomínky na podání přehledů OSVČ po 15. březnu"
                }
            )
            nm.createNotificationChannel(
                NotificationChannel(SYNC, "Záloha na Disk", NotificationManager.IMPORTANCE_LOW)
            )
        }
    }
}

object WorkScheduler {
    fun scheduleDailyReminder(
        context: Context,
        startMonth: Int = 3,
        startDay: Int = 15,
        enabled: Boolean = true,
    ) {
        val workManager = WorkManager.getInstance(context)
        if (!enabled) {
            workManager.cancelUniqueWork("daily_filing_reminder")
            return
        }
        val now = LocalDateTime.now()
        val thisYearStart = LocalDateTime.of(now.year, startMonth.coerceIn(1, 12), startDay.coerceIn(1, 28), 9, 0)
        val delayMs = if (now.isBefore(thisYearStart)) {
            java.time.Duration.between(now, thisYearStart).toMillis()
        } else {
            TimeUnit.HOURS.toMillis(1)
        }
        val request = PeriodicWorkRequestBuilder<ReminderWorker>(24, TimeUnit.HOURS)
            .setInitialDelay(delayMs, TimeUnit.MILLISECONDS)
            .build()
        workManager.enqueueUniquePeriodicWork(
            "daily_filing_reminder", ExistingPeriodicWorkPolicy.UPDATE, request
        )
    }

    fun enqueueBackup(
        context: Context,
        immediate: Boolean = false,
        keepExisting: Boolean = false,
    ) {
        val constraints = Constraints.Builder()
            .setRequiredNetworkType(NetworkType.CONNECTED)
            .build()
        val builder = OneTimeWorkRequestBuilder<BackupWorker>()
            .setConstraints(constraints)
        if (!immediate) builder.setInitialDelay(3, TimeUnit.SECONDS)
        val request = builder.build()
        val policy = if (keepExisting) ExistingWorkPolicy.KEEP else ExistingWorkPolicy.REPLACE
        WorkManager.getInstance(context).enqueueUniqueWork(
            "db_backup", policy, request
        )
    }

    /** Queues the background Drive mirror (subfolder + PDF) for one entry; runs only when online. */
    fun enqueuePdfSync(context: Context, entryId: String) {
        val constraints = Constraints.Builder()
            .setRequiredNetworkType(NetworkType.CONNECTED)
            .build()
        val request = OneTimeWorkRequestBuilder<PdfSyncWorker>()
            .setInputData(workDataOf(PdfSyncWorker.KEY_ENTRY_ID to entryId))
            .setConstraints(constraints)
            .addTag("pdf_mirror")
            .build()
        WorkManager.getInstance(context).enqueueUniqueWork(
            "pdf_mirror_$entryId", ExistingWorkPolicy.REPLACE, request
        )
    }

    fun cancelPdfSync(context: Context, entryId: String) {
        WorkManager.getInstance(context).cancelUniqueWork("pdf_mirror_$entryId")
    }

    /** Cancels every Drive work queue (backup, delete queue, all PDF mirrors) on sign-out. */
    fun cancelAllDriveWork(context: Context) {
        val workManager = WorkManager.getInstance(context)
        workManager.cancelUniqueWork("db_backup")
        workManager.cancelUniqueWork("drive_delete_queue")
        workManager.cancelAllWorkByTag("pdf_mirror")
    }

    /** Queues retryable PDF-first Drive deletions for locally deleted entries. */
    fun enqueueDriveDelete(context: Context) {
        val constraints = Constraints.Builder()
            .setRequiredNetworkType(NetworkType.CONNECTED)
            .build()
        val request = OneTimeWorkRequestBuilder<DriveDeleteWorker>()
            .setConstraints(constraints)
            .setExpedited(OutOfQuotaPolicy.RUN_AS_NON_EXPEDITED_WORK_REQUEST)
            .build()
        WorkManager.getInstance(context).enqueueUniqueWork(
            "drive_delete_queue", ExistingWorkPolicy.REPLACE, request
        )
    }
}

/** Persists only short localized error text; transient failures stay silent for early retries. */
private fun recordWorkerDriveError(
    ctx: Context,
    strings: AppStrings,
    t: Throwable,
    fallback: String,
    runAttemptCount: Int,
) {
    val message = persistableWorkerDriveError(t, strings.lang, fallback, runAttemptCount) ?: return
    GoogleDriveAuth.setLastDriveSyncError(ctx, message, transient = isTransientNetworkFailure(t))
}

/** Uploads a consistent snapshot of defakto.db to the selected Drive root folder. */
class BackupWorker(appContext: Context, params: WorkerParameters) : CoroutineWorker(appContext, params) {
    override suspend fun doWork(): Result = withContext(Dispatchers.IO) {
        val ctx = applicationContext
        val repo = DefaktoRepository(ctx)
        val strings = AppStrings.forLanguage(repo.currentSettings().appLanguage)
        val taskId = DriveTaskTracker.start(strings.driveTaskBackingUp)
        try {
            repo.withDriveSyncLock {
                val prepared = repo.prepareBackupSnapshotLocked() ?: return@withDriveSyncLock Result.success()
                try {
                    repo.uploadBackupLocked(prepared)
                    Result.success()
                } catch (e: Throwable) {
                    if (isCancellationFailure(e)) throw e
                    if (e is DriveApiException && e.httpCode == 404) {
                        try {
                            repo.healDriveRootLocked()
                        } catch (healError: Throwable) {
                            if (isCancellationFailure(healError)) throw healError
                            android.util.Log.e(DRIVE_LOG_TAG, "Healing Drive root after 404 failed", healError)
                        }
                        val healed = repo.prepareBackupSnapshotLocked()
                        if (healed != null) {
                            try {
                                repo.uploadBackupLocked(healed)
                                return@withDriveSyncLock Result.success()
                            } catch (e2: Throwable) {
                                if (isCancellationFailure(e2)) throw e2
                                recordWorkerDriveError(ctx, strings, e2, strings.syncMsgError, runAttemptCount)
                                return@withDriveSyncLock Result.retry()
                            }
                        }
                    }
                    recordWorkerDriveError(ctx, strings, e, strings.syncMsgError, runAttemptCount)
                    Result.retry()
                }
            }
        } finally {
            DriveTaskTracker.finish(taskId)
        }
    }
}

/** Processes the persisted PDF-first Drive delete queue; retries until empty. */
class DriveDeleteWorker(appContext: Context, params: WorkerParameters) : CoroutineWorker(appContext, params) {
    override suspend fun getForegroundInfo(): ForegroundInfo {
        val ctx = applicationContext
        NotificationChannels.ensure(ctx)
        val strings = AppStrings.forLanguage(DefaktoRepository(ctx).currentSettings().appLanguage)
        val notification = NotificationCompat.Builder(ctx, NotificationChannels.SYNC)
            .setSmallIcon(R.mipmap.ic_launcher)
            .setContentTitle("Defakto")
            .setContentText(strings.driveTaskCleaningDeleted)
            .setOngoing(true)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .build()
        return ForegroundInfo(DRIVE_DELETE_NOTIFICATION_ID, notification)
    }

    override suspend fun doWork(): Result = withContext(Dispatchers.IO) {
        val ctx = applicationContext
        val repo = DefaktoRepository(ctx)
        val strings = AppStrings.forLanguage(repo.currentSettings().appLanguage)
        val taskId = DriveTaskTracker.start(strings.driveTaskCleaningDeleted)
        try {
            try {
                val outcome = repo.flushPendingDriveDeletesOutcome()
                if (outcome.done) {
                    GoogleDriveAuth.clearLastDriveSyncError(ctx)
                    Result.success()
                } else {
                    val error = outcome.lastError
                    if (error != null) {
                        recordWorkerDriveError(ctx, strings, error, strings.syncMsgError, runAttemptCount)
                    } else if (runAttemptCount >= 3) {
                        GoogleDriveAuth.setLastDriveSyncError(ctx, strings.syncMsgError)
                    }
                    Result.retry()
                }
            } catch (e: Throwable) {
                if (isCancellationFailure(e)) throw e
                recordWorkerDriveError(ctx, strings, e, strings.syncMsgError, runAttemptCount)
                Result.retry()
            }
        } finally {
            DriveTaskTracker.finish(taskId)
        }
    }

    private companion object {
        const val DRIVE_DELETE_NOTIFICATION_ID = 9101
    }
}

/**
 * Background mirror of one entry to Drive: ensures its Invoices/ subfolder and
 * uploads/updates the locally rendered PDF. Local View/Share/Download never
 * wait for this; it only keeps the Drive copy in step, retrying when back online.
 */
class PdfSyncWorker(appContext: Context, params: WorkerParameters) : CoroutineWorker(appContext, params) {
    companion object {
        const val KEY_ENTRY_ID = "entry_id"
    }

    override suspend fun doWork(): Result = withContext(Dispatchers.IO) {
        val ctx = applicationContext
        val entryId = inputData.getString(KEY_ENTRY_ID) ?: return@withContext Result.success()
        try {
            val repo = DefaktoRepository(ctx)
            val entry = repo.entryById(entryId) ?: return@withContext Result.success()
            val strings = AppStrings.forLanguage(repo.currentSettings().appLanguage)
            val taskId = DriveTaskTracker.start(strings.driveTaskSyncingEntryFmt.format(entry.displayNumber))
            try {
                repo.syncEntryToDrive(entry, repo.itemsOf(entryId))
                GoogleDriveAuth.clearLastDriveSyncError(ctx)
                Result.success()
            } finally {
                DriveTaskTracker.finish(taskId)
            }
        } catch (e: Throwable) {
            if (isCancellationFailure(e)) throw e
            val strings = AppStrings.forLanguage(DefaktoRepository(ctx).currentSettings().appLanguage)
            recordWorkerDriveError(ctx, strings, e, strings.syncMsgError, runAttemptCount)
            Result.retry()
        }
    }
}

/** Applicable filing categories for a year, in checklist order. */
internal fun applicableFilingCategories(
    isOsvc: Boolean,
    isSecondaryActivity: Boolean,
    isVatPayer: Boolean,
    dpfoRequired: Boolean,
): List<String> = buildList {
    if (dpfoRequired) add("DPFO")
    if (isOsvc) {
        add("ČSSZ")
        add("VZP")
    }
    if (isVatPayer) add("DPH")
}

/** Applicable categories that are still not marked submitted (reminders stop per category). */
internal fun pendingFilingCategories(
    status: TaxYearStatus,
    applicable: List<String>,
): List<String> = applicable.filter { code ->
    when (code) {
        "DPFO" -> !status.dpfoSubmitted
        "ČSSZ" -> !status.csszSubmitted
        "VZP" -> !status.vzpSubmitted
        "DPH" -> !status.dphSubmitted
        else -> false
    }
}

/**
 * Shared filing-reminder check used by the daily background worker AND on app
 * resume, so the reminder still appears even if the OS delayed the background slot.
 */
object FilingReminders {

    private data class FilingStatus(
        val year: Int,
        val vzpSubmitted: Boolean, val csszSubmitted: Boolean, val dpfoSubmitted: Boolean,
        val dphSubmitted: Boolean,
        val vzpPaid: Boolean, val csszPaid: Boolean, val dpfoPaid: Boolean, val dphPaid: Boolean,
        val dpfoRequiredOverride: Boolean?,
        val activeMonths: Int, val paidVzpAdvancesCzk: Long, val paidCsszAdvancesCzk: Long,
        val actualExpensesCzk: Long,
    ) {
        fun asStatus(): TaxYearStatus = TaxYearStatus(
            year = year,
            vzpSubmitted = vzpSubmitted,
            csszSubmitted = csszSubmitted,
            dpfoSubmitted = dpfoSubmitted,
            dphSubmitted = dphSubmitted,
            vzpPaid = vzpPaid,
            csszPaid = csszPaid,
            dpfoPaid = dpfoPaid,
            dphPaid = dphPaid,
            dpfoRequiredOverride = dpfoRequiredOverride,
            activeMonths = activeMonths,
            paidVzpAdvancesCzk = paidVzpAdvancesCzk,
            paidCsszAdvancesCzk = paidCsszAdvancesCzk,
            actualExpensesCzk = actualExpensesCzk,
        )
    }

    /** Checks all prior years and fires notifications for incomplete filings. Returns how many years were notified. */
    suspend fun checkAndNotify(context: Context): Int = withContext(Dispatchers.IO) {
        runCatching {
            NotificationChannels.ensure(context)
            val db = DefaktoDatabase.get(context)
            val settings = db.settingsDao().get() ?: return@runCatching 0
            // Auto-create status rows for years with invoices so reminders never
            // silently skip a tax year the user has not opened in Settings.
            DefaktoRepository(context).ensureTaxStatusesForEntryYears()
            if (!settings.remindersEnabled) return@runCatching 0
            val mode = effectiveMode(settings)
            val today = LocalDate.now()
            val statuses = readStatuses(db)
            val strings = xyz.mp3martin.defakto.domain.AppStrings.forLanguage(settings.appLanguage)
            val healthInsurer = HealthInsurer.fromCode(settings.healthInsurerCode)
            var notified = 0
            for (st in statuses) {
                val dueStart = LocalDate.of(st.year + 1, settings.reminderStartMonth.coerceIn(1, 12), settings.reminderStartDay.coerceIn(1, 28))
                if (today.isBefore(dueStart) || st.year >= today.year) continue
                val rulesRow = db.taxDao().getRules(st.year)
                val rules = rulesRow?.let {
                    TaxRules(st.year, it.dpfoRevenueThresholdCzk, it.csszSideActivityProfitLimitCzk, it.vatTurnoverLimitCzk, it.basicTaxpayerCreditCzk, it.flatRate60CapCzk, it.vatTurnoverMandatoryLimitCzk)
                } ?: TaxRules.forYear(st.year)
                val tax = xyz.mp3martin.defakto.domain.TaxCalculator.calculate(
                    xyz.mp3martin.defakto.domain.TaxInput(
                        paidRevenueHalere = sumPaidCash(db, st.year),
                        issuedHalere = sumIssuedByDuzp(db, st.year),
                        flatRatePercent = settings.flatRatePercent,
                        mode = mode,
                        actualExpensesCzk = st.actualExpensesCzk,
                        isSecondaryActivity = settings.isSecondaryActivity,
                        activeMonths = st.activeMonths,
                        paidVzpAdvancesCzk = st.paidVzpAdvancesCzk,
                        paidCsszAdvancesCzk = st.paidCsszAdvancesCzk,
                        rules = rules,
                    )
                )
                val dpfoRequired = st.dpfoRequiredOverride ?: tax.dpfoRequired
                val applicable = applicableFilingCategories(
                    isOsvc = settings.isOsvc,
                    isSecondaryActivity = settings.isSecondaryActivity,
                    isVatPayer = settings.isVatPayer,
                    dpfoRequired = dpfoRequired,
                )
                val pendingCodes = pendingFilingCategories(st.asStatus(), applicable)
                if (pendingCodes.isEmpty()) continue
                val pending = mutableListOf<String>()
                if ("DPFO" in pendingCodes) {
                    filingDetail("DPFO", tax.dpfoEstimateCzk, submitted = false, paid = st.dpfoPaid, settings.appLanguage)?.let { pending.add(it) }
                }
                if ("ČSSZ" in pendingCodes) {
                    filingDetail("ČSSZ", tax.csszEstimateCzk, submitted = false, paid = st.csszPaid, settings.appLanguage)?.let { pending.add(it) }
                }
                if ("VZP" in pendingCodes) {
                    filingDetail(healthInsurer.shortName, tax.vzpEstimateCzk, submitted = false, paid = st.vzpPaid, settings.appLanguage)?.let { pending.add(it) }
                }
                if ("DPH" in pendingCodes) pending.add(strings.filingDphNotSubmitted)
                if (pending.isEmpty()) continue
                notify(context, st.year, pending, settings.appLanguage)
                notified++
            }
            notified
        }.getOrDefault(0)
    }

    fun effectiveMode(settings: xyz.mp3martin.defakto.data.db.AppSettings): TaxMode =
        if (!settings.isOsvc) TaxMode.OVERVIEW
        else runCatching { TaxMode.valueOf(settings.taxMode) }
            .getOrDefault(TaxMode.FLAT_RATE)

    /** Null when the item is fully done; otherwise a human one-liner for the notification/banner. */
    fun filingDetail(name: String, estimateCzk: Long, submitted: Boolean, paid: Boolean, lang: String = "cs"): String? {
        val fmt = xyz.mp3martin.defakto.domain.CzFormat.czkLong(estimateCzk)
        val s = xyz.mp3martin.defakto.domain.AppStrings.forLanguage(lang)
        return when {
            !submitted -> s.filingDetailNotSubmittedFmt.format(name, fmt)
            estimateCzk > 0 && !paid -> s.filingDetailUnpaidFmt.format(name, fmt)
            else -> null
        }
    }

    private fun readStatuses(db: DefaktoDatabase): List<FilingStatus> =
        db.openHelper.readableDatabase
            .query("SELECT year, vzpSubmitted, csszSubmitted, dpfoSubmitted, dpfoRequiredOverride, vzpPaid, csszPaid, dpfoPaid, activeMonths, paidVzpAdvancesCzk, paidCsszAdvancesCzk, actualExpensesCzk, dphSubmitted, dphPaid FROM tax_year_status")
            .use { c ->
                val list = mutableListOf<FilingStatus>()
                while (c.moveToNext()) {
                    list.add(
                        FilingStatus(
                            year = c.getInt(0),
                            vzpSubmitted = c.getInt(1) == 1,
                            csszSubmitted = c.getInt(2) == 1,
                            dpfoSubmitted = c.getInt(3) == 1,
                            dpfoRequiredOverride = if (c.isNull(4)) null else c.getInt(4) == 1,
                            vzpPaid = c.getInt(5) == 1,
                            csszPaid = c.getInt(6) == 1,
                            dpfoPaid = c.getInt(7) == 1,
                            activeMonths = c.getInt(8),
                            paidVzpAdvancesCzk = c.getLong(9),
                            paidCsszAdvancesCzk = c.getLong(10),
                            actualExpensesCzk = c.getLong(11),
                            dphSubmitted = c.getInt(12) == 1,
                            dphPaid = c.getInt(13) == 1,
                        )
                    )
                }
                list
            }

    private fun sumPaidCash(db: DefaktoDatabase, year: Int): Long =
        db.openHelper.readableDatabase.query(
            "SELECT COALESCE(SUM(CASE WHEN baseAmountHalere != 0 THEN baseAmountHalere ELSE totalHalere END),0) FROM entries WHERE kind='INVOICE' AND COALESCE(paidDate, issueDate) >= ? AND COALESCE(paidDate, issueDate) < ? AND isPaid = 1",
            arrayOf("$year-01-01", "${year + 1}-01-01"),
        ).use { c -> if (c.moveToFirst()) c.getLong(0) else 0L }

    private fun sumIssuedByDuzp(db: DefaktoDatabase, year: Int): Long =
        db.openHelper.readableDatabase.query(
            "SELECT COALESCE(SUM(CASE WHEN baseAmountHalere != 0 THEN baseAmountHalere ELSE totalHalere END),0) FROM entries WHERE kind='INVOICE' AND COALESCE(duzpDate, issueDate) >= ? AND COALESCE(duzpDate, issueDate) < ?",
            arrayOf("$year-01-01", "${year + 1}-01-01"),
        ).use { c -> if (c.moveToFirst()) c.getLong(0) else 0L }

    private fun notify(context: Context, year: Int, pending: List<String>, lang: String = "cs") {
        val intent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
            putExtra("open_tab", "tax")
            putExtra("tax_year", year)
        }
        val pendingIntent = PendingIntent.getActivity(
            context, year, intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        val strings = xyz.mp3martin.defakto.domain.AppStrings.forLanguage(lang)
        val body = strings.notifBodyFmt.format(pending.joinToString(", "))
        val notification = NotificationCompat.Builder(context, NotificationChannels.REMINDERS)
            .setSmallIcon(R.mipmap.ic_launcher)
            .setContentTitle(strings.notifTitleFmt.format(year, pending.size))
            .setContentText(body)
            .setStyle(NotificationCompat.BigTextStyle().bigText(body))
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setContentIntent(pendingIntent)
            .setAutoCancel(true)
            .build()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            androidx.core.content.ContextCompat.checkSelfPermission(context, android.Manifest.permission.POST_NOTIFICATIONS) != android.content.pm.PackageManager.PERMISSION_GRANTED
        ) {
            return
        }
        if (!NotificationManagerCompat.from(context).areNotificationsEnabled()) return
        try {
            NotificationManagerCompat.from(context).notify(1000 + year, notification)
        } catch (e: Exception) {
            android.util.Log.e("DefaktoNotif", "Could not show filing reminder notification: ${e.message}", e)
        }
    }
}

/** Daily background check after 15 March. */
class ReminderWorker(appContext: Context, params: WorkerParameters) : CoroutineWorker(appContext, params) {
    override suspend fun doWork(): Result =
        if (FilingReminders.checkAndNotify(applicationContext) >= 0) Result.success() else Result.retry()
}
