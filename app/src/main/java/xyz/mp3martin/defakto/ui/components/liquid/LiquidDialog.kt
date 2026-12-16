package xyz.mp3martin.defakto.ui.components.liquid

import xyz.mp3martin.defakto.ui.components.DialogDimScrim

// Reusable iOS 26 style liquid glass dialogs (DRY primitives): an overlay panel
// over an animated dim scrim, sampling the live backdrop behind it with real
// glass blur and rim highlight, plus the standard capsule button footer.
// No screen should build its own dialog layout, scrim, or button row.

import android.os.Build
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutLinearInEasing
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.view.Window
import androidx.core.view.WindowCompat
import com.kyant.backdrop.Backdrop
import com.kyant.backdrop.backdrops.layerBackdrop
import com.kyant.backdrop.backdrops.rememberLayerBackdrop
import com.kyant.backdrop.drawBackdrop
import com.kyant.backdrop.effects.blur
import com.kyant.backdrop.effects.lens
import com.kyant.backdrop.effects.vibrancy
import com.kyant.backdrop.highlight.Highlight
import com.kyant.backdrop.shadow.Shadow
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

/**
 * Standard iOS 26 capsule button footer.
 * One action: a single full-width capsule. Two actions: equal-width side-by-side
 * capsules with a 10.dp gap, clear glass secondary on the left and tinted
 * prominent primary on the right, unless either label is long (> 14 chars,
 * e.g. Czech "Obnovit z Google Disku"), in which case they stack vertically
 * full-width so neither wraps or clips. All buttons are 46.dp tall.
 */
@Composable
fun LiquidDialogActions(
    primaryLabel: String,
    onPrimary: () -> Unit,
    backdrop: Backdrop,
    modifier: Modifier = Modifier,
    secondaryLabel: String? = null,
    onSecondary: (() -> Unit)? = null,
    primaryEnabled: Boolean = true,
    primaryTint: Color = MaterialTheme.colorScheme.primary,
    primaryContentColor: Color = MaterialTheme.colorScheme.onPrimary,
) {
    if (secondaryLabel != null && onSecondary != null) {
        val stackVertically = primaryLabel.length > 14 || secondaryLabel.length > 14
        if (stackVertically) {
            Column(modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                LiquidButton(
                    onClick = onSecondary,
                    backdrop = backdrop,
                    modifier = Modifier.fillMaxWidth().height(46.dp),
                ) { Text(secondaryLabel, maxLines = 1, softWrap = false) }
                LiquidButton(
                    onClick = { if (primaryEnabled) onPrimary() },
                    backdrop = backdrop,
                    modifier = Modifier.fillMaxWidth().height(46.dp),
                    tint = primaryTint,
                    enabled = primaryEnabled,
                ) {
                    Text(
                        primaryLabel,
                        color = if (primaryEnabled) primaryContentColor else MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.38f),
                        maxLines = 1,
                        softWrap = false,
                    )
                }
            }
        } else {
        Row(modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            LiquidButton(
                onClick = onSecondary,
                backdrop = backdrop,
                modifier = Modifier.weight(1f).height(46.dp),
            ) { Text(secondaryLabel, maxLines = 1, softWrap = false) }
            LiquidButton(
                onClick = { if (primaryEnabled) onPrimary() },
                backdrop = backdrop,
                modifier = Modifier.weight(1f).height(46.dp),
                tint = primaryTint,
                enabled = primaryEnabled,
            ) {
                Text(
                    primaryLabel,
                    color = if (primaryEnabled) primaryContentColor else MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.38f),
                    maxLines = 1,
                    softWrap = false,
                )
            }
        }
        }
    } else {
        LiquidButton(
            onClick = { if (primaryEnabled) onPrimary() },
            backdrop = backdrop,
            modifier = modifier.fillMaxWidth().height(46.dp),
            tint = primaryTint,
            enabled = primaryEnabled,
        ) {
            Text(
                primaryLabel,
                color = if (primaryEnabled) primaryContentColor else MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.38f),
                maxLines = 1,
                softWrap = false,
            )
        }
    }
}

data class LiquidDialogAction(
    val label: String,
    val onClick: () -> Unit,
    val isPrimary: Boolean = false,
    val enabled: Boolean = true,
)

/**
 * Multi-action footer. More than two actions stack vertically as full-width
 * capsules (8.dp gap); one or two actions stay in the horizontal row.
 */
