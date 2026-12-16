package xyz.mp3martin.defakto.ui.components

import android.content.Intent
import android.net.Uri
import android.os.PowerManager
import android.provider.Settings
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.height
import androidx.compose.ui.layout.layout
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.ChevronLeft
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material.icons.filled.NotificationsActive
import androidx.compose.material.icons.filled.NotificationsOff
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.ProvideTextStyle
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.contentColorFor
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.zIndex
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.core.app.NotificationManagerCompat
import android.Manifest
import android.app.Activity
import android.content.pm.PackageManager
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.mutableIntStateOf
import androidx.core.app.ActivityCompat
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import xyz.mp3martin.defakto.ui.AppViewModel
import com.kyant.backdrop.Backdrop
import kotlin.math.roundToInt
import com.kyant.backdrop.drawPlainBackdrop
import xyz.mp3martin.defakto.data.remote.AresClient
import xyz.mp3martin.defakto.ui.components.liquid.LiquidButton
import xyz.mp3martin.defakto.ui.components.liquid.LiquidChip
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.style.TextAlign
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.YearMonth
import java.time.format.TextStyle
import java.util.Locale
import xyz.mp3martin.defakto.ui.components.liquid.LiquidDialog
import xyz.mp3martin.defakto.ui.components.liquid.LiquidDialogActions
import xyz.mp3martin.defakto.ui.components.liquid.LiquidIconButton
import xyz.mp3martin.defakto.ui.components.liquid.LiquidTopBarIconButton

const val PRIVACY_POLICY_URL = "https://mp3martin.github.io/Defakto/#privacy"

/** Privacy Policy button used in the Google Drive tab. */
@Composable
fun PrivacyPolicyButton(modifier: Modifier = Modifier) {
    val uriHandler = LocalUriHandler.current
    val strings = xyz.mp3martin.defakto.domain.appStrings()
    TextButton(
        onClick = { uriHandler.openUri(PRIVACY_POLICY_URL) },
        modifier = modifier,
    ) {
        Text(strings.drivePrivacyPolicyLink, style = MaterialTheme.typography.bodySmall)
    }
}

@Composable
fun LabeledField(
    value: String,
    onChange: (String) -> Unit,
    label: String,
    modifier: Modifier = Modifier,
    singleLine: Boolean = true,
    minLines: Int = 1,
    keyboard: KeyboardType = KeyboardType.Text,
    placeholder: String = "",
    supporting: String? = null,
    isError: Boolean = false,
    onDone: (() -> Unit)? = null,
    onFocusLost: (() -> Unit)? = null,
) {
    OutlinedTextField(
        value = value,
        onValueChange = onChange,
        label = { Text(label) },
        placeholder = if (placeholder.isNotEmpty()) ({ Text(placeholder) }) else null,
        supportingText = supporting?.let { { Text(it) } },
        isError = isError,
        singleLine = singleLine,
        minLines = minLines,
        keyboardOptions = KeyboardOptions(
            keyboardType = keyboard,
            imeAction = if (onDone != null) ImeAction.Done else ImeAction.Default,
        ),
        keyboardActions = if (onDone != null) KeyboardActions(onDone = { onDone() }) else KeyboardActions.Default,
        modifier = modifier.fillMaxWidth().heightIn(min = if (singleLine) 56.dp else 0.dp)
            .then(
                if (onFocusLost != null) Modifier.onFocusChanged { if (!it.isFocused) onFocusLost() }
                else Modifier
            ),
    )
}

/**
 * One-tap registry note presets shown below the register note field in the
 * company form and the onboarding wizard. Selecting a preset fills the
 * standard OSVČ / s.r.o. invoice note text; the clear chip appears only
 * while the field is non-empty.
 */
