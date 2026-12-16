package xyz.mp3martin.defakto.ui.screens

import android.app.Activity
import android.util.Log
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.google.android.gms.auth.api.identity.AuthorizationResult
import com.google.android.gms.auth.api.identity.Identity
import com.google.android.gms.common.api.ApiException
import com.google.android.gms.common.api.CommonStatusCodes
import com.kyant.backdrop.Backdrop
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import xyz.mp3martin.defakto.data.remote.DriveBackupCandidate
import xyz.mp3martin.defakto.data.remote.GoogleDriveAuth
import xyz.mp3martin.defakto.data.remote.awaitTask
import xyz.mp3martin.defakto.domain.appStrings
import xyz.mp3martin.defakto.ui.AppViewModel
import xyz.mp3martin.defakto.ui.components.liquid.LiquidDialog
import xyz.mp3martin.defakto.ui.components.liquid.LiquidDialogAction
import xyz.mp3martin.defakto.ui.components.liquid.LiquidDialogActions
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

private const val DRIVE_CHOICE_LOG_TAG = "DefaktoDriveChoice"

/** Post-sign-in picker showing every discovered Drive backup folder. */
@Composable
fun DriveBackupChoiceDialog(vm: AppViewModel, backdrop: Backdrop) {
    val strings = appStrings()
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val candidates by vm.driveBackupCandidates.collectAsState()
    val visible by vm.driveBackupChoiceVisible.collectAsState()
    val busy by vm.driveBackupChoiceBusy.collectAsState()
    if (candidates.isEmpty()) return

    val authorizationClient = remember(context) { Identity.getAuthorizationClient(context) }
    var picking by remember { mutableStateOf(false) }
    var selectedId by remember(candidates) {
        mutableStateOf((candidates.firstOrNull { it.hasBackup } ?: candidates.first()).folderId)
    }
    val fmt = remember {
        DateTimeFormatter.ofPattern("d. M. yyyy HH:mm", Locale.forLanguageTag("cs-CZ"))
            .withZone(ZoneId.systemDefault())
    }

    fun showPickFailure(t: Throwable) {
        val reason = signInErrorReason(t)
        Log.e(DRIVE_CHOICE_LOG_TAG, "Drive folder picker failed: $reason", t)
        picking = false
        if (t is ApiException && (t.statusCode == CommonStatusCodes.CANCELED || t.statusCode == 12501)) {
            vm.showMessage(strings.msgNoFolderPicked)
        } else {
            vm.showMessage(strings.msgFolderPickFailedFmt.format(reason))
        }
    }

    fun applyPicked(result: AuthorizationResult) {
        result.accessToken?.takeIf { it.isNotBlank() }?.let {
            GoogleDriveAuth.saveToken(context.applicationContext, it)
        }
        val pickedFolderId = result.tokenResponseParams
            ?.getString(GoogleDriveAuth.PICKED_FILE_IDS_KEY)
            ?.split(",")
            ?.map { it.trim() }
            ?.firstOrNull { it.isNotEmpty() }
        picking = false
        if (pickedFolderId == null) {
            vm.showMessage(strings.msgNoFolderPicked)
        } else {
            vm.dismissDriveBackupChoice()
            vm.selectPickedDriveFolder(pickedFolderId)
        }
    }

    val resolutionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.StartIntentSenderForResult()
    ) { activityResult ->
        val data = activityResult.data
        if (activityResult.resultCode != Activity.RESULT_OK || data == null) {
            picking = false
            vm.showMessage(strings.msgNoFolderPicked)
            return@rememberLauncherForActivityResult
        }
        scope.launch {
            try {
                val result = withContext(Dispatchers.IO) {
                    authorizationClient.getAuthorizationResultFromIntent(data)
                }
                applyPicked(result)
            } catch (t: Throwable) {
                if (t is CancellationException) throw t
                showPickFailure(t)
            }
        }
    }

    fun startPicker() {
        if (picking) return
        picking = true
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
                    applyPicked(result)
                }
            } catch (t: Throwable) {
                if (t is CancellationException) throw t
                showPickFailure(t)
            }
        }
    }

    val selected = candidates.firstOrNull { it.folderId == selectedId }

    LiquidDialog(
        visible = visible,
        backdrop = backdrop,
        onDismissRequest = { if (!picking && !busy) vm.dismissDriveBackupChoice() },
        title = strings.driveChoiceTitle,
        content = {
            if (busy) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
                    Text(
                        strings.driveTaskRestoringDatabase,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                Spacer(Modifier.height(10.dp))
            } else {
                Text(
                    strings.driveChoiceIntro,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Spacer(Modifier.height(10.dp))
            }
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 260.dp)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                candidates.forEach { candidate ->
                    val isSelected = candidate.folderId == selectedId
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(14.dp))
                            .background(
                                if (isSelected) MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f)
                                else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f)
                            )
                            .border(
                                1.dp,
                                if (isSelected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outline.copy(alpha = 0.35f),
                                RoundedCornerShape(14.dp),
                            )
                            .clickable(enabled = !picking && !busy) { selectedId = candidate.folderId }
                            .padding(12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Icon(
                            if (isSelected) Icons.Filled.CheckCircle else Icons.Filled.Folder,
                            contentDescription = null,
                            tint = if (isSelected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(22.dp),
                        )
                        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            Text(
                                candidate.path,
                                style = MaterialTheme.typography.bodyMedium,
                                fontWeight = FontWeight.SemiBold,
                            )
                            if (candidate.hasBackup) {
                                val modified = candidate.modifiedTime?.let { raw ->
                                    runCatching { fmt.format(Instant.parse(raw)) }.getOrNull()
                                }
                                val details = listOfNotNull(
                                    modified?.let { strings.driveChoiceModifiedFmt.format(it) },
                                    candidate.size?.let { strings.driveChoiceSizeFmt.format(formatBackupSize(it)) },
                                ).joinToString(" · ")
                                if (details.isNotBlank()) {
                                    Text(
                                        details,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                            } else {
                                Text(
                                    strings.driveChoiceEmptyFolder,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        }
                    }
                }
            }
        },
        actions = {
            LiquidDialogActions(
                actions = listOf(
                    LiquidDialogAction(
                        label = strings.driveChoiceUseSelected,
                        onClick = {
                            if (selected != null) vm.chooseDriveBackupCandidate(selected)
                            else vm.dismissDriveBackupChoice()
                        },
                        isPrimary = true,
                        enabled = selected != null && !picking && !busy,
                    ),
                    LiquidDialogAction(
                        label = strings.driveChoicePickOther,
                        onClick = { startPicker() },
                        enabled = !picking && !busy,
                    ),
                    LiquidDialogAction(
                        label = strings.driveChoiceCreateDefault,
                        onClick = { vm.createDefaultDriveFolderFromChoice() },
                        enabled = !picking && !busy,
                    ),
                ),
                backdrop = surfaceBackdrop,
            )
        },
    )
}

private fun formatBackupSize(bytes: Long): String = when {
    bytes >= 1_000_000 -> String.format(Locale.US, "%.1f MB", bytes / 1_000_000.0)
    bytes >= 1_000 -> String.format(Locale.US, "%.1f kB", bytes / 1_000.0)
    else -> "$bytes B"
}
