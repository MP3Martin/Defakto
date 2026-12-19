package xyz.mp3martin.defakto.ui

import android.app.Activity
import android.app.Application
import android.content.Context
import android.content.Intent
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.net.NetworkRequest
import androidx.work.WorkInfo
import androidx.work.WorkManager
import android.net.Uri
import android.provider.OpenableColumns
import android.provider.Settings
import android.util.Log
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import xyz.mp3martin.defakto.data.DEFAULT_DRIVE_ROOT_FOLDER
import xyz.mp3martin.defakto.data.DefaktoRepository
import xyz.mp3martin.defakto.data.DrivePullOutcome
import xyz.mp3martin.defakto.data.DrivePushResult
import xyz.mp3martin.defakto.data.DriveTaskTracker
import xyz.mp3martin.defakto.data.driveSyncCheckClearsStaleError
import xyz.mp3martin.defakto.data.driveSyncCheckErrorToPersist
import xyz.mp3martin.defakto.data.driveSyncErrorForDisplay
import xyz.mp3martin.defakto.data.isCancellationFailure
import xyz.mp3martin.defakto.data.isTransientNetworkFailure
import xyz.mp3martin.defakto.data.runCatchingDrive
import xyz.mp3martin.defakto.data.db.AppSettings
import xyz.mp3martin.defakto.data.db.Client
import xyz.mp3martin.defakto.data.db.Entry
import xyz.mp3martin.defakto.data.db.InvoiceItem
import xyz.mp3martin.defakto.data.db.TaxYearStatus
import xyz.mp3martin.defakto.data.remote.AresClient
import xyz.mp3martin.defakto.data.remote.AresResult
import xyz.mp3martin.defakto.data.remote.DRIVE_LOG_TAG
import xyz.mp3martin.defakto.data.remote.DriveApiException
import xyz.mp3martin.defakto.data.remote.DriveBackupCandidate
import xyz.mp3martin.defakto.data.remote.DriveFile
import xyz.mp3martin.defakto.data.remote.GoogleDriveAuth
import xyz.mp3martin.defakto.domain.TaxCalculator
import xyz.mp3martin.defakto.domain.TaxInput
import xyz.mp3martin.defakto.domain.TaxResult
import xyz.mp3martin.defakto.domain.CzFormat
import androidx.core.app.NotificationManagerCompat
import com.azhon.appupdate.listener.OnDownloadListenerAdapter
import com.azhon.appupdate.manager.DownloadManager
import xyz.mp3martin.defakto.BuildConfig
import xyz.mp3martin.defakto.R
import xyz.mp3martin.defakto.data.update.GitHubReleaseClient
import xyz.mp3martin.defakto.data.update.LatestRelease
import xyz.mp3martin.defakto.data.update.UpdatePreferences
import xyz.mp3martin.defakto.data.update.isNewerVersion
import xyz.mp3martin.defakto.work.WorkScheduler
import java.io.File
import java.time.LocalDate

enum class SyncState { DISCONNECTED, OFFLINE, PENDING, SYNCING, ERROR, SYNCED }

data class UiState(
    /** True once the stored settings row has been loaded from Room. */
    val isSettingsLoaded: Boolean = false,
)

data class UpdateUiState(
    val release: LatestRelease? = null,
    val dialogVisible: Boolean = false,
    val checking: Boolean = false,
    val downloading: Boolean = false,
    val progress: Float = 0f,
    val error: String? = null,
)

/** Last Drive folder-browse failure shown inline in the folder picker. */
data class DriveBrowseError(
    val message: String,
    val driveApiDisabled: Boolean,
)

/** One filing (VZP / ČSSZ / DPFO) with its estimate preformatted for display. */
data class FilingItemUiState(
    val estimateCzk: Long,
    val estimateFormatted: String,
    val submitted: Boolean,
    val paid: Boolean,
)

/**
 * Everything the Daně screen renders, precomputed in the ViewModel on a
 * background dispatcher (sums, ratios, formatted strings, filing items),
 * so the composable body does zero tax math or currency formatting.
 */
data class TaxUiState(
    val year: Int,
    val status: TaxYearStatus,
    val effectiveMode: xyz.mp3martin.defakto.domain.TaxMode,
    val isOsvc: Boolean,
    val isSecondaryActivity: Boolean,
    val flatPercent: Int,
    val paidRevenueFormatted: String,
    val issuedFormatted: String,
    val unpaidFormatted: String,
    val expensesFormatted: String,
    val taxBaseFormatted: String,
    val assessmentBaseFormatted: String,
    val dpfoCalculatedFormatted: String,
    val dpfoEstimateFormatted: String,
    val vzpCalculatedFormatted: String,
    val vzpEstimateFormatted: String,
    val csszCalculatedFormatted: String,
    val csszEstimateFormatted: String,
    val flatCapFormatted: String,
    val flatRateCapped: Boolean,
    val dpfoFraction: Float,
    val dpfoLimitFormatted: String,
    val csszFraction: Float,
    val csszLimitFormatted: String,
    val vatFraction: Float,
    val vatLimitFormatted: String,
    val vatMandatoryFraction: Float,
    val vatMandatoryLimitFormatted: String,
    val vatFirstThresholdLimitFormatted: String = "",
    val vatMandatoryThresholdLimitFormatted: String = "",
    val limitsDpfoThresholdFormatted: String,
    val limitsCsszLimitFormatted: String,
    val limitsCsszFullLimitFormatted: String = "",
    val limitsCsszDecrementFormatted: String = "",
    val isFallbackRules: Boolean = false,
    val rulesSourceYear: Int = 0,
    val fallbackLabel: String? = null,
    val vzpFiling: FilingItemUiState,
    val csszFiling: FilingItemUiState,
    val dpfoFiling: FilingItemUiState,
    val dphFiling: FilingItemUiState,
    val hasAnyEstimate: Boolean,
    val dpfoRequiredEffective: Boolean,
    val dpfoOverrideSet: Boolean,
    val dpfoAutoRequired: Boolean,
    val isVatPayer: Boolean,
    val vzpApplicable: Boolean,
    val csszApplicable: Boolean,
    val dphApplicable: Boolean,
)

class AppViewModel(application: Application) : AndroidViewModel(application) {

    val repo = DefaktoRepository(application.applicationContext)
    private val ares = AresClient()