@Composable
fun RegisterNotePresetChips(
    backdrop: Backdrop,
    currentNote: String,
    onSelect: (String) -> Unit,
) {
    val strings = xyz.mp3martin.defakto.domain.appStrings()
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        LiquidChip(
            selected = currentNote == AresClient.OSVC_REGISTER_NOTE,
            onClick = { onSelect(AresClient.OSVC_REGISTER_NOTE) },
            label = "OSVČ",
            backdrop = backdrop,
        )
        LiquidChip(
            selected = currentNote == AresClient.SRO_REGISTER_NOTE,
            onClick = { onSelect(AresClient.SRO_REGISTER_NOTE) },
            label = "s.r.o.",
            backdrop = backdrop,
        )
        if (currentNote.isNotBlank()) {
            LiquidChip(
                selected = false,
                onClick = { onSelect("") },
                label = strings.clearWord,
                backdrop = backdrop,
            )
        }
    }
}

private fun notificationsEnabledNow(context: android.content.Context): Boolean =
    NotificationManagerCompat.from(context).areNotificationsEnabled()

private fun notificationsRequestedBefore(context: android.content.Context): Boolean =
    context.getSharedPreferences("notif_prompt", android.content.Context.MODE_PRIVATE)
        .getBoolean("notif_requested", false)

internal fun markNotificationsRequested(context: android.content.Context) {
    context.getSharedPreferences("notif_prompt", android.content.Context.MODE_PRIVATE)
        .edit().putBoolean("notif_requested", true).apply()
}

/**
 * Card surface that does not clip its content to the card shape. Material3
 * Card hard-clips children to its rounded bounds, which cuts LiquidButton's
 * pressed/dragged jelly distortion flat at the card edge; this container
 * draws the same filled-card surface (default container color, card shape,
 * content color, body text style) without any clip, so distorted buttons
 * overflow cleanly past the border.
 */
@Composable
fun UnclippedCard(
    modifier: Modifier = Modifier,
    containerColor: Color = Color.Unspecified,
    content: @Composable ColumnScope.() -> Unit,
) {
    val resolvedColor =
        if (containerColor == Color.Unspecified) CardDefaults.cardColors().containerColor else containerColor
    Box(modifier.background(resolvedColor, CardDefaults.shape)) {
        Column {
            CompositionLocalProvider(LocalContentColor provides contentColorFor(resolvedColor)) {
                ProvideTextStyle(MaterialTheme.typography.bodyLarge) {
                    content()
                }
            }
        }
    }
}

/**
 * Shared gradient scrims used over scrolling content. Centralized here so the
 * main scaffold, editor, and dialogs all fade content the same way.
 */
@Composable
fun TopBarScrim(backdrop: Backdrop, modifier: Modifier = Modifier) {
    val tintTop = MaterialTheme.colorScheme.background.copy(alpha = 0.90f)
    val tintMid = MaterialTheme.colorScheme.background.copy(alpha = 0.65f)
    Box(
        modifier.fillMaxWidth().height(144.dp).zIndex(5f)
            .graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }
            .drawPlainBackdrop(
                backdrop = backdrop,
                shape = { RectangleShape },
                effects = {},
                onDrawSurface = {
                    drawRect(
                        Brush.verticalGradient(
                            colorStops = arrayOf(
                                0f to tintTop,
                                0.5f to tintMid,
                                1f to tintTop.copy(alpha = 0f),
                            ),
                            startY = 0f,
                            endY = size.height,
                        )
                    )
                },
            )
            .drawWithContent {
                drawContent()
                drawRect(
                    Brush.verticalGradient(
                        colorStops = arrayOf(
                            0f to Color.Black,
                            0.45f to Color.Black.copy(alpha = 0.85f),
                            0.75f to Color.Black.copy(alpha = 0.35f),
                            1f to Color.Transparent,
                        ),
                        startY = 0f,
                        endY = size.height,
                    ),
                    blendMode = BlendMode.DstIn,
                )
            }
    )
}

/** Bottom fade so scrolling content dissolves under the floating bottom nav pill. */
@Composable
fun BottomFadeScrim(modifier: Modifier = Modifier) {
    Box(
        modifier.fillMaxWidth().height(128.dp).zIndex(5f).background(
            Brush.verticalGradient(
                listOf(
                    Color.Transparent,
                    MaterialTheme.colorScheme.background.copy(alpha = 0.85f),
                )
            )
        )
    )
}

