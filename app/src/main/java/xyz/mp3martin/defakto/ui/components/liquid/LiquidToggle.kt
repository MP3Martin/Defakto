package xyz.mp3martin.defakto.ui.components.liquid

import xyz.mp3martin.defakto.ui.theme.LocalAppColors

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.wrapContentSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.LocalViewConfiguration
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.util.fastCoerceIn
import androidx.compose.ui.util.lerp
import com.kyant.backdrop.Backdrop
import com.kyant.backdrop.backdrops.layerBackdrop
import com.kyant.backdrop.backdrops.rememberBackdrop
import com.kyant.backdrop.backdrops.rememberCombinedBackdrop
import com.kyant.backdrop.backdrops.rememberLayerBackdrop
import com.kyant.backdrop.drawBackdrop
import com.kyant.backdrop.effects.blur
import com.kyant.backdrop.effects.lens
import com.kyant.backdrop.highlight.Highlight
import com.kyant.backdrop.shadow.InnerShadow
import com.kyant.backdrop.shadow.Shadow
import com.kyant.shapes.Capsule
import kotlinx.coroutines.flow.collectLatest
import kotlin.math.abs

@Composable
fun LiquidToggle(
    selected: () -> Boolean,
    onSelect: (Boolean) -> Unit,
    backdrop: Backdrop,
    modifier: Modifier = Modifier
) {
    val accentColor = LocalAppColors.current.selectedAccent
    val trackColor = LocalAppColors.current.disabledTrack

    val density = LocalDensity.current
    val isLtr = LocalLayoutDirection.current == LayoutDirection.Ltr
    val dragWidth = with(density) { 20f.dp.toPx() }
    val touchSlop = LocalViewConfiguration.current.touchSlop
    val animationScope = rememberCoroutineScope()
    var didDrag by remember { mutableStateOf(false) }
    var fraction by remember { mutableFloatStateOf(if (selected()) 1f else 0f) }
    // Cumulative horizontal travel since pointer-down. Only past touchSlop is
    // the gesture a drag; below it, release toggles like a tap.
    var totalDragX by remember { mutableFloatStateOf(0f) }
    var dragStartFraction by remember { mutableFloatStateOf(fraction) }
    // Callbacks below live in a remember{} block, so they must read the latest
    // lambdas: a captured first-pass `selected` would freeze the tap toggle.
    val selectedState = rememberUpdatedState(selected)
    val onSelectState = rememberUpdatedState(onSelect)
    val dampedDragAnimation = remember(animationScope) {
        DampedDragAnimation(
            animationScope = animationScope,
            initialValue = fraction,
            valueRange = 0f..1f,
            visibilityThreshold = 0.001f,
            initialScale = 1f,
            pressedScale = 1.5f,
            onDragStarted = {
                totalDragX = 0f
                dragStartFraction = fraction
                didDrag = false
            },
            onDragStopped = {
                if (didDrag) {
                    fraction = if (targetValue >= 0.5f) 1f else 0f
                    onSelectState.value(fraction == 1f)
                    didDrag = false
                } else {
                    // Tap (incl. sub-slop jitter): always toggle.
                    fraction = if (selectedState.value()) 0f else 1f
                    onSelectState.value(fraction == 1f)
                }
                totalDragX = 0f
            },
            onDrag = { _, dragAmount ->
                totalDragX += dragAmount.x
                if (!didDrag && abs(totalDragX) > touchSlop) {
                    didDrag = true
                }
                if (didDrag) {
                    val delta = totalDragX / dragWidth
                    fraction =
                        if (isLtr) (dragStartFraction + delta).fastCoerceIn(0f, 1f)
                        else (dragStartFraction - delta).fastCoerceIn(0f, 1f)
                }
            }
        )
    }
    LaunchedEffect(dampedDragAnimation) {
        snapshotFlow { fraction }
            .collectLatest { fraction ->
                dampedDragAnimation.updateValue(fraction)
            }
    }
    LaunchedEffect(selectedState) {
        snapshotFlow { selectedState.value() }
            .collectLatest { isSelected ->
                val target = if (isSelected) 1f else 0f
                if (target != fraction) {
                    fraction = target
                    dampedDragAnimation.animateToValue(target)
                }
            }
    }

    val trackBackdrop = rememberLayerBackdrop()

    Box(
        // Whole 64.dp track plus a 48.dp tall touch target carries the gesture,
        // so tapping anywhere on track or thumb (not just the thumb) toggles.
        modifier
            .semantics {
                role = Role.Switch
            }
            .then(dampedDragAnimation.modifier)
            .size(64f.dp, 48f.dp),
        contentAlignment = Alignment.CenterStart
    ) {
        // Capture-only copy: padded 76x40.dp recording around the 64x28.dp
        // capsule (the pressed 1.5x thumb overhangs the track, so a layer
        // clipped tightly to the capsule would clamp/smear at its edges).
        // The alpha-0 graphics layer wraps the recorder, so the capsule is
        // captured into trackBackdrop for the thumb's refracted pill without
        // drawing an un-refracted duplicate on screen.
        Box(
            Modifier
                .wrapContentSize(unbounded = true, align = Alignment.Center)
                .graphicsLayer { alpha = 0f }
                .size(76f.dp, 40f.dp)
                .layerBackdrop(trackBackdrop)
        ) {
            Box(
                Modifier
                    .align(Alignment.Center)
                    .clip(Capsule())
                    .drawBehind {
                        val fraction = dampedDragAnimation.value
                        drawRect(lerp(trackColor, accentColor, fraction))
                    }
                    .size(64f.dp, 28f.dp)
            )
        }

        // Visible track copy: same capsule drawn on screen, but while pressed
        // the thumb-shaped area is cleared (BlendMode.Clear inside its own
        // graphics layer) so no un-distorted track ghosts through the glass
        // thumb over the refracted inner pill.
        Box(
            Modifier
                // Offscreen layer so BlendMode.Clear below erases only this
                // track copy, never the card surface behind it.
                .graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }
                .clip(Capsule())
                .drawBehind {
                    val fraction = dampedDragAnimation.value
                    drawRect(lerp(trackColor, accentColor, fraction))
                    val progress = dampedDragAnimation.pressProgress
                    if (progress > 0f) {
                        var maskScaleX = dampedDragAnimation.scaleX
                        var maskScaleY = dampedDragAnimation.scaleY
                        val velocity = dampedDragAnimation.velocity / 50f
                        maskScaleX /= 1f - (velocity * 0.75f).fastCoerceIn(-0.2f, 0.2f)
                        maskScaleY *= 1f - (velocity * 0.25f).fastCoerceIn(-0.2f, 0.2f)
                        val centerX =
                            if (isLtr) 22f.dp.toPx() + fraction * dragWidth
                            else size.width - (22f.dp.toPx() + fraction * dragWidth)
                        val maskWidth = 40f.dp.toPx() * maskScaleX
                        val maskHeight = 24f.dp.toPx() * maskScaleY
                        drawRoundRect(
                            color = Color.Transparent,
                            topLeft = Offset(
                                centerX - maskWidth / 2f,
                                size.height / 2f - maskHeight / 2f
                            ),
                            size = Size(maskWidth, maskHeight),
                            cornerRadius = CornerRadius(maskHeight / 2f),
                            blendMode = BlendMode.Clear
                        )
                    }
                }
                .size(64f.dp, 28f.dp)
        )

        Box(
            Modifier
                .graphicsLayer {
                    val fraction = dampedDragAnimation.value
                    val padding = 2f.dp.toPx()
                    translationX =
                        if (isLtr) lerp(padding, padding + dragWidth, fraction)
                        else lerp(-padding, -(padding + dragWidth), fraction)
                }
                .drawBackdrop(
                    backdrop = rememberCombinedBackdrop(
                        backdrop,
                        rememberBackdrop(trackBackdrop) { drawBackdrop ->
                            val progress = dampedDragAnimation.pressProgress
                            val scaleX = lerp(2f / 3f, 0.75f, progress)
                            val scaleY = lerp(0f, 0.75f, progress)
                            scale(scaleX, scaleY) {
                                drawBackdrop()
                            }
                        }
                    ),
                    shape = { Capsule() },
                    effects = {
                        val progress = dampedDragAnimation.pressProgress
                        blur(8f.dp.toPx() * (1f - progress))
                        lens(
                            5f.dp.toPx() * progress,
                            10f.dp.toPx() * progress,
                            chromaticAberration = true
                        )
                    },
                    highlight = {
                        val progress = dampedDragAnimation.pressProgress
                        Highlight.Ambient.copy(
                            width = Highlight.Ambient.width / 1.5f,
                            blurRadius = Highlight.Ambient.blurRadius / 1.5f,
                            alpha = progress
                        )
                    },
                    shadow = {
                        Shadow(
                            radius = 4f.dp,
                            color = Color.Black.copy(alpha = 0.05f)
                        )
                    },
                    innerShadow = {
                        val progress = dampedDragAnimation.pressProgress
                        InnerShadow(
                            radius = 4f.dp * progress,
                            alpha = progress
                        )
                    },
                    layerBlock = {
                        scaleX = dampedDragAnimation.scaleX
                        scaleY = dampedDragAnimation.scaleY
                        val velocity = dampedDragAnimation.velocity / 50f
                        scaleX /= 1f - (velocity * 0.75f).fastCoerceIn(-0.2f, 0.2f)
                        scaleY *= 1f - (velocity * 0.25f).fastCoerceIn(-0.2f, 0.2f)
                    },
                    onDrawSurface = {
                        val progress = dampedDragAnimation.pressProgress
                        drawRect(Color.White.copy(alpha = 1f - progress))
                    }
                )
                .size(40f.dp, 24f.dp)
        )
    }
}