    val settings: StateFlow<AppSettings?> = repo.settings
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)
    val clients: StateFlow<List<Client>> = repo.clients
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())
    val entries: StateFlow<List<Entry>> = repo.entries
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())
    val taxStatuses: StateFlow<List<TaxYearStatus>> = repo.taxStatuses
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())
    val taxRulesList: StateFlow<List<xyz.mp3martin.defakto.data.db.TaxRuleRow>> = repo.taxRules
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    private val _message = MutableStateFlow<String?>(null)
    val message: StateFlow<String?> = _message.asStateFlow()

    /** Strings in the currently selected UI language (for snackbar messages). */
    private val strings: xyz.mp3martin.defakto.domain.AppStrings
        get() = xyz.mp3martin.defakto.domain.AppStrings.forLanguage(settings.value?.appLanguage)

    private val _syncState = MutableStateFlow(SyncState.DISCONNECTED)
    val syncState: StateFlow<SyncState> = _syncState.asStateFlow()

    private val _manualBackupInProgress = MutableStateFlow(false)
    private val _networkAvailable = MutableStateFlow(false)

    /** Live text for the multi-step Drive operation currently running, if any. */
    val driveCurrentTask: StateFlow<String?> = DriveTaskTracker.task

    val lastDriveSyncError: StateFlow<String> = GoogleDriveAuth.observeLastDriveSyncError(getApplication())
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), GoogleDriveAuth.lastDriveSyncError(getApplication()))

    private val _selectedYear = MutableStateFlow(LocalDate.now().year)
    val selectedYear: StateFlow<Int> = _selectedYear.asStateFlow()

    private val _aresResult = MutableStateFlow<AresResult?>(null)
    val aresResult: StateFlow<AresResult?> = _aresResult.asStateFlow()
    private val _aresLoading = MutableStateFlow(false)
    val aresLoading: StateFlow<Boolean> = _aresLoading.asStateFlow()

    private val _subfolderFiles = MutableStateFlow<List<DriveFile>>(emptyList())
    val subfolderFiles: StateFlow<List<DriveFile>> = _subfolderFiles.asStateFlow()
    private val _subfolderLoading = MutableStateFlow(false)
    val subfolderLoading: StateFlow<Boolean> = _subfolderLoading.asStateFlow()

    private val _driveBrowse = MutableStateFlow<List<DriveFile>>(emptyList())
    val driveBrowse: StateFlow<List<DriveFile>> = _driveBrowse.asStateFlow()
    private val _driveBrowseLoading = MutableStateFlow(false)
    val driveBrowseLoading: StateFlow<Boolean> = _driveBrowseLoading.asStateFlow()
    private val _driveBrowseError = MutableStateFlow<DriveBrowseError?>(null)
    val driveBrowseError: StateFlow<DriveBrowseError?> = _driveBrowseError.asStateFlow()
    private val _drivePath = MutableStateFlow<List<Pair<String?, String>>>(emptyList())
    val drivePath: StateFlow<List<Pair<String?, String>>> = _drivePath.asStateFlow()

    private val _pendingRestore = MutableStateFlow(false)
    val pendingRestore: StateFlow<Boolean> = _pendingRestore.asStateFlow()

    private val _driveBackupCandidates = MutableStateFlow<List<DriveBackupCandidate>>(emptyList())
    val driveBackupCandidates: StateFlow<List<DriveBackupCandidate>> = _driveBackupCandidates.asStateFlow()
    private val _driveBackupChoiceVisible = MutableStateFlow(false)
    val driveBackupChoiceVisible: StateFlow<Boolean> = _driveBackupChoiceVisible.asStateFlow()
    private val _driveBackupChoiceBusy = MutableStateFlow(false)
    val driveBackupChoiceBusy: StateFlow<Boolean> = _driveBackupChoiceBusy.asStateFlow()

    private val _requestRestart = MutableStateFlow(false)
    val requestRestart: StateFlow<Boolean> = _requestRestart.asStateFlow()

    private val _uiState = MutableStateFlow(UiState())
    val uiState: StateFlow<UiState> = _uiState.asStateFlow()

    private val releaseClient = GitHubReleaseClient()
    private val _updateState = MutableStateFlow(UpdateUiState())
    val updateState: StateFlow<UpdateUiState> = _updateState.asStateFlow()
    private val _autoCheckUpdates = MutableStateFlow(UpdatePreferences.isAutoCheckEnabled(application))
    val autoCheckUpdates: StateFlow<Boolean> = _autoCheckUpdates.asStateFlow()
    private val updateCheckLock = Any()
    private var updateCheckJob: Job? = null
    private var updateDownloadManager: DownloadManager? = null

    private val _notificationsEnabled = MutableStateFlow(false)
    /** Android system notification state, refreshed on resume (never read in composables). */
    val notificationsEnabled: StateFlow<Boolean> = _notificationsEnabled.asStateFlow()

    fun refreshSystemStates() {
        val ctx = getApplication<Application>()
        syncPendingRestoreFromPrefs()
        // Reading the getter also evicts expired transient errors and notifies observers.
        GoogleDriveAuth.lastDriveSyncError(ctx)
        viewModelScope.launch(Dispatchers.IO) {
            _notificationsEnabled.value = NotificationManagerCompat.from(ctx).areNotificationsEnabled()
        }
    }

    private fun syncPendingRestoreFromPrefs() {
        _pendingRestore.value = GoogleDriveAuth.isRestorePending(getApplication())
    }

    private fun driveFailureMessage(t: Throwable, fallback: String): String =
        driveSyncErrorForDisplay(t, strings.lang, fallback)

    private fun persistDriveFailure(t: Throwable, fallback: String): String {
        val message = driveFailureMessage(t, fallback)
        GoogleDriveAuth.setLastDriveSyncError(
            getApplication(),
            message,
            transient = isTransientNetworkFailure(t),
        )
        return message
    }

    private val _notificationPromptDenied = MutableStateFlow(false)
    /** True when the system notification permission was just denied in this process. */
    val notificationPromptDenied: StateFlow<Boolean> = _notificationPromptDenied.asStateFlow()

    fun onNotificationPermissionResult(granted: Boolean) {
        _notificationPromptDenied.value = !granted
        refreshSystemStates()
    }

    private data class SyncInputs(
        val settings: AppSettings?,
        val network: Boolean,
        val work: List<WorkInfo>,
        val manual: Boolean,
    )

    private val networkCallback = object : ConnectivityManager.NetworkCallback() {
        override fun onAvailable(network: Network) { onNetworkPossiblyChanged() }
        override fun onLost(network: Network) { updateNetworkAvailability() }
        override fun onCapabilitiesChanged(network: Network, networkCapabilities: NetworkCapabilities) { onNetworkPossiblyChanged() }
    }

    private fun onNetworkPossiblyChanged() {
        val wasAvailable = _networkAvailable.value
        updateNetworkAvailability()
        if (!wasAvailable && _networkAvailable.value) {
            viewModelScope.launch {
                checkDriveSyncNow(force = true)?.join()
                repo.reconcileDriveState()
                syncPendingRestoreFromPrefs()
            }
        }
    }

    private fun updateNetworkAvailability() {
        val cm = getApplication<Application>().getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
        val caps = cm.activeNetwork?.let { cm.getNetworkCapabilities(it) }
        _networkAvailable.value = caps != null &&
            caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) &&
            caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED)
    }

    private fun computeSyncState(
        s: AppSettings?,
        network: Boolean,
        work: List<WorkInfo>,
        manual: Boolean,
        error: String,
        dirty: Boolean,
        pendingCount: Int,
    ): SyncState {
        if (s == null || s.driveRootFolderId.isNullOrBlank() || GoogleDriveAuth.accountEmail(getApplication()).isNullOrBlank()) {
            return SyncState.DISCONNECTED
        }
        if (!network) return SyncState.OFFLINE
        if (manual || work.any { it.state == WorkInfo.State.RUNNING }) return SyncState.SYNCING
        if (error.isNotBlank()) return SyncState.ERROR
        if (dirty || pendingCount > 0 || work.any { it.state == WorkInfo.State.ENQUEUED || it.state == WorkInfo.State.BLOCKED }) {
            return SyncState.PENDING
        }
        return SyncState.SYNCED
    }

    init {
        // Survive restarts: an unresolved initial-setup restore decision
        // (restore_pending pref) must show its prompt again after relaunch.
        _pendingRestore.value = GoogleDriveAuth.isRestorePending(getApplication())
        val cm = getApplication<Application>().getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
        updateNetworkAvailability()
        runCatching { cm.registerDefaultNetworkCallback(networkCallback) }.getOrNull()
        viewModelScope.launch {
            repo.settings.first { it != null }
            _uiState.value = UiState(isSettingsLoaded = true)
        }
        viewModelScope.launch {
            repo.ensureSeeded()
            val s = repo.currentSettings()
            WorkScheduler.scheduleDailyReminder(
                getApplication(),
                s.reminderStartMonth,
                s.reminderStartDay,
                s.remindersEnabled,
            )
            repo.ensureTaxStatusesForEntryYears()
            refreshSystemStates()
            checkDriveSyncNow(force = true)?.join()
            repo.reconcileDriveState()
            syncPendingRestoreFromPrefs()
        }
        viewModelScope.launch {
            val workInfoFlow = combine(
                WorkManager.getInstance(getApplication()).getWorkInfosForUniqueWorkFlow("db_backup"),
                WorkManager.getInstance(getApplication()).getWorkInfosForUniqueWorkFlow("drive_delete_queue"),
                WorkManager.getInstance(getApplication()).getWorkInfosByTagFlow("pdf_mirror"),
            ) { a, b, c -> a + b + c }
            val baseFlow = combine(settings, _networkAvailable, workInfoFlow, _manualBackupInProgress) { s, net, work, manual ->
                SyncInputs(s, net, work, manual)
            }
            val prefFlow = combine(
                GoogleDriveAuth.observeLastDriveSyncError(getApplication()),
                GoogleDriveAuth.observeLocalDirtySinceSync(getApplication()),
                repo.pendingDriveDeleteCount,
            ) { err, dirty, pending -> Triple(err, dirty, pending) }
            combine(baseFlow, prefFlow) { base, pref ->
                computeSyncState(base.settings, base.network, base.work, base.manual, pref.first, pref.second, pref.third)
            }.collect { _syncState.value = it }
        }
        if (_autoCheckUpdates.value) {
            checkForUpdates(manual = false)
        }
    }

    override fun onCleared() {
        super.onCleared()
        runCatching {
            val cm = getApplication<Application>().getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
            cm.unregisterNetworkCallback(networkCallback)
        }.getOrNull()
    }

    fun consumeMessage() { _message.value = null }
    fun consumeRestart() { _requestRestart.value = false }
    fun setSelectedYear(year: Int) { _selectedYear.value = year }
    fun setPendingRestore(v: Boolean) {
        _pendingRestore.value = v
        if (!v) GoogleDriveAuth.setRestorePending(getApplication(), false)
    }

    fun showMessage(text: String) { _message.value = text }

    // ---------- self-update ----------
    fun setAutoCheckUpdates(enabled: Boolean) {
        UpdatePreferences.setAutoCheckEnabled(getApplication(), enabled)
        _autoCheckUpdates.value = enabled
    }

    fun checkForUpdates(manual: Boolean = false): Job? {
        if (_updateState.value.downloading) {
            if (manual) _updateState.update { it.copy(dialogVisible = true, error = null) }
            return null
        }
        synchronized(updateCheckLock) {
            updateCheckJob?.takeIf { it.isActive }?.let { return it }
            val job = viewModelScope.launch {
                _updateState.update { it.copy(checking = true, error = null) }
                try {
                    val release = releaseClient.fetchLatestRelease()
                    if (release != null && isNewerVersion(release.version, BuildConfig.VERSION_NAME)) {
                        _updateState.update {
                            it.copy(
                                release = release,
                                dialogVisible = true,
                                checking = false,
                                downloading = false,
                                progress = 0f,
                                error = null,
                            )
                        }
                    } else {
                        _updateState.update { it.copy(checking = false) }
                        if (manual) showMessage(strings.msgNoUpdateAvailable)
                    }
                } catch (e: Throwable) {
                    if (isCancellationFailure(e)) throw e
                    Log.e("DefaktoUpdate", "Update check failed: ${e.message}", e)
                    _updateState.update { it.copy(checking = false) }
                    if (manual) {
                        showMessage(strings.msgUpdateCheckFailedFmt.format(e.message ?: e.javaClass.simpleName))
                    }
                }
            }
            updateCheckJob = job
            return job
        }
    }

    fun dismissUpdateDialog() {
        _updateState.update { it.copy(dialogVisible = false) }
    }

    fun startUpdateDownload(activity: Activity) {
        val release = _updateState.value.release ?: return
        if (_updateState.value.downloading) return
        if (!activity.packageManager.canRequestPackageInstalls()) {
            showMessage(strings.msgUpdateInstallPermission)
            runCatching {
                activity.startActivity(
                    Intent(
                        Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                        Uri.parse("package:${activity.packageName}"),
                    )
                )
            }
            return
        }
        try {
            runCatching { updateDownloadManager?.release() }
            val listener = object : OnDownloadListenerAdapter() {
                override fun start() {
                    _updateState.update { it.copy(downloading = true, progress = 0f, error = null) }
                }

                override fun downloading(max: Int, progress: Int) {
                    val fraction = if (max > 0) (progress.toFloat() / max.toFloat()).coerceIn(0f, 1f) else 0f
                    _updateState.update { it.copy(downloading = true, progress = fraction) }
                }

                override fun done(apk: File) {
                    updateDownloadManager = null
                    _updateState.update {
                        it.copy(downloading = false, progress = 1f, dialogVisible = false, error = null)
                    }
                }

                override fun cancel() {
                    _updateState.update { it.copy(downloading = false) }
                }

                override fun error(e: Throwable) {
                    val message = e.message?.takeIf { it.isNotBlank() } ?: e.javaClass.simpleName
                    _updateState.update { it.copy(downloading = false, error = message) }
                    showMessage(strings.updateDownloadFailedFmt.format(message))
                }
            }
            val manager = DownloadManager.Builder(activity)
                .apkUrl(release.downloadUrl)
                .apkName(release.assetName)
                .apkVersionName(release.tag)
                .apkDescription(release.changelog)
                .smallIcon(R.drawable.ic_launcher_monochrome)
                .showNotification(true)
                .jumpInstallPage(true)
                .showBgdToast(false)
                .forcedUpgrade(false)
                .onDownloadListener(listener)
                .build()
            updateDownloadManager = manager
            _updateState.update { it.copy(downloading = true, progress = 0f, error = null) }
            manager.download()
        } catch (e: Throwable) {
            val message = e.message?.takeIf { it.isNotBlank() } ?: e.javaClass.simpleName
            _updateState.update { it.copy(downloading = false, error = message) }
            showMessage(strings.updateDownloadFailedFmt.format(message))
        }
    }

    // ---------- settings / onboarding ----------
    fun saveSettings(settings: AppSettings, onDone: (() -> Unit)? = null) {
        viewModelScope.launch {
            runCatching {
                repo.saveSettings(settings)
                WorkScheduler.scheduleDailyReminder(
                    getApplication(),
                    settings.reminderStartMonth,
                    settings.reminderStartDay,
                    settings.remindersEnabled,
                )
            }.onSuccess { onDone?.invoke() }
                .onFailure { _message.value = strings.msgSaveFailed.format(it.message) }
        }
    }

    fun updateSettings(block: (AppSettings) -> Unit) = updateSettings(false, block)

    /** Hide the notification-permission recovery card for 7 days. */
    fun snoozeNotificationPrompt() {
        viewModelScope.launch {
            val cur = repo.currentSettings()
            repo.saveSettings(
                cur.copy(notifPromptSnoozedUntil = System.currentTimeMillis() + 7L * 24 * 60 * 60 * 1000),
                enqueueBackup = false,
            )
        }
    }

    /** Never show the notification-permission recovery card again. */
    fun dismissNotificationPromptForever() {
        viewModelScope.launch {
            val cur = repo.currentSettings()
            repo.saveSettings(cur.copy(notifPromptDismissedForever = true), enqueueBackup = false)
        }
    }

    fun updateSettings(enqueueBackup: Boolean = false, block: (AppSettings) -> Unit) {
        viewModelScope.launch {
            runCatching {
                val cur = repo.currentSettings()
                val updated = cur.copy().also(block)
                repo.saveSettings(updated, enqueueBackup = enqueueBackup)
            }.onFailure { _message.value = strings.msgSaveFailed.format(it.message) }
        }
    }

    // ---------- ARES & clients ----------
    fun lookupAres(ico: String) {
        viewModelScope.launch {
            _aresLoading.value = true
            // Clear first so repeating a lookup for the same IČO re-emits the
            // result and screens re-apply it (StateFlow would otherwise
            // conflate an equal-valued result and skip the effect).
            _aresResult.value = null
            ares.lookup(ico, strings.lang)
                .onSuccess {
                    _aresResult.value = it
                    // Cache into clients table so it works offline afterwards.
                    runCatching {
                        val existing = repo.clientDao.getByIco(it.ico)
                        repo.saveClient(
                            (existing ?: Client()).copy(
                                name = it.name, ico = it.ico, dic = it.dic,
                                street = it.street, city = it.city, zip = it.zip,
                            )
                        )
                    }.onFailure { e -> Log.e("DefaktoAres", "Caching ARES client failed: ${e.message}", e) }
                }
                .onFailure { _message.value = it.message ?: strings.msgAresNotFound; _aresResult.value = null }
            _aresLoading.value = false
        }
    }

    fun clearAresResult() { _aresResult.value = null }

    fun saveClient(client: Client, onDone: (() -> Unit)? = null) {
        viewModelScope.launch {
            runCatching { repo.saveClient(client) }
                .onSuccess { _message.value = strings.msgContactSaved; onDone?.invoke() }
                .onFailure { _message.value = strings.msgSaveFailed.format(it.message) }
        }
    }

    fun deleteClient(client: Client) {
        viewModelScope.launch {
            runCatching { repo.deleteClient(client.id) }
                .onSuccess { _message.value = strings.msgContactDeleted }
                .onFailure { _message.value = strings.msgDeleteFailed.format(it.message) }
        }
    }

    // ---------- entries ----------
    fun saveEntry(entry: Entry, items: List<InvoiceItem>, onDone: (Entry) -> Unit, onFailure: (() -> Unit)? = null) {
        viewModelScope.launch {
            // Local save first (with supplier snapshot); the repository queues
            // the DB backup and the background Drive PDF mirror, so saving
            // never waits for the network.
            runCatching { repo.saveEntry(entry, items) }
                .onSuccess { onDone(it) }
                .onFailure {
                    _message.value = strings.msgSaveFailed.format(it.message)
                    onFailure?.invoke()
                }
        }
    }

    fun markPaid(entry: Entry, paid: Boolean) {
        viewModelScope.launch {
            runCatching { repo.markPaid(entry.id, paid) }
                .onFailure { _message.value = strings.msgChangeFailed.format(it.message) }
        }
    }

    private val inFlightEntries = mutableSetOf<String>()

    fun promoteJob(job: Entry) {
        if (!inFlightEntries.add(job.id)) return
        viewModelScope.launch {
            try {
                runCatching { repo.promoteJobToInvoice(job) }
                    .onSuccess { _message.value = strings.msgJobPromoted.format(it.displayNumber) }
                    .onFailure { _message.value = strings.msgPromoteFailed.format(it.message) }
            } finally {
                inFlightEntries.remove(job.id)
            }
        }
    }

    fun deleteEntry(entry: Entry, onDone: (() -> Unit)? = null) {
        if (!inFlightEntries.add(entry.id)) return
        viewModelScope.launch {
            try {
                runCatching { repo.smartDelete(entry) }
                    .onSuccess { _message.value = strings.msgEntryDeleted; onDone?.invoke() }
                    .onFailure { _message.value = strings.msgDeleteFailed.format(it.message) }
            } finally {
                inFlightEntries.remove(entry.id)
            }
        }
    }

    fun loadSubfolderFiles(entry: Entry) {
        viewModelScope.launch { fetchSubfolderFiles(entry) }
    }

    /** Fetches the current Drive subfolder contents and updates the sheet's file list. */
    suspend fun fetchSubfolderFiles(entry: Entry): List<xyz.mp3martin.defakto.data.remote.DriveFile> {
        _subfolderLoading.value = true
        val result = runCatching { withContext(Dispatchers.IO) { repo.listSubfolderFiles(entry) } }
        result.onSuccess { _subfolderFiles.value = it }
        result.onFailure { _message.value = it.message ?: strings.msgBrowseFailed }
        _subfolderLoading.value = false
        return result.getOrElse { emptyList() }
    }

    fun uploadFileToEntry(entry: Entry, uri: Uri) {
        viewModelScope.launch {
            runCatching {
                val ctx = getApplication<Application>()
                val resolver = ctx.contentResolver
                var name = "soubor"
                resolver.query(uri, null, null, null)?.use { c ->
                    val idx = c.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                    if (idx >= 0 && c.moveToFirst()) c.getString(idx)?.let { name = it }
                }
                val mime = resolver.getType(uri) ?: "application/octet-stream"
                val bytes = withContext(Dispatchers.IO) {
                    resolver.openInputStream(uri)?.use { it.readBytes() }
                        ?: error(if (strings.lang == "en") "Could not load the file" else "Soubor se nepodařilo načíst")
                }
                withContext(Dispatchers.IO) { repo.uploadToSubfolder(entry, name, mime, bytes) }
                name
            }.onSuccess {
                _message.value = strings.msgFileUploaded.format(it)
                loadSubfolderFiles(entry)
            }.onFailure { _message.value = strings.msgUploadFailed.format(it.message) }
        }
    }

    /** Renders the PDF locally into cacheDir and returns the file for viewing/sharing. */
    suspend fun materializePdf(entry: Entry): File = withContext(Dispatchers.IO) {
        val bytes = repo.downloadPdfBytes(entry)
        val dir = File(getApplication<Application>().cacheDir, "pdfs").apply { mkdirs() }
        val file = File(dir, "${entry.displayNumber}.pdf")
        file.writeBytes(bytes)
        file
    }

    suspend fun itemsOf(entryId: String): List<InvoiceItem> = repo.itemsOf(entryId)
    suspend fun entryById(id: String): Entry? = repo.entryById(id)
    suspend fun nextInvoicePreview(year: Int): String {
        val s = repo.currentSettings()
        val seq = repo.nextInvoiceSequence(year)
        return xyz.mp3martin.defakto.domain.Numbering.formatInvoiceNumber(s.invoiceNumberFormat, year, seq)
    }
    suspend fun nextInvoiceSequence(year: Int): Int = repo.nextInvoiceSequence(year)
    suspend fun nextJobPreview(): String =
        xyz.mp3martin.defakto.domain.Numbering.formatJobNumber(repo.nextJobSequence())

    // ---------- tax ----------
    /** Effective mode: non-OSVČ users always get the plain overview. */
    fun effectiveTaxMode(s: AppSettings = settings.value ?: AppSettings()): xyz.mp3martin.defakto.domain.TaxMode =
        effectiveTaxModeFor(s)

    fun taxForYear(year: Int): TaxResult = computeTaxForYear(
        year = year,
        entriesList = entries.value,
        s = settings.value ?: AppSettings(),
        statusesList = taxStatuses.value,
        rulesList = taxRulesList.value,
    )

    /** Precomputed Daně screen state for the selected year, calculated off the main thread. */
    val taxUiState: StateFlow<TaxUiState> = combine(entries, settings, taxStatuses, taxRulesList, selectedYear) { entriesList, s, statusesList, rulesList, year ->
        withContext(Dispatchers.Default) {
            buildTaxUiStateForYear(year, entriesList, s ?: AppSettings(), statusesList, rulesList)
        }
    }.stateIn(
        viewModelScope,
        SharingStarted.WhileSubscribed(5_000),
        buildTaxUiStateForYear(LocalDate.now().year, emptyList(), AppSettings(), emptyList(), emptyList()),
    )

    private var lastReminderCheckAt = 0L

    private var lastDriveSyncCheckAt = 0L
    private val driveSyncCheckLock = Any()
    private var driveSyncCheckJob: Job? = null

    /**
     * Auto-pull check for a newer remote defakto.db: forced once on cold
     * launch, otherwise throttled to at most once every 30 seconds on resume.
     * Single-flight: overlapping init/network/resume calls share the active Job.
     */
    fun checkDriveSyncNow(force: Boolean = false): Job? {
        val now = System.currentTimeMillis()
        synchronized(driveSyncCheckLock) {
            driveSyncCheckJob?.takeIf { it.isActive }?.let { return it }
            if (!force && now - lastDriveSyncCheckAt < 30_000L) return null
            lastDriveSyncCheckAt = now
            val job = viewModelScope.launch {
                val ctx = getApplication<Application>()
                try {
                    val outcome = repo.syncFromDriveIfNewer()
                    when (outcome) {
                        DrivePullOutcome.PULLED -> {
                            _pendingRestore.value = false
                            _message.value = strings.msgSyncedFromDrive
                            _requestRestart.value = true
                        }
                        DrivePullOutcome.CONFLICT -> {
                            _pendingRestore.value = true
                            _message.value = strings.msgDriveNewerConflict
                        }
                        else -> Unit
                    }
                    if (driveSyncCheckClearsStaleError(outcome)) {
                        GoogleDriveAuth.clearLastDriveSyncError(ctx)
                    }
                } catch (e: Throwable) {
                    if (isCancellationFailure(e)) throw e
                    Log.e(DRIVE_LOG_TAG, "Drive sync check failed: ${e.message}", e)
                    val error = driveSyncCheckErrorToPersist(e, strings.lang, strings.syncErrorTitle)
                    if (error != null) {
                        GoogleDriveAuth.setLastDriveSyncError(ctx, error, transient = false)
                    }
                } finally {
                    syncPendingRestoreFromPrefs()
                }
            }
            driveSyncCheckJob = job
            return job
        }
    }

    /** Resume-time reminder check (in addition to the daily background worker). Throttled to 30 minutes. */
    fun checkFilingRemindersNow() {
        val now = System.currentTimeMillis()
        if (now - lastReminderCheckAt < 30 * 60 * 1000L) return
        lastReminderCheckAt = now
        viewModelScope.launch {
            runCatching { xyz.mp3martin.defakto.work.FilingReminders.checkAndNotify(getApplication()) }
                .onFailure { Log.e("DefaktoNotif", "Filing reminder check failed: ${it.message}", it) }
        }
    }

    fun saveTaxStatus(status: TaxYearStatus) {
        viewModelScope.launch {
            runCatching { repo.saveTaxStatus(status) }
                .onFailure { _message.value = strings.msgSaveFailed.format(it.message) }
        }
    }

    /** Ensures a TaxYearStatus row exists when the selected year has invoices. */
    fun ensureTaxStatusForYear(year: Int) {
        viewModelScope.launch {
            runCatching { repo.ensureTaxStatusForYearIfEntries(year) }
                .onFailure { Log.e("DefaktoTax", "Ensuring tax status for $year failed: ${it.message}", it) }
        }
    }

    fun saveTaxRules(rules: List<xyz.mp3martin.defakto.data.db.TaxRuleRow>) {
        viewModelScope.launch {
            runCatching { repo.saveTaxRules(rules) }
                .onSuccess { _message.value = strings.msgRulesSaved }
                .onFailure { _message.value = strings.msgSaveFailed.format(it.message) }
        }
    }

    // ---------- Google Drive ----------
    fun onGoogleSignedIn(email: String, accessToken: String?) {
        val ctx = getApplication<Application>()
        GoogleDriveAuth.saveAccount(ctx, email)
        if (accessToken != null) GoogleDriveAuth.saveToken(ctx, accessToken)
        viewModelScope.launch {
            runCatchingDrive {
                val cur = repo.currentSettings()
                repo.saveSettings(cur.copy(googleAccountEmail = email), enqueueBackup = false)
            }.onFailure { Log.e(DRIVE_LOG_TAG, "Saving signed-in Google account failed: ${it.message}", it) }

            // Look for existing backups first; never create/upload to My Drive/Defakto
            // while the user still has to choose which folder to use.
            val candidates = runCatchingDrive {
                withContext(Dispatchers.IO) { repo.discoverDriveBackups() }
            }.onFailure {
                Log.e(DRIVE_LOG_TAG, "Drive backup discovery failed: ${it.message}", it)
            }.getOrDefault(emptyList())

            if (candidates.isNotEmpty()) {
                _driveBackupCandidates.value = candidates
                _driveBackupChoiceVisible.value = true
                return@launch
            }

            val linkResult = runCatching {
                withContext(Dispatchers.IO) { repo.linkDefaultRootFolder() }
            }
            linkResult.onSuccess { setup ->
                _message.value = completeRootLink(setup)
            }.onFailure {
                if (isCancellationFailure(it)) throw it
                Log.e(DRIVE_LOG_TAG, "Auto-linking Defakto Drive folder failed: ${it.message}", it)
                val error = persistDriveFailure(it, strings.msgLinkFailed)
                _message.value = error
            }
        }
    }

    /**
     * Applies a linked/switched Drive root. When there is no remote backup to
     * resolve, immediately uploads an initial defakto.db so lastSyncedAt is set
     * and sync settles to SYNCED instead of staying PENDING.
     */
    private suspend fun completeRootLink(setup: DefaktoRepository.RootSetup): String {
        val ctx = getApplication<Application>()
        resetDriveBrowseState()
        _pendingRestore.value = setup.existingDbFileId != null
        if (setup.existingDbFileId != null) return strings.msgBackupFound
        return try {
            val result = runCatchingDrive {
                withContext(Dispatchers.IO) { repo.pushDbNow(force = false) }
            }.getOrThrow()
            when (result) {
                DrivePushResult.UPLOADED -> {
                    GoogleDriveAuth.setRestorePending(ctx, false)
                    GoogleDriveAuth.clearLastDriveSyncError(ctx)
                    strings.msgDriveLinked
                }
                DrivePushResult.SKIPPED_PENDING_RESTORE -> {
                    _pendingRestore.value = true
                    strings.msgBackupFound
                }
                DrivePushResult.SKIPPED_EMPTY_LOCAL -> strings.msgBackupFailed.format(strings.syncErrorTitle)
            }
        } catch (e: Throwable) {
            if (isCancellationFailure(e)) throw e
            Log.e(DRIVE_LOG_TAG, "Initial Drive backup push failed: ${e.message}", e)
            val error = persistDriveFailure(e, strings.msgLinkFailed)
            WorkScheduler.enqueueBackup(ctx, immediate = true)
            strings.msgBackupFailed.format(error)
        } finally {
            syncPendingRestoreFromPrefs()
        }
    }

    private fun resetDriveBrowseState() {
        _driveBrowse.value = emptyList()
        _driveBrowseError.value = null
        _drivePath.value = emptyList()
    }

    fun signOutDrive() {
        val ctx = getApplication<Application>()
        WorkScheduler.cancelAllDriveWork(ctx)
        GoogleDriveAuth.clearLastDriveSyncError(ctx)
        GoogleDriveAuth.clear(ctx)
        GoogleDriveAuth.clearLastDriveSyncError(ctx)
        _manualBackupInProgress.value = false
        _pendingRestore.value = false
        _driveBackupChoiceVisible.value = false
        _driveBackupChoiceBusy.value = false
        _driveBackupCandidates.value = emptyList()
        resetDriveBrowseState()
        viewModelScope.launch {
            runCatching { repo.clearPendingDriveDeletes() }
                .onFailure { Log.e("DefaktoAuth", "Clearing pending Drive deletes failed: ${it.message}", it) }
            runCatching {
                val cur = repo.currentSettings()
                // Clear the persisted Google link too, otherwise the Google
                // sign-in button stays hidden and the UI still shows the old
                // account as signed in.
                repo.saveSettings(
                    cur.copy(
                        googleAccountEmail = "",
                        driveRootFolderId = null,
                        driveRootFolderName = null,
                        driveInvoicesFolderId = null,
                    ),
                    enqueueBackup = false,
                )
            }.onFailure { Log.e("DefaktoAuth", "Drive sign-out cleanup failed: ${it.message}", it) }
        }
    }

    /** Records a Drive failure for the inline folder-picker banner and returns the toast text. */
    private fun recordDriveFailure(t: Throwable, generic: String, format: String): String {
        val rawReason = t.message?.takeIf { it.isNotBlank() }
        val reason = if (isTransientNetworkFailure(t)) strings.syncMsgNetworkError else rawReason
        Log.e(DRIVE_LOG_TAG, "Drive operation failed: ${rawReason ?: t.javaClass.simpleName}", t)
        _driveBrowseError.value = DriveBrowseError(
            message = reason ?: generic,
            driveApiDisabled = (t as? DriveApiException)?.driveApiDisabled == true,
        )
        return if (reason != null) format.format(reason) else generic
    }

    /**
     * Lists subfolders of the linked backup root (folderId == null) or of a
     * subfolder inside it. The breadcrumb path starts at the backup root.
     */
    fun browseDrive(folderId: String?, folderName: String?) {
        viewModelScope.launch {
            _driveBrowseLoading.value = true
            _driveBrowseError.value = null
            runCatching {
                val en = strings.lang == "en"
                var targetId: String? = null
                var targetName: String? = null
                val files = withContext(Dispatchers.IO) {
                    val drive = repo.driveClient()
                        ?: error(if (en) "You are not signed in to Google Drive" else "Nejste přihlášeni ke Google Disku")
                    val settings = repo.currentSettings()
                    val id = folderId
                        ?: settings.driveRootFolderId
                        ?: error(if (en) "Backup folder is not linked yet" else "Složka zálohy zatím není propojena")
                    val name = if (folderId == null) {
                        settings.driveRootFolderName?.takeIf { it.isNotBlank() } ?: DEFAULT_DRIVE_ROOT_FOLDER
                    } else {
                        folderName ?: if (en) "Folder" else "Složka"
                    }
                    targetId = id
                    targetName = name
                    drive.listChildrenOrEmpty(id, foldersOnly = true)
                }
                val resolvedId = targetId ?: DEFAULT_DRIVE_ROOT_FOLDER
                val resolvedName = targetName ?: DEFAULT_DRIVE_ROOT_FOLDER
                val currentPath = _drivePath.value
                _drivePath.value = when {
                    folderId == null -> listOf(resolvedId to resolvedName)
                    currentPath.lastOrNull()?.first == folderId -> currentPath
                    currentPath.isEmpty() -> listOf(resolvedId to (folderName ?: resolvedName))
                    else -> currentPath + (folderId to (folderName ?: if (en) "Folder" else "Složka"))
                }
                files
            }.onSuccess { _driveBrowse.value = it }
                .onFailure { _message.value = recordDriveFailure(it, strings.msgBrowseFailed, strings.msgBrowseFailedFmt) }
            _driveBrowseLoading.value = false
        }
    }

    fun navigateDrivePath(index: Int) {
        val target = _drivePath.value.getOrNull(index) ?: return
        _drivePath.value = _drivePath.value.take(index + 1)
        viewModelScope.launch {
            _driveBrowseLoading.value = true
            _driveBrowseError.value = null
            runCatching {
                withContext(Dispatchers.IO) {
                    val drive = repo.driveClient()
                        ?: error(if (strings.lang == "en") "You are not signed in to Google Drive" else "Nejste přihlášeni ke Google Disku")
                    drive.listChildrenOrEmpty(target.first, foldersOnly = true)
                }
            }.onSuccess { _driveBrowse.value = it }
                .onFailure { _message.value = recordDriveFailure(it, strings.msgBrowseFailed, strings.msgBrowseFailedFmt) }
            _driveBrowseLoading.value = false
        }
    }

    fun createDriveFolder(name: String, parentId: String?) {
        viewModelScope.launch {
            runCatching {
                withContext(Dispatchers.IO) {
                    val en = strings.lang == "en"
                    val drive = repo.driveClient()
                        ?: error(if (en) "You are not signed in to Google Drive" else "Nejste přihlášeni ke Google Disku")
                    val resolvedParent = parentId
                        ?: repo.currentSettings().driveRootFolderId
                        ?: error(if (en) "Backup folder is not linked yet" else "Složka zálohy zatím není propojena")
                    drive.createFolder(name, resolvedParent)
                }
            }.onSuccess {
                _message.value = strings.msgFolderCreated.format(name)
                browseDrive(parentId, null)
            }.onFailure { _message.value = recordDriveFailure(it, strings.msgFolderCreateFailed, strings.msgFolderCreateFailedFmt) }
        }
    }

    /** Selects/switches root folder, migrates existing folders, and initializes a backup. */
    fun selectRootFolder(folderId: String, folderName: String, onDone: (() -> Unit)? = null) {
        viewModelScope.launch {
            runCatching {
                withContext(Dispatchers.IO) { repo.switchRootFolder(folderId, folderName) }
            }.onSuccess { setup ->
                _message.value = if (setup.noOp) {
                    resetDriveBrowseState()
                    strings.msgBackupFolderUnchanged
                } else completeRootLink(setup)
                onDone?.invoke()
            }.onFailure {
                if (isCancellationFailure(it)) throw it
                _message.value = persistDriveFailure(it, strings.msgLinkFailed)
            }
        }
    }

    fun chooseDriveBackupCandidate(candidate: DriveBackupCandidate) {
        if (_driveBackupChoiceBusy.value) return
        if (!candidate.hasBackup) {
            _driveBackupChoiceVisible.value = false
            selectRootFolder(candidate.folderId, candidate.folderName)
            return
        }
        _driveBackupChoiceBusy.value = true
        viewModelScope.launch {
            try {
                val setup = withContext(Dispatchers.IO) {
                    repo.switchRootFolder(candidate.folderId, candidate.folderName)
                }
                if (setup.existingDbFileId != null) {
                    // Link the chosen folder first so restoreDbFromDriveLocked()
                    // preserves it, then auto-restore without a second prompt.
                    completeRootLink(setup)
                    withContext(Dispatchers.IO) { repo.restoreDbFromDrive() }
                    _pendingRestore.value = false
                    _requestRestart.value = true
                } else {
                    // The backup disappeared between discovery and selection.
                    _driveBackupChoiceVisible.value = false
                    _driveBackupChoiceBusy.value = false
                    _message.value = completeRootLink(setup)
                }
            } catch (e: Throwable) {
                if (isCancellationFailure(e)) throw e
                Log.e(DRIVE_LOG_TAG, "Auto-restore from discovered Drive backup failed: ${e.message}", e)
                _driveBackupChoiceBusy.value = false
                _message.value = strings.msgRestoreFailed.format(driveFailureMessage(e, strings.syncErrorTitle))
            } finally {
                syncPendingRestoreFromPrefs()
            }
        }
    }

    fun dismissDriveBackupChoice() {
        if (_driveBackupChoiceBusy.value) return
        _driveBackupChoiceVisible.value = false
    }

    fun createDefaultDriveFolderFromChoice() {
        if (_driveBackupChoiceBusy.value) return
        _driveBackupChoiceVisible.value = false
        useDefaultDriveFolder()
    }

    /** Links a pre-existing Drive folder granted via the Google Picker (drive.file). */
    fun selectPickedDriveFolder(folderId: String) {
        viewModelScope.launch {
            runCatching {
                withContext(Dispatchers.IO) {
                    val en = strings.lang == "en"
                    val drive = repo.driveClient()
                        ?: error(if (en) "You are not signed in to Google Drive" else "Nejste přihlášeni ke Google Disku")
                    val folder = drive.getFile(folderId)
                        ?: error(if (en) "The selected folder could not be loaded" else "Vybranou složku se nepodařilo načíst")
                    if (!folder.isFolder) error(strings.msgPickedNotFolder)
                    val name = folder.name.ifBlank { DEFAULT_DRIVE_ROOT_FOLDER }
                    repo.switchRootFolder(folderId, name)
                }
            }.onSuccess { setup ->
                _message.value = if (setup.noOp) {
                    resetDriveBrowseState()
                    strings.msgBackupFolderUnchanged
                } else completeRootLink(setup)
            }.onFailure {
                if (isCancellationFailure(it)) throw it
                _message.value = persistDriveFailure(it, strings.msgLinkFailed)
            }
        }
    }

    /** Switches back to (or creates) My Drive/Defakto and migrates existing folders. */
    fun useDefaultDriveFolder() {
        viewModelScope.launch {
            runCatching {
                withContext(Dispatchers.IO) { repo.linkDefaultRootFolder() }
            }.onSuccess { setup ->
                _message.value = completeRootLink(setup)
            }.onFailure {
                if (isCancellationFailure(it)) throw it
                _message.value = persistDriveFailure(it, strings.msgLinkFailed)
            }
        }
    }

    fun restoreFromDrive() {
        viewModelScope.launch {
            try {
                runCatchingDrive { repo.restoreDbFromDrive() }
                    .onSuccess {
                        _pendingRestore.value = false
                        _requestRestart.value = true
                    }
                    .onFailure {
                        _message.value = strings.msgRestoreFailed.format(driveFailureMessage(it, strings.syncErrorTitle))
                    }
            } finally {
                syncPendingRestoreFromPrefs()
            }
        }
    }

    fun pushBackupNow() {
        viewModelScope.launch {
            _manualBackupInProgress.value = true
            try {
                // Manual backup always overwrites the remote copy and clears
                // any pending-restore guard.
                runCatchingDrive { repo.pushDbNow(force = true) }
                    .onSuccess { result ->
                        when (result) {
                            DrivePushResult.UPLOADED -> {
                                GoogleDriveAuth.setRestorePending(getApplication(), false)
                                _pendingRestore.value = false
                                GoogleDriveAuth.clearLastDriveSyncError(getApplication())
                                _message.value = strings.msgBackupDone
                            }
                            else -> {
                                syncPendingRestoreFromPrefs()
                                _message.value = strings.msgBackupFailed.format(strings.syncErrorTitle)
                            }
                        }
                    }
                    .onFailure {
                        val error = persistDriveFailure(it, strings.msgLinkFailed)
                        _message.value = strings.msgBackupFailed.format(error)
                    }
            } finally {
                _manualBackupInProgress.value = false
                syncPendingRestoreFromPrefs()
            }
        }
    }

    /** Re-queues failed/incomplete Drive work and clears the error banner. */
    fun retryDriveSyncNow() {
        viewModelScope.launch {
            val ctx = getApplication<Application>()
            GoogleDriveAuth.clearLastDriveSyncError(ctx)
            runCatchingDrive {
                withContext(Dispatchers.IO) { repo.enqueueDriveRetry() }
            }.onSuccess {
                _message.value = strings.msgSyncRetryQueued
            }.onFailure {
                _message.value = persistDriveFailure(it, strings.msgLinkFailed)
            }
        }
    }

    fun exportDbCopy(): File = repo.exportDbCopy()
}