/** Flat dim behind modal dialogs. */
@Composable
fun DialogDimScrim(modifier: Modifier = Modifier) {
    Box(modifier.background(Color.Black.copy(alpha = 0.32f)))
}


/**
 * Measures the child at its native width (so Material components lay out at
 * full geometry), then scales the reported layout size and placement down
 * to the available width. Visual bounds and touch hit testing scale
 * together with no extra whitespace, so a native-width component like the
 * Material 3 DatePicker fits narrower containers without clipping.
 */
fun Modifier.scaleToFitWidth(nativeWidth: Dp = 360.dp): Modifier = layout { measurable, constraints ->
    val nativePx = nativeWidth.roundToPx()
    val placeable = measurable.measure(
        constraints.copy(minWidth = nativePx, maxWidth = nativePx, minHeight = 0)
    )
    val scale = (constraints.maxWidth.toFloat() / nativePx).coerceAtMost(1f)
    layout((placeable.width * scale).roundToInt(), (placeable.height * scale).roundToInt()) {
        placeable.placeWithLayer(0, 0) {
            scaleX = scale
            scaleY = scale
            transformOrigin = TransformOrigin(0f, 0f)
        }
    }
}

/**
 * Shared floating liquid-glass top bar used by the main scaffold, Settings
 * subpages, and the editor: optional glass back button, bold title with an
 * optional ICO badge, and optional trailing glass actions. Sits on zIndex 10
 * above scrolling content (zIndex 0).
 */
@Composable
fun LiquidTopBar(
    title: String,
    backdrop: Backdrop,
    modifier: Modifier = Modifier,
    onBack: (() -> Unit)? = null,
    badge: String? = null,
    actions: (@Composable () -> Unit)? = null,
) {
    val strings = xyz.mp3martin.defakto.domain.appStrings()
    // 64.dp row below the status bar, matching the historical TopAppBar height
    // so the back/action circles and title share one centerline.
    Row(
        modifier.fillMaxWidth().zIndex(10f)
            .padding(top = WindowInsets.statusBars.asPaddingValues().calculateTopPadding())
            .height(64.dp)
            .padding(start = 16.dp, end = if (actions != null) 8.dp else 16.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        if (onBack != null) {
            LiquidTopBarIconButton(onClick = onBack, backdrop = backdrop) {
                Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = strings.backWord, tint = MaterialTheme.colorScheme.onSurface)
            }
        }
        Row(
            modifier = Modifier.weight(1f),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            // Light mode only: a faint shadow lifts the dark title over cards.
            Text(
                title,
                style = MaterialTheme.typography.titleLarge.copy(
                    fontWeight = FontWeight.Bold,
                    shadow = if (MaterialTheme.colorScheme.background.luminance() >= 0.5f) {
                        Shadow(color = Color.Black.copy(alpha = 0.15f), offset = Offset(0f, 1.5f), blurRadius = 4f)
                    } else {
                        null
                    }
                ),
                maxLines = 1,
            )
            if (!badge.isNullOrBlank()) {
                Box(
                    modifier = Modifier.clip(RoundedCornerShape(50))
                        .background(MaterialTheme.colorScheme.surfaceVariant)
                        .padding(horizontal = 8.dp, vertical = 3.dp)
                ) {
                    Text(badge, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }
        if (actions != null) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                actions()
            }
        }
    }
}


/**
 * Primary "turn on notifications" button. Launches the system permission dialog when a
 * rationale can be shown (or the permission was never requested yet); once Android has
 * permanently blocked the in-app popup, opens the app notification settings instead.
 */
@Composable
fun EnableNotificationsButton(vm: AppViewModel, backdrop: Backdrop, onEvaluated: () -> Unit = {}, modifier: Modifier = Modifier, label: String? = null) {
    val strings = xyz.mp3martin.defakto.domain.appStrings()
    val context = LocalContext.current
    var requestedBefore by remember { mutableStateOf(notificationsRequestedBefore(context)) }
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        requestedBefore = true
        vm.onNotificationPermissionResult(granted)
        onEvaluated()
    }
    LiquidButton(
        onClick = {
            if (notificationsEnabledNow(context)) {
                onEvaluated()
                return@LiquidButton
            }
            val activity = context as? Activity
            val rationale = activity?.let {
                ActivityCompat.shouldShowRequestPermissionRationale(it, Manifest.permission.POST_NOTIFICATIONS)
            } ?: false
            if (Build.VERSION.SDK_INT >= 33 &&
                ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED &&
                (rationale || !requestedBefore)
            ) {
                markNotificationsRequested(context)
                requestedBefore = true
                launcher.launch(Manifest.permission.POST_NOTIFICATIONS)
            } else {
                val intent = Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).apply {
                    putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName)
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                }
                try {
                    context.startActivity(intent)
                } catch (e: Exception) {
                    android.util.Log.e("DefaktoNotif", "Could not open app notification settings: ${e.message}", e)
                }
                onEvaluated()
            }
        },
        backdrop = backdrop,
        modifier = modifier,
        tint = MaterialTheme.colorScheme.primary,
    ) { Text(label ?: strings.notifEnableButton, color = MaterialTheme.colorScheme.onPrimary) }
}

