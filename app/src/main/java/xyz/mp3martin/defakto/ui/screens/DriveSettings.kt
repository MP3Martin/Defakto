package xyz.mp3martin.defakto.ui.screens

import android.app.Activity
import android.content.Intent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.CloudDownload
import androidx.compose.material.icons.filled.CloudOff
import androidx.compose.material.icons.filled.CloudUpload
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.Sync
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import android.util.Log
import com.kyant.backdrop.backdrops.rememberLayerBackdrop
import xyz.mp3martin.defakto.ui.components.liquid.LiquidButton
import xyz.mp3martin.defakto.ui.components.liquid.LiquidDialog
import xyz.mp3martin.defakto.ui.components.liquid.LiquidDialogActions
import com.google.android.gms.auth.api.identity.AuthorizationResult
import com.google.android.gms.auth.api.identity.Identity
import com.google.android.gms.common.api.ApiException
import com.google.android.gms.common.api.CommonStatusCodes
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import xyz.mp3martin.defakto.data.DEFAULT_DRIVE_ROOT_FOLDER
import xyz.mp3martin.defakto.data.displayDriveSyncError
import xyz.mp3martin.defakto.data.remote.DriveClient
import xyz.mp3martin.defakto.data.remote.DriveFile
import xyz.mp3martin.defakto.data.remote.GoogleDriveAuth
import xyz.mp3martin.defakto.data.remote.awaitTask
import xyz.mp3martin.defakto.ui.AppViewModel
import xyz.mp3martin.defakto.ui.SyncState
import xyz.mp3martin.defakto.ui.components.LabeledField
import xyz.mp3martin.defakto.ui.components.PrivacyPolicyButton
import xyz.mp3martin.defakto.ui.components.UnclippedCard
import xyz.mp3martin.defakto.ui.theme.LocalAppColors
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

private const val AUTH_LOG_TAG = "DefaktoAuth"
private const val ENABLE_DRIVE_API_URL = "https://console.cloud.google.com/apis/library/drive.googleapis.com"

/**
 * One-tap Google sign-in + Drive authorization button. Play Services matches
 * the published Android OAuth client by package name + signing SHA-1 and
 * requests only the non-sensitive drive.file scope alongside userinfo.email.
 * When Google needs a consent resolution (AuthorizationResult.hasResolution),
 * its PendingIntent is launched through an ActivityResultLauncher.
 */
@Composable
fun GoogleSignInButton(vm: AppViewModel, backdrop: com.kyant.backdrop.Backdrop, modifier: Modifier = Modifier.fillMaxWidth(), label: String? = null) {
    val strings = xyz.mp3martin.defakto.domain.appStrings()
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val authorizationClient = remember(context) { Identity.getAuthorizationClient(context) }
    var busy by remember { mutableStateOf(false) }
    val enabled = !busy

    fun showFailure(t: Throwable) {
        val reason = signInErrorReason(t)
        Log.e(AUTH_LOG_TAG, "Google Drive sign-in failed: $reason", t)
        if (t is ApiException && (t.statusCode == CommonStatusCodes.CANCELED || t.statusCode == 12501)) {
            vm.showMessage(strings.msgSignInCancelled)
        } else {
            vm.showMessage(strings.msgSignInFailedFmt.format(reason))
        }
        busy = false
    }

    suspend fun completeSignIn(result: AuthorizationResult) {
        val token = result.accessToken?.takeIf { it.isNotBlank() }
            ?: error("Authorization succeeded but no access token was returned")
        // The account email comes from the userinfo endpoint with the freshly
        // granted userinfo.email scope; the old toGoogleSignInAccount() bridge
        // is deprecated.
        val email = fetchGoogleAccountEmail(token)
            ?: error("Could not determine the signed-in Google account email")
        // Seed account + fresh access token before the UI advances to Step 4 so
        // the immediate folder load reuses the cached token (no extra round-trip).
        GoogleDriveAuth.saveAccount(context.applicationContext, email)
        GoogleDriveAuth.saveToken(context.applicationContext, token)
        vm.onGoogleSignedIn(email, token)
        vm.showMessage(strings.msgSignedIn.format(email))
    }

    val resolutionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.StartIntentSenderForResult()
    ) { activityResult ->
        val data = activityResult.data
        if (activityResult.resultCode != Activity.RESULT_OK || data == null) {
            busy = false
            vm.showMessage(strings.msgSignInCancelled)
            return@rememberLauncherForActivityResult
        }
        scope.launch {
            try {
                val result = withContext(Dispatchers.IO) {
                    authorizationClient.getAuthorizationResultFromIntent(data)
                }
                completeSignIn(result)
                busy = false
            } catch (t: Throwable) {
                if (t is CancellationException) throw t
                showFailure(t)
            }
        }
    }

    Column(modifier = modifier, verticalArrangement = Arrangement.spacedBy(6.dp)) {
    LiquidButton(
        onClick = {
            if (busy) return@LiquidButton
            busy = true
            scope.launch {
                try {
                    val result = authorizationClient.authorize(GoogleDriveAuth.authorizationRequest()).awaitTask()
                    if (result.hasResolution()) {
                        val pendingIntent = result.pendingIntent
                            ?: error("Google authorization resolution is missing a pending intent")
                        resolutionLauncher.launch(
                            IntentSenderRequest.Builder(pendingIntent.intentSender).build()
                        )
                    } else {
                        completeSignIn(result)
                        busy = false
                    }
                } catch (t: Throwable) {
                    if (t is CancellationException) throw t
                    showFailure(t)
                }
            }
        },
        backdrop = backdrop,
        modifier = Modifier.fillMaxWidth(),
        enabled = enabled,
        tint = MaterialTheme.colorScheme.primary,
    ) {
        Text(
            label ?: strings.signInGoogle,
            color = if (enabled) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.38f),
            maxLines = 1, softWrap = false,
        )
    }
    Text(
        text = strings.driveUnverifiedAppHint,
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
    }
}