internal fun resolveTaxRules(year: Int, rulesList: List<xyz.mp3martin.defakto.data.db.TaxRuleRow>): xyz.mp3martin.defakto.domain.ResolvedTaxRules {
    val row = rulesList.firstOrNull { it.year == year }
    return if (row != null) {
        xyz.mp3martin.defakto.domain.ResolvedTaxRules(
            rules = xyz.mp3martin.defakto.domain.TaxRules(
                year = year,
                dpfoRevenueThresholdCzk = row.dpfoRevenueThresholdCzk,
                csszSideActivityProfitLimitCzk = row.csszSideActivityProfitLimitCzk,
                vatTurnoverLimitCzk = row.vatTurnoverLimitCzk,
                basicTaxpayerCreditCzk = row.basicTaxpayerCreditCzk,
                flatRate60CapCzk = row.flatRate60CapCzk,
                vatTurnoverMandatoryLimitCzk = row.vatTurnoverMandatoryLimitCzk,
            ),
            isFallback = false,
            sourceYear = year,
        )
    } else {
        xyz.mp3martin.defakto.domain.ResolvedTaxRules(
            rules = xyz.mp3martin.defakto.domain.TaxRules.forYear(2027).copy(year = year),
            isFallback = true,
            sourceYear = 2027,
        )
    }
}

