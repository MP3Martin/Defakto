package xyz.mp3martin.defakto.ui.components

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.kyant.backdrop.Backdrop
import xyz.mp3martin.defakto.domain.appStrings
import xyz.mp3martin.defakto.ui.AppViewModel
import xyz.mp3martin.defakto.ui.UpdateUiState
import xyz.mp3martin.defakto.ui.components.liquid.LiquidDialog
import xyz.mp3martin.defakto.ui.components.liquid.LiquidDialogActions
import kotlin.math.roundToInt

/** Liquid Glass prompt for a newer GitHub Release with download progress and install actions. */
@Composable
fun UpdateDialog(
    vm: AppViewModel,
    state: UpdateUiState,
    backdrop: Backdrop,
) {
    val release = state.release ?: return
    val strings = appStrings()
    val context = LocalContext.current
    val activity = remember(context) { context.findActivity() }
    val percent = (state.progress * 100f).roundToInt().coerceIn(0, 100)

    LiquidDialog(
        visible = state.dialogVisible,
        backdrop = backdrop,
        onDismissRequest = { vm.dismissUpdateDialog() },
        title = strings.updateTitle,
        content = {
            Text(
                strings.updateVersionFmt.format(release.tag),
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onSurface,
            )
            if (release.changelog.isNotBlank()) {
                Spacer(Modifier.height(10.dp))
                Text(
                    strings.updateChangelogTitle,
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Spacer(Modifier.height(4.dp))
                Column(
                    Modifier
                        .heightIn(max = 180.dp)
                        .verticalScroll(rememberScrollState())
                ) {
                    Text(
                        release.changelog,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            if (state.downloading || state.progress > 0f) {
                Spacer(Modifier.height(14.dp))
                LinearProgressIndicator(
                    progress = { state.progress },
                    modifier = Modifier.fillMaxWidth(),
                )
                Spacer(Modifier.height(6.dp))
                Text(
                    strings.updateDownloadingFmt.format(percent),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            state.error?.let { error ->
                Spacer(Modifier.height(10.dp))
                Text(
                    strings.updateDownloadFailedFmt.format(error),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.error,
                )
            }
        },
        actions = {
            LiquidDialogActions(
                primaryLabel = strings.updateNow,
                onPrimary = { activity?.let { vm.startUpdateDownload(it) } },
                backdrop = surfaceBackdrop,
                secondaryLabel = strings.updateLater,
                onSecondary = { vm.dismissUpdateDialog() },
                primaryEnabled = !state.downloading && activity != null,
            )
        },
    )
}

private fun Context.findActivity(): Activity? {
    var current: Context? = this
    while (current is ContextWrapper && current !is Activity) current = current.baseContext
    return current as? Activity
}