/** Human-readable failure detail included in the toast and log (ApiException code first). */
internal fun signInErrorReason(t: Throwable): String = when (t) {
    is ApiException -> {
        val detail = t.status.statusMessage?.takeIf { it.isNotBlank() }
            ?: t.message?.takeIf { it.isNotBlank() }
        if (detail == null) "ApiException ${t.statusCode}" else "ApiException ${t.statusCode}: $detail"
    }
    else -> {
        val detail = t.message?.takeIf { it.isNotBlank() }
        if (detail == null) t.javaClass.simpleName else "${t.javaClass.simpleName}: $detail"
    }
}

/** Resolves the signed-in account email from the userinfo endpoint using the granted token. */
private suspend fun fetchGoogleAccountEmail(accessToken: String): String? = withContext(Dispatchers.IO) {
    runCatching {
        val connection = (URL("https://www.googleapis.com/oauth2/v3/userinfo").openConnection() as HttpURLConnection).apply {
            requestMethod = "GET"
            connectTimeout = 15_000
            readTimeout = 15_000
            setRequestProperty("Authorization", "Bearer $accessToken")
            setRequestProperty("Accept", "application/json")
        }
        try {
            if (connection.responseCode != 200) return@runCatching null
            val body = connection.inputStream.bufferedReader().use { it.readText() }
            JSONObject(body).optString("email").trim().takeIf { it.isNotEmpty() && it != "null" }
        } finally {
            connection.disconnect()
        }
    }.onFailure {
        Log.e(AUTH_LOG_TAG, "Could not fetch Google account email from userinfo: ${it.message}", it)
    }.getOrNull()
}

/**
 * Secondary action: opens the Google Picker through Play Services
 * AuthorizationClient so the user can grant drive.file access to any
 * pre-existing folder on their Drive. [launchSignal] increments only after the
 * optional folder-migration confirmation in the parent UI.
 */