@Composable
fun LiquidDialogActions(
    actions: List<LiquidDialogAction>,
    backdrop: Backdrop,
    modifier: Modifier = Modifier,
    primaryTint: Color = MaterialTheme.colorScheme.primary,
    primaryContentColor: Color = MaterialTheme.colorScheme.onPrimary,
) {
    when {
        actions.size > 2 -> {
            Column(modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                actions.forEach { action ->
                    val contentColor = if (action.isPrimary) {
                        if (action.enabled) primaryContentColor
                        else MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.38f)
                    } else {
                        androidx.compose.material3.LocalContentColor.current
                    }
                    LiquidButton(
                        onClick = { if (action.enabled) action.onClick() },
                        backdrop = backdrop,
                        modifier = Modifier.fillMaxWidth().height(46.dp),
                        tint = if (action.isPrimary) primaryTint else Color.Unspecified,
                        enabled = action.enabled,
                    ) {
                        Text(action.label, color = contentColor, maxLines = 1, softWrap = false)
                    }
                }
            }
        }
        actions.size == 2 -> {
            Row(modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                actions.forEach { action ->
                    val contentColor = if (action.isPrimary) {
                        if (action.enabled) primaryContentColor
                        else MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.38f)
                    } else {
                        androidx.compose.material3.LocalContentColor.current
                    }
                    LiquidButton(
                        onClick = { if (action.enabled) action.onClick() },
                        backdrop = backdrop,
                        modifier = Modifier.weight(1f).height(46.dp),
                        tint = if (action.isPrimary) primaryTint else Color.Unspecified,
                        enabled = action.enabled,
                    ) {
                        Text(action.label, color = contentColor, maxLines = 1, softWrap = false)
                    }
                }
            }
        }
        actions.size == 1 -> {
            val action = actions.first()
            val contentColor = if (action.isPrimary) {
                if (action.enabled) primaryContentColor
                else MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.38f)
            } else {
                androidx.compose.material3.LocalContentColor.current
            }
            LiquidButton(
                onClick = { if (action.enabled) action.onClick() },
                backdrop = backdrop,
                modifier = modifier.fillMaxWidth().height(46.dp),
                tint = if (action.isPrimary) primaryTint else Color.Unspecified,
                enabled = action.enabled,
            ) {
                Text(action.label, color = contentColor, maxLines = 1, softWrap = false)
            }
        }
    }
}

/** The recorded dialog-surface backdrop, available to dialog content. */
val LocalDialogBackdrop = staticCompositionLocalOf<Backdrop?> { null }

/** Receiver for [LiquidDialog] actions: [requestDismiss] runs the animated close. */
class LiquidDialogScope(val requestDismiss: () -> Unit, val surfaceBackdrop: Backdrop)

/**
 * Base liquid glass modal: overlay panel (28.dp continuous corners, 20.dp padding,
 * left-aligned 18.sp SemiBold title, left-aligned body, 18.dp above the footer)
 * over an animated dim scrim, sampling [backdrop] with real blur and rim
 * highlight. Animates in over 180ms (fade and scale 0.95 to 1). Any dismissal (scrim
 * tap, system Back, [LiquidDialogScope.requestDismiss] from actions, or the
 * caller flipping [visible] to false) plays a 160ms fade/scale-out and then
 * invokes [onDismissRequest]. Compose it unconditionally and drive it with
 * [visible] so the exit animation can play.
 */