/** True when the notifications recovery card below would render. */
@Composable
fun notificationsRecoveryVisible(vm: AppViewModel): Boolean {
    val settings by vm.settings.collectAsState()
    val s = settings ?: return false
    if (!s.remindersEnabled) return false
    if (s.notifPromptDismissedForever) return false
    if (System.currentTimeMillis() < s.notifPromptSnoozedUntil) return false
    val denied by vm.notificationPromptDenied.collectAsState()
    if (!denied) return false
    val notifEnabled by vm.notificationsEnabled.collectAsState()
    return !notifEnabled
}

/**
 * Recovery card shown when reminders are enabled in the app but system notifications are
 * off, unless the user snoozed it for 7 days or dismissed it forever. Renders nothing otherwise.
 */
@Composable
fun NotificationsRecoveryCard(vm: AppViewModel, backdrop: Backdrop) {
    val strings = xyz.mp3martin.defakto.domain.appStrings()
    if (!notificationsRecoveryVisible(vm)) return
    UnclippedCard(
        modifier = Modifier.fillMaxWidth(),
        containerColor = MaterialTheme.colorScheme.errorContainer,
    ) {
        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Icon(Icons.Filled.NotificationsOff, contentDescription = null, tint = MaterialTheme.colorScheme.error)
                Text(strings.notifCardTitle, fontWeight = FontWeight.Bold)
            }
            Text(strings.notifCardBody, style = MaterialTheme.typography.bodySmall)
            EnableNotificationsButton(vm = vm, backdrop = backdrop, onEvaluated = { vm.refreshSystemStates() }, modifier = Modifier.fillMaxWidth())
            Row(
                horizontalArrangement = Arrangement.End,
                modifier = Modifier.fillMaxWidth(),
            ) {
                TextButton(onClick = { vm.snoozeNotificationPrompt() }) { Text(strings.notifSnoozeButton) }
                TextButton(onClick = { vm.dismissNotificationPromptForever() }) { Text(strings.notifDismissButton) }
            }
        }
    }
}

/**
 * Warning row for the tax params screen in Settings. Hidden entirely while Android
 * system notifications are allowed; shown only when app reminders are on but
 * system notifications are blocked.
 */
@Composable
fun NotificationStatusRow(vm: AppViewModel, backdrop: Backdrop) {
    val strings = xyz.mp3martin.defakto.domain.appStrings()
    val settings by vm.settings.collectAsState()
    val notifEnabled by vm.notificationsEnabled.collectAsState()
    if (notifEnabled) return
    if (settings?.remindersEnabled != true) return
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Icon(
            Icons.Filled.NotificationsOff,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.error,
        )
        Text(
            strings.notifStatusOff,
            modifier = Modifier.weight(1f),
        )
        EnableNotificationsButton(vm = vm, backdrop = backdrop, onEvaluated = { vm.refreshSystemStates() }, label = strings.openSettings)
    }
}