internal fun effectiveTaxModeFor(s: AppSettings): xyz.mp3martin.defakto.domain.TaxMode =
    if (!s.isOsvc) xyz.mp3martin.defakto.domain.TaxMode.OVERVIEW
    else runCatching { xyz.mp3martin.defakto.domain.TaxMode.valueOf(s.taxMode) }
        .getOrDefault(xyz.mp3martin.defakto.domain.TaxMode.FLAT_RATE)

internal fun computeTaxForYear(
    year: Int,
    entriesList: List<Entry>,
    s: AppSettings,
    statusesList: List<TaxYearStatus>,
    rulesList: List<xyz.mp3martin.defakto.data.db.TaxRuleRow>,
): TaxResult {
    val status = statusesList.firstOrNull { it.year == year } ?: TaxYearStatus(year)
    val rules = resolveTaxRules(year, rulesList).rules
    val all = entriesList.filter { it.isInvoice }
    // Tax revenue is bez DPH (baseAmountHalere); legacy rows fall back to the total.
    fun Entry.taxBase(): Long = if (baseAmountHalere != 0L) baseAmountHalere else totalHalere
    // Cash basis by payment date for income; DUZP (fallback issue date) for VAT turnover.
    val agg = xyz.mp3martin.defakto.domain.TaxAggregation.aggregate(
        all.map { e ->
            xyz.mp3martin.defakto.domain.TaxInvoiceInput(
                isDeclared = true,
                issueDate = e.issueDate,
                duzpDate = e.duzpDate,
                paidDate = e.paidDate,
                isPaid = e.isPaid,
                baseAmountHalere = e.taxBase(),
            )
        },
        year,
    )
    val issued = agg.issuedHalere
    val paid = agg.paidRevenueHalere
    return TaxCalculator.calculate(
        TaxInput(
            paidRevenueHalere = paid,
            issuedHalere = issued,
            flatRatePercent = s.flatRatePercent,
            mode = effectiveTaxModeFor(s),
            actualExpensesCzk = status.actualExpensesCzk,
            isSecondaryActivity = s.isSecondaryActivity,
            activeMonths = status.activeMonths,
            paidVzpAdvancesCzk = status.paidVzpAdvancesCzk,
            paidCsszAdvancesCzk = status.paidCsszAdvancesCzk,
            rules = rules,
        )
    )
}

