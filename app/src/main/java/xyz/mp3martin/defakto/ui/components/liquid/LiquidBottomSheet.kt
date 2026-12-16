package xyz.mp3martin.defakto.ui.components.liquid

// In-window liquid glass bottom sheet. Mirrors LiquidDialog's glass surface
// (vibrancy + blur + lens + rim highlight, panel tint, recorded surface for
// child controls) but anchors to the bottom of the current window instead of
// opening a separate Dialog window, so the screen's LayerBackdrop stays live.

import android.os.Build
import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutLinearInEasing
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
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
import xyz.mp3martin.defakto.ui.components.DialogDimScrim

/** Receiver for [LiquidBottomSheet] content: recorded glass surface and animated dismiss. */
class LiquidBottomSheetScope(val requestDismiss: () -> Unit, val surfaceBackdrop: Backdrop)

/**
 * In-window liquid glass slide-up sheet over an animated dim scrim. Samples
 * [backdrop] (the activity's recorded content layer) with Live blur/refraction,
 * 28.dp top corner radius and the same edge highlight as [LiquidDialog].
 * Slides up over 180ms; dismisses via scrim tap, system Back, the drag handle
 * (swipe down past 96.dp) or caller flipping [visible] to false, animating out
 * over 160ms before invoking [onDismissRequest]. Compose it as an overlay
 * sibling of the recorded screen content (not inside the recorded subtree).
 */
@Composable
fun LiquidBottomSheet(
    visible: Boolean,
    backdrop: Backdrop,
    onDismissRequest: () -> Unit,
    modifier: Modifier = Modifier,
    content: @Composable ColumnScope.(LiquidBottomSheetScope) -> Unit,
) {
    var popupVisible by remember { mutableStateOf(visible) }
    var isClosing by remember { mutableStateOf(false) }
    var closeJob by remember { mutableStateOf<Job?>(null) }
    var settleJob by remember { mutableStateOf<Job?>(null) }
    val closeProgress = remember { Animatable(0f) }
    val openProgress = remember { Animatable(0f) }
    val scope = rememberCoroutineScope()
    // Records the blurred sheet surface itself (Layer 1 below) so child
    // controls in Layer 2 refract the sheet glass, not the raw background.
    val sheetBackdrop = rememberLayerBackdrop()

    var sheetHeightPx by remember { mutableIntStateOf(0) }
    var dragOffsetPx by remember { mutableFloatStateOf(0f) }
    var closeStartOffsetPx by remember { mutableFloatStateOf(0f) }
    val dismissThresholdPx = with(LocalDensity.current) { 96.dp.toPx() }

    fun springBackDrag() {
        settleJob?.cancel()
        settleJob = scope.launch {
            val anim = Animatable(dragOffsetPx)
            anim.animateTo(0f, tween(180, easing = FastOutSlowInEasing)) { dragOffsetPx = anim.value }
        }
    }

    fun requestDismiss(fromDragOffset: Float = 0f) {
        if (isClosing || !popupVisible) return
        isClosing = true
        settleJob?.cancel()
        dragOffsetPx = 0f
        closeStartOffsetPx = fromDragOffset.coerceAtLeast(0f)
        closeJob = scope.launch {
            closeProgress.animateTo(1f, tween(160, easing = FastOutLinearInEasing))
            onDismissRequest()
            popupVisible = false
            isClosing = false
            closeProgress.snapTo(0f)
            closeStartOffsetPx = 0f
        }
    }

    LaunchedEffect(visible) {
        if (visible) {
            closeJob?.cancel()
            settleJob?.cancel()
            isClosing = false
            closeProgress.snapTo(0f)
            dragOffsetPx = 0f
            closeStartOffsetPx = 0f
            if (!popupVisible) openProgress.snapTo(0f)
            popupVisible = true
            openProgress.animateTo(1f, tween(180, easing = FastOutSlowInEasing))
        } else if (popupVisible && !isClosing) {
            requestDismiss()
        }
    }
    if (!popupVisible) return

    val panelTint = MaterialTheme.colorScheme.surface.copy(alpha = 0.78f)
    val sheetScope = LiquidBottomSheetScope(
        requestDismiss = { requestDismiss() },
        surfaceBackdrop = sheetBackdrop,
    )
    BackHandler(enabled = !isClosing) { requestDismiss() }
    BoxWithConstraints(modifier.fillMaxSize().zIndex(20f)) {
        val maxSheetHeight = maxHeight * 0.92f
        Box(
            Modifier.matchParentSize()
                .graphicsLayer { alpha = openProgress.value * (1f - closeProgress.value) }
                .clickable(interactionSource = null, indication = null) { requestDismiss() }
        ) {
            DialogDimScrim(Modifier.fillMaxSize())
        }
        Box(
            Modifier.align(Alignment.BottomCenter).fillMaxWidth()
                .heightIn(max = maxSheetHeight)
                .onSizeChanged { sheetHeightPx = it.height }
                .graphicsLayer {
                    translationY = (1f - openProgress.value) * sheetHeightPx +
                        closeProgress.value * sheetHeightPx +
                        (1f - closeProgress.value) * closeStartOffsetPx +
                        dragOffsetPx
                }
        ) {
            // Layer 1: same glass surface as LiquidDialog (top corners 28.dp,
            // vibrancy + blur 10.dp + lens 16/20 dp, highlight 0.7, shadow 0.2),
            // recorded into sheetBackdrop for Layer 2 controls.
            Box(
                Modifier.matchParentSize()
                    .drawBackdrop(
                        backdrop = backdrop,
                        shape = { RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp) },
                        effects = {
                            vibrancy()
                            if (Build.VERSION.SDK_INT >= 31) blur(10.dp.toPx())
                            if (Build.VERSION.SDK_INT >= 33) lens(16.dp.toPx(), 20.dp.toPx())
                        },
                        highlight = { Highlight.Default.copy(alpha = 0.7f) },
                        shadow = { Shadow(alpha = 0.2f) },
                        onDrawSurface = { drawRect(panelTint) },
                    )
                    .layerBackdrop(sheetBackdrop)
            )
            // Layer 2: drag handle and scrolling content above the surface.
            Column(
                Modifier.fillMaxWidth()
                    .clickable(interactionSource = null, indication = null) { }
            ) {
                Box(
                    Modifier.fillMaxWidth().height(28.dp)
                        .pointerInput(Unit) {
                            detectVerticalDragGestures(
                                onDragStart = { settleJob?.cancel() },
                                onVerticalDrag = { change, dragAmount ->
                                    change.consume()
                                    dragOffsetPx = (dragOffsetPx + dragAmount).coerceAtLeast(0f)
                                },
                                onDragEnd = {
                                    if (dragOffsetPx > dismissThresholdPx) {
                                        requestDismiss(fromDragOffset = dragOffsetPx)
                                    } else {
                                        springBackDrag()
                                    }
                                },
                                onDragCancel = { springBackDrag() },
                            )
                        },
                    contentAlignment = Alignment.Center,
                ) {
                    Box(
                        Modifier.size(width = 32.dp, height = 4.dp)
                            .clip(RoundedCornerShape(50))
                            .background(MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.45f))
                    )
                }
                Column(
                    Modifier.fillMaxWidth()
                        .verticalScroll(rememberScrollState())
                        .navigationBarsPadding(),
                ) {
                    content(sheetScope)
                }
            }
        }
    }
}