@Composable
fun LiquidDialog(
    visible: Boolean,
    backdrop: Backdrop,
    onDismissRequest: () -> Unit,
    title: String,
    modifier: Modifier = Modifier,
    contentHorizontalPadding: Dp = 20.dp,
    content: @Composable ColumnScope.() -> Unit,
    actions: @Composable LiquidDialogScope.() -> Unit,
) {
    var popupVisible by remember { mutableStateOf(visible) }
    var isClosing by remember { mutableStateOf(false) }
    var closeJob by remember { mutableStateOf<Job?>(null) }
    val closeProgress = remember { Animatable(0f) }
    val openProgress = remember { Animatable(0f) }
    val scope = rememberCoroutineScope()
    // Records the blurred dialog surface itself (Layer 1 below) so
    // buttons in Layer 2 refract it instead of the raw background.
    val dialogBackdrop = rememberLayerBackdrop()

    fun requestDismiss() {
        if (isClosing || !popupVisible) return
        isClosing = true
        closeJob = scope.launch {
            closeProgress.animateTo(1f, tween(160, easing = FastOutLinearInEasing))
            onDismissRequest()
            popupVisible = false
            isClosing = false
            closeProgress.snapTo(0f)
        }
    }

    LaunchedEffect(visible) {
        if (visible) {
            closeJob?.cancel()
            isClosing = false
            closeProgress.snapTo(0f)
            if (!popupVisible) openProgress.snapTo(0f)
            popupVisible = true
            openProgress.animateTo(1f, tween(180, easing = FastOutSlowInEasing))
        } else if (popupVisible && !isClosing) {
            requestDismiss()
        }
    }
    if (!popupVisible) return

    val panelTint = MaterialTheme.colorScheme.surface.copy(alpha = 0.78f)
    val chromeHorizontalPadding = (20.dp - contentHorizontalPadding).coerceAtLeast(0.dp)
    val dialogScope = LiquidDialogScope(requestDismiss = { requestDismiss() }, surfaceBackdrop = dialogBackdrop)
    Dialog(
        onDismissRequest = { requestDismiss() },
        properties = DialogProperties(
            usePlatformDefaultWidth = false,
            decorFitsSystemWindows = false,
            dismissOnClickOutside = false,
        ),
    ) {
        val dialogWindow = rememberDialogWindow()
        SideEffect { WindowCompat.setDecorFitsSystemWindows(dialogWindow, false) }
        BackHandler(enabled = !isClosing) { requestDismiss() }
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            DialogDimScrim(
                Modifier.fillMaxSize()
                    .graphicsLayer { alpha = openProgress.value * (1f - closeProgress.value) }
                    .clickable(interactionSource = null, indication = null) { requestDismiss() }
            )
            Box(
                modifier
                    .padding(horizontal = 24.dp)
                    .widthIn(max = 340.dp)
                    .graphicsLayer {
                        alpha = openProgress.value * (1f - closeProgress.value)
                        val s = (0.95f + 0.05f * openProgress.value) * (1f - 0.06f * closeProgress.value)
                        scaleX = s
                        scaleY = s
                    }
            ) {
                // Layer 1: dialog glass surface. Samples the activity backdrop,
                // then records its own blurred result into dialogBackdrop. No
                // clip: drawBackdrop's shape rounds the surface, and footer
                // buttons must be able to distort past the panel edge.
                Box(
                    Modifier.matchParentSize()
                        .drawBackdrop(
                            backdrop = backdrop,
                            shape = { RoundedCornerShape(28.dp) },
                            effects = {
                                vibrancy()
                                if (Build.VERSION.SDK_INT >= 31) blur(10.dp.toPx())
                                if (Build.VERSION.SDK_INT >= 33) lens(16.dp.toPx(), 20.dp.toPx())
                            },
                            highlight = { Highlight.Default.copy(alpha = 0.7f) },
                            shadow = { Shadow(alpha = 0.2f) },
                            onDrawSurface = { drawRect(panelTint) },
                        )
                        .layerBackdrop(dialogBackdrop)
                )
                // Layer 2: title, body, and actions above the recorded surface.
                Column(
                    Modifier.fillMaxWidth()
                        .clickable(interactionSource = null, indication = null) { }
                        .padding(horizontal = contentHorizontalPadding, vertical = 20.dp),
                ) {
                    Text(
                        title,
                        modifier = Modifier.padding(horizontal = chromeHorizontalPadding),
                        fontSize = 18.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                    Spacer(Modifier.height(8.dp))
                    CompositionLocalProvider(LocalDialogBackdrop provides dialogBackdrop) {
                        content()
                    }
                    Spacer(Modifier.height(18.dp))
                    Box(Modifier.padding(horizontal = chromeHorizontalPadding)) {
                        with(dialogScope) { actions() }
                    }
                }
            }
        }
    }
}


/** Unwraps the hosting Activity window from the dialog view context. */
@Composable
private fun rememberDialogWindow(): Window {
    val view = LocalView.current
    return remember(view) {
        var ctx: Context = view.context
        while (ctx is ContextWrapper && ctx !is Activity) ctx = ctx.baseContext
        (ctx as Activity).window
    }
}

/**
 * Single-button informational alert over [LiquidDialog] + [LiquidDialogActions].
 * Pass either [body] text or a scrollable [content] lambda.
 */
@Composable
fun LiquidInfoDialog(
    visible: Boolean,
    backdrop: Backdrop,
    title: String,
    dismissLabel: String,
    onDismiss: () -> Unit,
    body: String? = null,
    content: (@Composable () -> Unit)? = null,
) {
    LiquidDialog(
        visible = visible,
        backdrop = backdrop,
        onDismissRequest = onDismiss,
        title = title,
        content = {
            Column(modifier = Modifier.heightIn(max = 380.dp).verticalScroll(rememberScrollState())) {
                if (content != null) {
                    content()
                } else {
                    Text(
                        body.orEmpty(),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        },
        actions = {
            LiquidDialogActions(primaryLabel = dismissLabel, onPrimary = { requestDismiss() }, backdrop = surfaceBackdrop)
        },
    )
}