@Composable
private fun ChangeBackupFolderButton(
    vm: AppViewModel,
    backdrop: com.kyant.backdrop.Backdrop,
    launchSignal: Int,
    onClick: () -> Unit,
    modifier: Modifier = Modifier.fillMaxWidth(),
) {
    val strings = xyz.mp3martin.defakto.domain.appStrings()
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val authorizationClient = remember(context) { Identity.getAuthorizationClient(context) }
    var busy by remember { mutableStateOf(false) }

    fun showFailure(t: Throwable) {
        val reason = signInErrorReason(t)
        Log.e(AUTH_LOG_TAG, "Drive folder picker failed: $reason", t)
        busy = false
        if (t is ApiException && (t.statusCode == CommonStatusCodes.CANCELED || t.statusCode == 12501)) {
            vm.showMessage(strings.msgNoFolderPicked)
        } else {
            vm.showMessage(strings.msgFolderPickFailedFmt.format(reason))
        }
    }

    fun handleResult(result: AuthorizationResult) {
        result.accessToken?.takeIf { it.isNotBlank() }?.let {
            GoogleDriveAuth.saveToken(context.applicationContext, it)
        }
        val pickedFolderId = result.tokenResponseParams
            ?.getString(GoogleDriveAuth.PICKED_FILE_IDS_KEY)
            ?.split(",")
            ?.map { it.trim() }
            ?.firstOrNull { it.isNotEmpty() }
        busy = false
        if (pickedFolderId == null) {
            vm.showMessage(strings.msgNoFolderPicked)
        } else {
            vm.selectPickedDriveFolder(pickedFolderId)
        }
    }

    val resolutionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.StartIntentSenderForResult()
    ) { activityResult ->
        val data = activityResult.data
        if (activityResult.resultCode != Activity.RESULT_OK || data == null) {
            busy = false
            vm.showMessage(strings.msgNoFolderPicked)
            return@rememberLauncherForActivityResult
        }
        scope.launch {
            try {
                val result = withContext(Dispatchers.IO) {
                    authorizationClient.getAuthorizationResultFromIntent(data)
                }
                handleResult(result)
            } catch (t: Throwable) {
                if (t is CancellationException) throw t
                showFailure(t)
            }
        }
    }

    fun startPicker() {
        if (busy) return
        busy = true
        scope.launch {
            try {
                val request = GoogleDriveAuth.pickerAuthorizationRequest(GoogleDriveAuth.accountEmail(context))
                val result = authorizationClient.authorize(request).awaitTask()
                if (result.hasResolution()) {
                    val pendingIntent = result.pendingIntent
                        ?: error("Google authorization resolution is missing a pending intent")
                    resolutionLauncher.launch(
                        IntentSenderRequest.Builder(pendingIntent.intentSender).build()
                    )
                } else {
                    handleResult(result)
                }
            } catch (t: Throwable) {
                if (t is CancellationException) throw t
                showFailure(t)
            }
        }
    }

    var lastHandledSignal by remember { mutableIntStateOf(launchSignal) }
    LaunchedEffect(launchSignal) {
        if (launchSignal != lastHandledSignal) {
            lastHandledSignal = launchSignal
            if (launchSignal > 0) startPicker()
        }
    }

    LiquidButton(
        onClick = { if (!busy) onClick() },
        backdrop = backdrop,
        modifier = modifier,
        enabled = !busy,
    ) {
        Icon(Icons.Filled.Folder, contentDescription = null, modifier = Modifier.size(18.dp))
        Text(
            strings.changeBackupFolder,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

/** Folder browser over Google Drive. Used in onboarding and in Settings → Google Drive. */
@Composable
fun DriveBrowser(vm: AppViewModel, onSelectFolder: (DriveFile) -> Unit, backdrop: com.kyant.backdrop.Backdrop? = null) {
    val strings = xyz.mp3martin.defakto.domain.appStrings()
    val browse by vm.driveBrowse.collectAsState()
    val loading by vm.driveBrowseLoading.collectAsState()
    val browseError by vm.driveBrowseError.collectAsState()
    val path by vm.drivePath.collectAsState()
    val settings by vm.settings.collectAsState()
    val rootFolderId = settings?.driveRootFolderId
    val uriHandler = LocalUriHandler.current
    var showNewFolder by remember { mutableStateOf(false) }
    var newFolderName by remember { mutableStateOf("") }
    val currentId = path.lastOrNull()?.first
    val currentFolder = path.lastOrNull() ?: (null to DEFAULT_DRIVE_ROOT_FOLDER)
    val currentFolderName = currentFolder.second.ifBlank { DEFAULT_DRIVE_ROOT_FOLDER }
    val breadcrumbScrollState = rememberScrollState()
    val browserLocalBackdropBackground = MaterialTheme.colorScheme.background
    val browserLocalBackdrop = rememberLayerBackdrop {
        drawRect(browserLocalBackdropBackground)
        drawContent()
    }
    val dialogBackdrop = backdrop ?: browserLocalBackdrop

    LaunchedEffect(rootFolderId) {
        if (!rootFolderId.isNullOrBlank()) vm.browseDrive(null, null)
    }

    LaunchedEffect(path.size, path.lastOrNull()?.first) {
        // Wait for the new breadcrumb row to be measured so maxValue reflects
        // the full scrollable width, then reveal the active folder at the end.
        withFrameNanos { }
        breadcrumbScrollState.animateScrollTo(breadcrumbScrollState.maxValue)
    }

    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(
            horizontalArrangement = Arrangement.spacedBy(4.dp),
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.fillMaxWidth(),
        ) {
            if (path.size > 1) {
                IconButton(onClick = { vm.navigateDrivePath(path.lastIndex - 1) }) {
                    Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = strings.backWord)
                }
            }
            Row(
                modifier = Modifier.weight(1f).horizontalScroll(breadcrumbScrollState)
                    .padding(horizontal = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                path.forEachIndexed { idx, (_, name) ->
                    TextButton(onClick = { vm.navigateDrivePath(idx) }, enabled = idx != path.lastIndex) {
                        Text(name, maxLines = 1, softWrap = false)
                    }
                }
            }
            IconButton(onClick = { vm.browseDrive(currentId, null) }) {
                Icon(Icons.Filled.Refresh, contentDescription = strings.refreshDesc)
            }
            IconButton(onClick = { showNewFolder = true; newFolderName = "" }) {
                Icon(Icons.Filled.Add, contentDescription = strings.newFolderDesc)
            }
        }
        browseError?.let { error ->
            Column(
                modifier = Modifier.fillMaxWidth()
                    .clip(RoundedCornerShape(14.dp))
                    .background(MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.5f))
                    .padding(horizontal = 12.dp, vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                Text(
                    text = error.message,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onErrorContainer,
                )
                Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    if (error.driveApiDisabled) {
                        TextButton(onClick = { uriHandler.openUri(ENABLE_DRIVE_API_URL) }) {
                            Text(strings.enableDriveApiButton, maxLines = 1, softWrap = false)
                        }
                    }
                    TextButton(onClick = { vm.browseDrive(currentId, path.lastOrNull()?.second) }) {
                        Text(strings.retryWord, maxLines = 1, softWrap = false)
                    }
                }
            }
        }
        if (loading) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                CircularProgressIndicator(Modifier.size(16.dp))
                Text(strings.loadingFolders, style = MaterialTheme.typography.bodySmall)
            }
        } else if (browse.isEmpty() && browseError == null) {
            Text(strings.noFolders, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        } else {
            Column(
                modifier = Modifier.fillMaxWidth().heightIn(max = 320.dp)
                    .verticalScroll(rememberScrollState())
            ) {
                browse.forEach { folder ->
                    Row(
                        modifier = Modifier.fillMaxWidth().clickable { vm.browseDrive(folder.id, folder.name) }.padding(vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Icon(Icons.Filled.Folder, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                        Text(folder.name, modifier = Modifier.weight(1f))
                        Text(strings.openFolderWord, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.4f))
                }
            }
        }
        Button(
            onClick = {
                onSelectFolder(DriveFile(id = currentFolder.first ?: "root", name = currentFolderName))
            },
            modifier = Modifier.fillMaxWidth(),
        ) {
            Text(
                strings.selectCurrentFolderFmt.format(currentFolderName),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }

    LiquidDialog(
        visible = showNewFolder,
        backdrop = dialogBackdrop,
        onDismissRequest = { showNewFolder = false },
        title = strings.newFolderTitle,
        content = {
            LabeledField(newFolderName, { newFolderName = it }, strings.folderNameLabel, placeholder = "Defakto")
        },
        actions = {
            LiquidDialogActions(
                primaryLabel = strings.createWord,
                onPrimary = {
                    if (newFolderName.isNotBlank()) vm.createDriveFolder(newFolderName.trim(), currentId)
                    showNewFolder = false
                },
                backdrop = surfaceBackdrop,
                secondaryLabel = strings.cancelWord,
                onSecondary = { showNewFolder = false },
                primaryEnabled = newFolderName.isNotBlank(),
            )
        },
    )
}

private enum class FolderChangeAction { PICK_FOLDER, USE_DEFAULT }

@Composable
fun DriveSettingsSection(vm: AppViewModel) {
    val strings = xyz.mp3martin.defakto.domain.appStrings()
    val sectionBackdropBackground = MaterialTheme.colorScheme.background
    val sectionBackdrop = rememberLayerBackdrop {
        drawRect(sectionBackdropBackground)
        drawContent()
    }
    val context = LocalContext.current
    val settings by vm.settings.collectAsState()
    val pendingRestore by vm.pendingRestore.collectAsState()
    val syncState by vm.syncState.collectAsState()
    val lastSyncError by vm.lastDriveSyncError.collectAsState()
    val currentTask by vm.driveCurrentTask.collectAsState()
    val entries by vm.entries.collectAsState()
    val s = settings
    var confirmRestore by remember { mutableStateOf(false) }
    var confirmPush by remember { mutableStateOf(false) }
    var folderPickerLaunchSignal by remember { mutableIntStateOf(0) }
    var folderChangeToConfirm by remember { mutableStateOf<FolderChangeAction?>(null) }
    val fmt = remember { DateTimeFormatter.ofPattern("d. M. yyyy HH:mm", Locale.forLanguageTag("cs-CZ")).withZone(ZoneId.systemDefault()) }

    val accountEmail = s?.googleAccountEmail?.takeIf { it.isNotBlank() } ?: GoogleDriveAuth.accountEmail(context)
    val isSignedIn = !accountEmail.isNullOrBlank()
    val folderReady = !s?.driveRootFolderId.isNullOrBlank()
    val isDefaultRoot = s?.driveRootFolderName?.isNotBlank() == true && s.driveRootFolderName == DriveClient.ROOT_FOLDER
    val hasSyncedEntries = entries.any { !it.driveSubfolderId.isNullOrBlank() }
    val activeTaskText = currentTask ?: if (syncState == SyncState.SYNCING) strings.syncMsgSyncing else null
    val hasError = syncState == SyncState.ERROR || lastSyncError.isNotBlank()
    val headerState = when {
        activeTaskText != null -> SyncState.SYNCING
        hasError -> SyncState.ERROR
        else -> syncState
    }
    val headline = when (headerState) {
        SyncState.SYNCED -> strings.driveStatusSynced
        SyncState.PENDING -> strings.driveStatusPending
        SyncState.SYNCING -> strings.driveStatusSyncing
        SyncState.ERROR -> strings.driveStatusError
        SyncState.OFFLINE -> strings.driveStatusOffline
        SyncState.DISCONNECTED -> strings.driveStatusDisconnected
    }
    val disabledContent = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.38f)

    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        // Card 1: sync status, metadata, restore prompt, primary backup CTA.
        UnclippedCard(modifier = Modifier.fillMaxWidth()) {
            Column(
                modifier = Modifier.fillMaxWidth().padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Text(strings.driveCardStatusTitle, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    DriveStatusHeaderIcon(headerState)
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text(headline, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                        when (headerState) {
                            SyncState.PENDING -> Text(
                                strings.syncMsgPending,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            SyncState.OFFLINE -> Text(
                                strings.syncMsgOffline,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            else -> Unit
                        }
                    }
                }
                if (activeTaskText != null) {
                    Row(
                        modifier = Modifier.fillMaxWidth()
                            .clip(RoundedCornerShape(14.dp))
                            .background(MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.45f))
                            .padding(horizontal = 12.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        CircularProgressIndicator(Modifier.size(16.dp), strokeWidth = 2.dp)
                        Text(
                            text = activeTaskText,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.primary,
                        )
                    }
                }
                if (hasError) {
                    Column(
                        modifier = Modifier.fillMaxWidth()
                            .clip(RoundedCornerShape(14.dp))
                            .background(MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.5f))
                            .padding(horizontal = 12.dp, vertical = 10.dp),
                        verticalArrangement = Arrangement.spacedBy(2.dp),
                    ) {
                        Text(
                            text = strings.syncErrorTitle,
                            style = MaterialTheme.typography.labelLarge,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onErrorContainer,
                        )
                        Text(
                            text = displayDriveSyncError(lastSyncError, strings.lang, strings.syncMsgError),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onErrorContainer,
                        )
                    }
                }
                if (!isSignedIn) {
                    Text(
                        text = strings.driveNotConnected,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                } else {
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        DriveMetaRow(strings.driveMetaAccount, accountEmail.orEmpty())
                        DriveMetaRow(
                            strings.driveMetaBackupFolder,
                            s?.driveRootFolderName?.takeIf { it.isNotBlank() } ?: DriveClient.ROOT_FOLDER,
                        )
                        DriveMetaRow(
                            strings.driveMetaLastBackup,
                            s?.lastSyncedAt?.let { fmt.format(Instant.ofEpochMilli(it)) } ?: strings.driveNeverSynced,
                        )
                    }
                }
                if (pendingRestore) {
                    Column(
                        modifier = Modifier.fillMaxWidth()
                            .clip(RoundedCornerShape(14.dp))
                            .background(MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.45f))
                            .padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Text(
                            strings.backupFoundTitle,
                            style = MaterialTheme.typography.bodyMedium,
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.primary,
                        )
                        LiquidButton(
                            onClick = { confirmRestore = true },
                            backdrop = sectionBackdrop,
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Icon(Icons.Filled.CloudDownload, contentDescription = null, modifier = Modifier.size(18.dp))
                            Text(strings.restoreFromDrive)
                        }
                        TextButton(onClick = { vm.setPendingRestore(false) }, modifier = Modifier.fillMaxWidth()) {
                            Text(strings.continueWithoutRestore, style = MaterialTheme.typography.bodySmall)
                        }
                    }
                }
                if (isSignedIn) {
                    val ctaEnabled = folderReady
                    val ctaColor = if (ctaEnabled) MaterialTheme.colorScheme.onPrimary else disabledContent
                    LiquidButton(
                        onClick = {
                            when {
                                hasError -> vm.retryDriveSyncNow()
                                folderReady && pendingRestore -> confirmPush = true
                                folderReady -> vm.pushBackupNow()
                            }
                        },
                        backdrop = sectionBackdrop,
                        modifier = Modifier.fillMaxWidth(),
                        enabled = ctaEnabled,
                        tint = MaterialTheme.colorScheme.primary,
                    ) {
                        Icon(
                            if (hasError) Icons.Filled.Refresh else Icons.Filled.CloudUpload,
                            contentDescription = null,
                            tint = ctaColor,
                            modifier = Modifier.size(18.dp),
                        )
                        Text(if (hasError) strings.retryNow else strings.backupNow, color = ctaColor)
                    }
                }
            }
        }

        // Card 2: backup location and root-folder actions.
        UnclippedCard(modifier = Modifier.fillMaxWidth()) {
            Column(
                modifier = Modifier.fillMaxWidth().padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Text(strings.driveCardLocationTitle, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                Text(
                    strings.driveLocationHint,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                if (isSignedIn) {
                    ChangeBackupFolderButton(
                        vm = vm,
                        backdrop = sectionBackdrop,
                        launchSignal = folderPickerLaunchSignal,
                        onClick = {
                            if (hasSyncedEntries) folderChangeToConfirm = FolderChangeAction.PICK_FOLDER
                            else folderPickerLaunchSignal++
                        },
                    )
                    if (folderReady && !isDefaultRoot) {
                        LiquidButton(
                            onClick = {
                                if (hasSyncedEntries) folderChangeToConfirm = FolderChangeAction.USE_DEFAULT
                                else vm.useDefaultDriveFolder()
                            },
                            backdrop = sectionBackdrop,
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Icon(Icons.Filled.Home, contentDescription = null, modifier = Modifier.size(18.dp))
                            Text(strings.useDefaultDefaktoFolder, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                    }
                }
            }
        }

        // Card 3: recovery and local export.
        UnclippedCard(modifier = Modifier.fillMaxWidth()) {
            Column(
                modifier = Modifier.fillMaxWidth().padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Text(strings.driveCardRestoreTitle, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                LiquidButton(
                    onClick = { if (folderReady) confirmRestore = true },
                    backdrop = sectionBackdrop,
                    modifier = Modifier.fillMaxWidth(),
                    enabled = folderReady,
                ) {
                    Icon(
                        Icons.Filled.CloudDownload,
                        contentDescription = null,
                        tint = if (folderReady) LocalContentColor.current else disabledContent,
                        modifier = Modifier.size(18.dp),
                    )
                    Text(
                        strings.restoreFromDrive,
                        color = if (folderReady) LocalContentColor.current else disabledContent,
                    )
                }
                LiquidButton(
                    onClick = {
                        runCatching { vm.exportDbCopy() }
                            .onSuccess { file -> shareFile(context, file, "application/octet-stream", strings.exportLocalBackup) }
                            .onFailure { vm.showMessage(strings.msgExportFailed.format(it.message)) }
                    },
                    backdrop = sectionBackdrop,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Icon(Icons.Filled.Share, contentDescription = null, modifier = Modifier.size(18.dp))
                    Text(strings.exportLocalBackup)
                }
            }
        }

        // Subtle footer outside cards.
        if (isSignedIn) {
            TextButton(
                onClick = { vm.signOutDrive() },
                modifier = Modifier.fillMaxWidth(),
            ) {
                Text(strings.signOut, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.error)
            }
        }
        PrivacyPolicyButton(modifier = Modifier.align(Alignment.CenterHorizontally))
    }

    LiquidDialog(
        visible = confirmPush,
        backdrop = sectionBackdrop,
        onDismissRequest = { confirmPush = false },
        title = strings.backupNowTitle,
        content = {
            Text(strings.backupNowText, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        },
        actions = {
            LiquidDialogActions(
                primaryLabel = strings.backupNow,
                onPrimary = { confirmPush = false; vm.pushBackupNow() },
                backdrop = surfaceBackdrop,
                secondaryLabel = strings.cancelWord,
                onSecondary = { confirmPush = false },
            )
        },
    )
    LiquidDialog(
        visible = confirmRestore,
        backdrop = sectionBackdrop,
        onDismissRequest = { confirmRestore = false },
        title = strings.restoreTitle,
        content = {
            Text(strings.restoreText, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        },
        actions = {
            LiquidDialogActions(
                primaryLabel = strings.restoreFromDrive,
                onPrimary = { confirmRestore = false; vm.restoreFromDrive() },
                backdrop = surfaceBackdrop,
                secondaryLabel = strings.cancelWord,
                onSecondary = { confirmRestore = false },
            )
        },
    )
    LiquidDialog(
        visible = folderChangeToConfirm != null,
        backdrop = sectionBackdrop,
        onDismissRequest = { folderChangeToConfirm = null },
        title = strings.changeBackupFolderConfirmTitle,
        content = {
            Text(
                strings.changeBackupFolderConfirmText,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        },
        actions = {
            LiquidDialogActions(
                primaryLabel = strings.moveFoldersWord,
                onPrimary = {
                    val action = folderChangeToConfirm
                    folderChangeToConfirm = null
                    when (action) {
                        FolderChangeAction.PICK_FOLDER -> folderPickerLaunchSignal++
                        FolderChangeAction.USE_DEFAULT -> vm.useDefaultDriveFolder()
                        null -> Unit
                    }
                },
                backdrop = surfaceBackdrop,
                secondaryLabel = strings.cancelWord,
                onSecondary = { folderChangeToConfirm = null },
            )
        },
    )
}

@Composable
private fun DriveStatusHeaderIcon(state: SyncState) {
    when (state) {
        SyncState.SYNCED -> Icon(
            Icons.Filled.CheckCircle,
            contentDescription = null,
            tint = LocalAppColors.current.success,
            modifier = Modifier.size(26.dp),
        )
        SyncState.PENDING -> Icon(
            Icons.Filled.CloudUpload,
            contentDescription = null,
            tint = LocalAppColors.current.warning,
            modifier = Modifier.size(26.dp),
        )
        SyncState.SYNCING -> {
            val transition = rememberInfiniteTransition(label = "driveSyncIcon")
            val angle by transition.animateFloat(
                initialValue = 0f,
                targetValue = 360f,
                animationSpec = infiniteRepeatable(tween(durationMillis = 1000, easing = LinearEasing)),
                label = "driveSyncAngle",
            )
            Icon(
                Icons.Filled.Sync,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(26.dp).graphicsLayer { rotationZ = angle },
            )
        }
        SyncState.ERROR -> Icon(
            Icons.Filled.ErrorOutline,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.error,
            modifier = Modifier.size(26.dp),
        )
        SyncState.OFFLINE, SyncState.DISCONNECTED -> Icon(
            Icons.Filled.CloudOff,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.size(26.dp),
        )
    }
}

@Composable
private fun DriveMetaRow(label: String, value: String) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.Top,
    ) {
        Text(
            label,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Text(
            value,
            modifier = Modifier.weight(1f).padding(start = 12.dp),
            style = MaterialTheme.typography.bodySmall,
            fontWeight = FontWeight.Medium,
            textAlign = TextAlign.End,
        )
    }
}