internal fun buildTaxUiStateForYear(
    year: Int,
    entriesList: List<Entry>,
    s: AppSettings,
    statusesList: List<TaxYearStatus>,
    rulesList: List<xyz.mp3martin.defakto.data.db.TaxRuleRow>,
): TaxUiState {
    val tax = computeTaxForYear(year, entriesList, s, statusesList, rulesList)
    val status = statusesList.firstOrNull { it.year == year } ?: TaxYearStatus(year)
    val resolvedRules = resolveTaxRules(year, rulesList)
    val rules = resolvedRules.rules
    val isFallbackRules = resolvedRules.isFallback
    val rulesSourceYear = resolvedRules.sourceYear
    fun fraction(value: Long, limit: Long): Float =
        if (limit <= 0) 0f else (value.toFloat() / limit.toFloat()).coerceIn(0f, 1f)
    fun limitText(value: Long, limit: Long): String =
        "${CzFormat.czkLong(value, withSuffix = false)} / ${CzFormat.czkLong(limit, withSuffix = false)} Kč"
    val vatThresholds = xyz.mp3martin.defakto.domain.assessVatTurnover(tax.issuedCzk, rules)
    val csszDecrement = kotlin.math.ceil(rules.csszSideActivityProfitLimitCzk.toDouble() / 12.0).toLong()
    val strings = xyz.mp3martin.defakto.domain.AppStrings.forLanguage(s.appLanguage)
    val fallbackLabel = if (isFallbackRules) strings.fallbackRulesLabelFmt.format(rulesSourceYear) else null
    fun filing(estimate: Long, submitted: Boolean, paid: Boolean) =
        FilingItemUiState(estimate, CzFormat.czkLong(estimate), submitted, paid)
    return TaxUiState(
        year = year,
        status = status,
        effectiveMode = effectiveTaxModeFor(s),
        isOsvc = s.isOsvc,
        isSecondaryActivity = s.isSecondaryActivity,
        flatPercent = s.flatRatePercent,
        paidRevenueFormatted = CzFormat.czkLong(tax.paidRevenueCzk),
        issuedFormatted = CzFormat.czkLong(tax.issuedCzk),
        unpaidFormatted = CzFormat.czkLong((tax.issuedCzk - tax.paidRevenueCzk).coerceAtLeast(0)),
        expensesFormatted = CzFormat.czkLong(tax.expensesCzk),
        taxBaseFormatted = CzFormat.czkLong(tax.taxBaseCzk),
        assessmentBaseFormatted = CzFormat.czkLong((tax.taxBaseCzk + 1) / 2),
        dpfoCalculatedFormatted = CzFormat.czkLong(tax.dpfoBeforeCreditCzk),
        dpfoEstimateFormatted = CzFormat.czkLong(tax.dpfoEstimateCzk),
        vzpCalculatedFormatted = CzFormat.czkLong(tax.vzpGrossCzk),
        vzpEstimateFormatted = CzFormat.czkLong(tax.vzpEstimateCzk),
        csszCalculatedFormatted = CzFormat.czkLong(tax.csszGrossCzk),
        csszEstimateFormatted = CzFormat.czkLong(tax.csszEstimateCzk),
        flatCapFormatted = CzFormat.czkLong(xyz.mp3martin.defakto.domain.flatRateCapCzk(s.flatRatePercent, rules)),
        flatRateCapped = tax.flatRateCapped,
        dpfoFraction = fraction(tax.paidRevenueCzk, rules.dpfoRevenueThresholdCzk),
        dpfoLimitFormatted = limitText(tax.paidRevenueCzk, rules.dpfoRevenueThresholdCzk),
        csszFraction = fraction(tax.taxBaseCzk, tax.csszProfitLimitCzk),
        csszLimitFormatted = limitText(tax.taxBaseCzk, tax.csszProfitLimitCzk),
        vatFraction = fraction(vatThresholds.turnoverCzk, vatThresholds.firstThresholdCzk),
        vatLimitFormatted = limitText(vatThresholds.turnoverCzk, vatThresholds.firstThresholdCzk),
        vatMandatoryFraction = fraction(vatThresholds.turnoverCzk, vatThresholds.mandatoryThresholdCzk),
        vatMandatoryLimitFormatted = limitText(vatThresholds.turnoverCzk, vatThresholds.mandatoryThresholdCzk),
        vatFirstThresholdLimitFormatted = CzFormat.czkLong(rules.vatTurnoverLimitCzk),
        vatMandatoryThresholdLimitFormatted = CzFormat.czkLong(rules.vatTurnoverMandatoryLimitCzk),
        limitsDpfoThresholdFormatted = CzFormat.czkLong(rules.dpfoRevenueThresholdCzk),
        limitsCsszLimitFormatted = CzFormat.czkLong(tax.csszProfitLimitCzk),
        limitsCsszFullLimitFormatted = CzFormat.czkLong(rules.csszSideActivityProfitLimitCzk),
        limitsCsszDecrementFormatted = CzFormat.czkLong(csszDecrement),
        isFallbackRules = isFallbackRules,
        rulesSourceYear = rulesSourceYear,
        fallbackLabel = fallbackLabel,
        vzpFiling = filing(tax.vzpEstimateCzk, status.vzpSubmitted, status.vzpPaid),
        csszFiling = filing(tax.csszEstimateCzk, status.csszSubmitted, status.csszPaid),
        dpfoFiling = filing(tax.dpfoEstimateCzk, status.dpfoSubmitted, status.dpfoPaid),
        dphFiling = filing(0L, status.dphSubmitted, status.dphPaid),
        hasAnyEstimate = tax.vzpEstimateCzk > 0 || tax.csszEstimateCzk > 0 || tax.dpfoEstimateCzk > 0,
        dpfoRequiredEffective = status.dpfoRequiredOverride ?: tax.dpfoRequired,
        dpfoOverrideSet = status.dpfoRequiredOverride != null,
        dpfoAutoRequired = tax.dpfoRequired,
        isVatPayer = s.isVatPayer,
        vzpApplicable = s.isOsvc,
        csszApplicable = s.isOsvc,
        dphApplicable = s.isVatPayer,
    )
}
