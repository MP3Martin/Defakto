package xyz.mp3martin.defakto.ui.components.liquid

// Ported from Kyant0/AndroidLiquidGlass catalog components (Apache-2.0),
// https://github.com/Kyant0/AndroidLiquidGlass
// Adaptations: theme-aware container/accent colors from MaterialTheme instead of
// Kyant's hard-coded iOS palette.

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.EaseOut
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.util.fastCoerceIn
import androidx.compose.ui.util.fastRoundToInt
import androidx.compose.ui.util.lerp
import android.os.Build
import android.view.View
import androidx.compose.runtime.DisposableEffect
import androidx.compose.ui.FrameRateCategory
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalView
import kotlinx.coroutines.delay
import androidx.compose.foundation.layout.width
import androidx.compose.ui.preferredFrameRate
import com.kyant.backdrop.Backdrop
import com.kyant.backdrop.backdrops.layerBackdrop
import com.kyant.backdrop.backdrops.rememberCombinedBackdrop
import com.kyant.backdrop.backdrops.rememberLayerBackdrop
import com.kyant.backdrop.drawBackdrop
import com.kyant.backdrop.effects.blur
import com.kyant.backdrop.effects.lens
import com.kyant.backdrop.effects.vibrancy
import com.kyant.backdrop.highlight.Highlight
import com.kyant.backdrop.shadow.InnerShadow
import com.kyant.backdrop.shadow.Shadow
import com.kyant.shapes.Capsule
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.launch
import kotlin.math.abs
import kotlin.math.sign

/** Scale factor applied to tab content while the glass lens is pressed or dragged. */
val LocalLiquidBottomTabScale = compositionLocalOf<() -> Float> { { 1f } }

/** Continuous orb position (0f..tabsCount-1) so tab tint can follow the single glass orb. */
val LocalLiquidBottomTabValue = compositionLocalOf<() -> Float> { { 0f } }

@Composable
fun LiquidBottomTabs(
    selectedTabIndex: () -> Int,
    onTabSelected: (index: Int) -> Unit,
    onTabReselected: (index: Int) -> Unit = {},
    backdrop: Backdrop,
    tabsCount: Int,
    modifier: Modifier = Modifier,
    content: @Composable RowScope.() -> Unit
) {
    val accentColor = MaterialTheme.colorScheme.primary
    val containerColor = MaterialTheme.colorScheme.surface.copy(alpha = 0.4f)
    val isLightBackground = MaterialTheme.colorScheme.background.luminance() > 0.5f

    val tabsBackdrop = rememberLayerBackdrop()

    // True while dragging or while the orb spring is still settling; drives the
    // adaptive refresh-rate hint so tab animations run at high frame rate and
    // idle stays at the default rate.
    var isAnimatingOrDragging by remember { mutableStateOf(false) }
    // 200 ms grace tail after settling so ARR cannot drop mid-transition on release.
    var highFrameRate by remember { mutableStateOf(false) }
    LaunchedEffect(isAnimatingOrDragging) {
        if (isAnimatingOrDragging) {
            highFrameRate = true
        } else {
            delay(200)
            if (!isAnimatingOrDragging) highFrameRate = false
        }
    }
    val tabView = LocalView.current
    DisposableEffect(highFrameRate) {
        if (Build.VERSION.SDK_INT >= 35) {
            tabView.requestedFrameRate =
                if (highFrameRate) View.REQUESTED_FRAME_RATE_CATEGORY_HIGH
                else View.REQUESTED_FRAME_RATE_CATEGORY_DEFAULT
        }
        onDispose {
            if (Build.VERSION.SDK_INT >= 35) {
                tabView.requestedFrameRate = View.REQUESTED_FRAME_RATE_CATEGORY_DEFAULT
            }
        }
    }

    BoxWithConstraints(
        modifier = modifier.preferredFrameRate(
            if (highFrameRate) FrameRateCategory.High else FrameRateCategory.Default
        ),
        contentAlignment = Alignment.CenterStart
    ) {
        val density = LocalDensity.current
        val tabWidth = with(density) {
            (constraints.maxWidth.toFloat() - 8f.dp.toPx()) / tabsCount
        }

        var panelDragX by remember { mutableFloatStateOf(0f) }
        val panelOffset by remember(density) {
            derivedStateOf {
                val fraction = (panelDragX / constraints.maxWidth).fastCoerceIn(-1f, 1f)
                with(density) {
                    4f.dp.toPx() * fraction.sign * EaseOut.transform(abs(fraction))
                }
            }
        }

        val isLtr = LocalLayoutDirection.current == LayoutDirection.Ltr
        val currentTabWidth by rememberUpdatedState(tabWidth)
        val currentIsLtr by rememberUpdatedState(isLtr)
        val animationScope = rememberCoroutineScope()
        // The committed index only changes on tap or when a drag is released;
        // mid-drag the orb follows the finger without touching the selection.
        var committedIndex by remember { mutableIntStateOf(selectedTabIndex()) }
        var isDragging by remember { mutableStateOf(false) }
        var dragAccumulatedX by remember { mutableFloatStateOf(0f) }
        var dragStartValue by remember { mutableFloatStateOf(0f) }
        val dampedDragAnimation = remember(animationScope) {
            DampedDragAnimation(
                animationScope = animationScope,
                initialValue = selectedTabIndex().toFloat(),
                valueRange = 0f..(tabsCount - 1).toFloat(),
                visibilityThreshold = 0.001f,
                initialScale = 1f,
                pressedScale = 78f / 56f,
                onDragStarted = {
                    isDragging = true
                    dragAccumulatedX = 0f
                    dragStartValue = value
                },
                onDragStopped = {
                    isDragging = false
                    val targetIndex = value.fastRoundToInt().fastCoerceIn(0, tabsCount - 1)
                    committedIndex = targetIndex
                    animateToValue(targetIndex.toFloat())
                    onTabSelected(targetIndex)
                    animationScope.launch {
                        val anim = Animatable(panelDragX)
                        anim.animateTo(0f, spring(1f, 300f, 0.5f)) { panelDragX = anim.value }
                    }
                },
                onDrag = { _, dragAmount ->
                    // Direct 1:1 mapping from accumulated finger travel to the orb
                    // position; elastic damping applies only past the first/last tab.
                    dragAccumulatedX += dragAmount.x
                    val rawIndex = dragStartValue + dragAccumulatedX / currentTabWidth * if (currentIsLtr) 1f else -1f
                    val maxIndex = (tabsCount - 1).toFloat()
                    val elasticIndex = when {
                        rawIndex < 0f -> rawIndex * 0.35f
                        rawIndex > maxIndex -> maxIndex + (rawIndex - maxIndex) * 0.35f
                        else -> rawIndex
                    }
                    snapValue(elasticIndex)
                    panelDragX += dragAmount.x
                }
            )
        }
        LaunchedEffect(dampedDragAnimation) {
            snapshotFlow {
                isDragging || dampedDragAnimation.pressProgress > 0.01f ||
                    abs(dampedDragAnimation.value - dampedDragAnimation.targetValue) > 0.001f
            }.collect { isAnimatingOrDragging = it }
        }
        LaunchedEffect(selectedTabIndex) {
            snapshotFlow { selectedTabIndex() }
                .collectLatest { index ->
                    // External changes (tab taps) glide the orb to the new tab.
                    // Drag commits update committedIndex before calling onTabSelected,
                    // so the echo of our own commit is ignored here.
                    if (index != committedIndex) {
                        committedIndex = index
                        if (!isDragging) {
                            dampedDragAnimation.animateToValue(index.toFloat())
                        }
                    }
                }
        }

        val interactiveHighlight = remember(animationScope) {
            InteractiveHighlight(
                animationScope = animationScope,
                position = { size, offset ->
                    Offset(
                        if (isLtr) (dampedDragAnimation.value + 0.5f) * tabWidth + panelOffset
                        else size.width - (dampedDragAnimation.value + 0.5f) * tabWidth + panelOffset,
                        size.height / 2f
                    )
                }
            )
        }

        CompositionLocalProvider(
            LocalLiquidBottomTabValue provides { dampedDragAnimation.value }
        ) {
        Row(
            Modifier
                .graphicsLayer {
                    translationX = panelOffset
                }
                .drawBackdrop(
                    backdrop = backdrop,
                    shape = { Capsule() },
                    effects = {
                        vibrancy()
                        blur(8f.dp.toPx())
                        lens(24f.dp.toPx(), 24f.dp.toPx())
                    },
                    layerBlock = {
                        val progress = dampedDragAnimation.pressProgress
                        val scale = lerp(1f, 1f + 16f.dp.toPx() / size.width, progress)
                        scaleX = scale
                        scaleY = scale
                    },
                    onDrawSurface = { drawRect(containerColor) }
                )
                .then(interactiveHighlight.modifier)
                .height(64f.dp)
                .fillMaxWidth()
                .padding(4f.dp),
            verticalAlignment = Alignment.CenterVertically,
            content = content
        )
        }

        CompositionLocalProvider(
            LocalLiquidBottomTabScale provides {
                lerp(1f, 1.2f, dampedDragAnimation.pressProgress)
            },
            LocalLiquidBottomTabValue provides { dampedDragAnimation.value }
        ) {
            Row(
                Modifier
                    .clearAndSetSemantics {}
                    .alpha(0f)
                    .layerBackdrop(tabsBackdrop)
                    .graphicsLayer {
                        translationX = panelOffset
                    }
                    .drawBackdrop(
                        backdrop = backdrop,
                        shape = { Capsule() },
                        effects = {
                            val progress = dampedDragAnimation.pressProgress
                            vibrancy()
                            blur(8f.dp.toPx())
                            lens(
                                24f.dp.toPx() * progress,
                                24f.dp.toPx() * progress
                            )
                        },
                        highlight = {
                            val progress = dampedDragAnimation.pressProgress
                            Highlight.Default.copy(alpha = progress)
                        },
                        onDrawSurface = { drawRect(containerColor) }
                    )
                    .then(interactiveHighlight.modifier)
                    .height(56f.dp)
                    .fillMaxWidth()
                    .padding(horizontal = 4f.dp)
                    .graphicsLayer(colorFilter = ColorFilter.tint(accentColor)),
                verticalAlignment = Alignment.CenterVertically,
                content = content
            )
        }

        Box(
            Modifier
                .padding(horizontal = 4f.dp)
                .graphicsLayer {
                    translationX =
                        if (isLtr) dampedDragAnimation.value * tabWidth + panelOffset
                        else size.width - (dampedDragAnimation.value + 1f) * tabWidth + panelOffset
                }
                .then(interactiveHighlight.gestureModifier)
                .drawBackdrop(
                    backdrop = rememberCombinedBackdrop(backdrop, tabsBackdrop),
                    shape = { Capsule() },
                    effects = {
                        val progress = dampedDragAnimation.pressProgress
                        lens(
                            10f.dp.toPx() * progress,
                            14f.dp.toPx() * progress,
                            chromaticAberration = true
                        )
                    },
                    highlight = {
                        val progress = dampedDragAnimation.pressProgress
                        Highlight.Default.copy(alpha = progress)
                    },
                    shadow = {
                        val progress = dampedDragAnimation.pressProgress
                        Shadow(alpha = progress)
                    },
                    innerShadow = {
                        val progress = dampedDragAnimation.pressProgress
                        InnerShadow(
                            radius = 8f.dp * progress,
                            alpha = progress
                        )
                    },
                    layerBlock = {
                        scaleX = dampedDragAnimation.scaleX
                        scaleY = dampedDragAnimation.scaleY
                        val velocity = dampedDragAnimation.velocity / 10f
                        scaleX /= 1f - (velocity * 0.75f).fastCoerceIn(-0.2f, 0.2f)
                        scaleY *= 1f - (velocity * 0.25f).fastCoerceIn(-0.2f, 0.2f)
                    },
                    onDrawSurface = {
                        val progress = dampedDragAnimation.pressProgress
                        drawRect(
                            if (isLightBackground) {
                                androidx.compose.ui.graphics.Color.Black.copy(0.1f)
                            } else {
                                androidx.compose.ui.graphics.Color.White.copy(0.1f)
                            },
                            alpha = 1f - progress
                        )
                        drawRect(androidx.compose.ui.graphics.Color.Black.copy(alpha = 0.03f * progress))
                    }
                )
                .height(56f.dp)
                .fillMaxWidth(1f / tabsCount)
        )

        // Unified gesture layer over the whole pill (observed in the initial pass,
        // never consumed, so tab taps below still work): dragging anywhere on the
        // bar moves the orb 1:1 with the finger and snaps to the nearest tab on
        // release; a short-travel tap starts the orb spring and commits on pointer
        // release, before tab click handling and destination recomposition.
        Box(
            Modifier
                .width(maxWidth)
                .height(64.dp)
                .pointerInput(tabsCount) {
                    awaitPointerEventScope {
                        while (true) {
                            val down = awaitPointerEvent(PointerEventPass.Initial)
                                .changes.firstOrNull { it.pressed && !it.previousPressed } ?: continue
                            val downPos = down.position
                            val startValue = dampedDragAnimation.value
                            // Where the finger sits in tab-index space at grab time.
                            // Grabbing the orb itself keeps relative drag tracking;
                            // grabbing elsewhere tracks the finger absolutely.
                            val fingerFloatAtDown = if (currentIsLtr) {
                                (downPos.x - 4.dp.toPx()) / currentTabWidth - 0.5f
                            } else {
                                (size.width - downPos.x - 4.dp.toPx()) / currentTabWidth - 0.5f
                            }
                            val grabIsLocal = kotlin.math.abs(fingerFloatAtDown - startValue) <= 0.5f
                            var lastPos = downPos
                            var didDrag = false
                            isDragging = true
                            dampedDragAnimation.press()
                            var upPos: Offset? = null
                            while (upPos == null) {
                                val event = awaitPointerEvent(PointerEventPass.Initial)
                                val change = event.changes.firstOrNull { it.id == down.id } ?: break
                                if (!change.pressed && change.previousPressed) {
                                    upPos = change.position
                                } else if (change.pressed) {
                                    val dxTotal = (change.position.x - downPos.x) * if (currentIsLtr) 1f else -1f
                                    if (!didDrag && kotlin.math.abs(dxTotal) >= 24.dp.toPx()) didDrag = true
                                    if (didDrag) {
                                        val fingerFloatNow = if (currentIsLtr) {
                                            (change.position.x - 4.dp.toPx()) / currentTabWidth - 0.5f
                                        } else {
                                            (size.width - change.position.x - 4.dp.toPx()) / currentTabWidth - 0.5f
                                        }
                                        val rawIndex = if (grabIsLocal) {
                                            startValue + dxTotal / currentTabWidth
                                        } else {
                                            fingerFloatNow
                                        }
                                        val maxIndex = (tabsCount - 1).toFloat()
                                        val elasticIndex = when {
                                            rawIndex < 0f -> rawIndex * 0.35f
                                            rawIndex > maxIndex -> maxIndex + (rawIndex - maxIndex) * 0.35f
                                            else -> rawIndex
                                        }
                                        dampedDragAnimation.snapValue(elasticIndex)
                                        panelDragX += change.position.x - lastPos.x
                                    }
                                    lastPos = change.position
                                }
                            }
                            isDragging = false
                            dampedDragAnimation.release()
                            val end = upPos ?: continue
                            if (didDrag) {
                                val targetIndex = dampedDragAnimation.value.fastRoundToInt().fastCoerceIn(0, tabsCount - 1)
                                committedIndex = targetIndex
                                dampedDragAnimation.animateToValue(targetIndex.toFloat())
                                onTabSelected(targetIndex)
                                animationScope.launch {
                                    val anim = Animatable(panelDragX)
                                    anim.animateTo(0f, spring(1f, 300f, 0.5f)) { panelDragX = anim.value }
                                }
                            } else {
                                val x = if (currentIsLtr) end.x - 4.dp.toPx()
                                    else size.width - end.x - 4.dp.toPx()
                                val tappedIndex = (x / currentTabWidth).toInt().fastCoerceIn(0, tabsCount - 1)
                                if (tappedIndex != committedIndex) {
                                    committedIndex = tappedIndex
                                    dampedDragAnimation.animateToValue(tappedIndex.toFloat())
                                    onTabSelected(tappedIndex)
                                } else {
                                    onTabReselected(tappedIndex)
                                }
                            }
                        }
                    }
                }
        )
    }
}

/**
 * Compact liquid sliding-pill segmented control (44 dp tall, 4 dp inner padding)
 * for text-only segments. Reuses the bottom bar's DampedDragAnimation spring and
 * jelly physics, unified drag-to-scrub gesture layer, and glass track backdrop
 * refraction, with an opaque primary-tinted indicator pill and crisp
 * onPrimary / onSurfaceVariant labels.
 */
@Composable
fun LiquidSegmentedTabs(
    selectedIndex: () -> Int,
    onSelected: (index: Int) -> Unit,
    labels: List<String>,
    backdrop: Backdrop,
    modifier: Modifier = Modifier,
) {
    val tabsCount = labels.size
    if (tabsCount == 0) return
    val scheme = MaterialTheme.colorScheme
    val containerColor = scheme.surface.copy(alpha = 0.4f)
    val indicatorColor = scheme.primary

    var isAnimatingOrDragging by remember { mutableStateOf(false) }
    var highFrameRate by remember { mutableStateOf(false) }
    LaunchedEffect(isAnimatingOrDragging) {
        if (isAnimatingOrDragging) {
            highFrameRate = true
        } else {
            delay(200)
            if (!isAnimatingOrDragging) highFrameRate = false
        }
    }
    val tabView = LocalView.current
    DisposableEffect(highFrameRate) {
        if (Build.VERSION.SDK_INT >= 35) {
            tabView.requestedFrameRate =
                if (highFrameRate) View.REQUESTED_FRAME_RATE_CATEGORY_HIGH
                else View.REQUESTED_FRAME_RATE_CATEGORY_DEFAULT
        }
        onDispose {
            if (Build.VERSION.SDK_INT >= 35) {
                tabView.requestedFrameRate = View.REQUESTED_FRAME_RATE_CATEGORY_DEFAULT
            }
        }
    }

    BoxWithConstraints(
        modifier = modifier.height(44.dp).preferredFrameRate(
            if (highFrameRate) FrameRateCategory.High else FrameRateCategory.Default
        ),
        contentAlignment = Alignment.CenterStart
    ) {
        val density = LocalDensity.current
        val tabWidth = with(density) {
            (constraints.maxWidth.toFloat() - 8f.dp.toPx()) / tabsCount
        }

        var panelDragX by remember { mutableFloatStateOf(0f) }
        val panelOffset by remember(density) {
            derivedStateOf {
                val fraction = (panelDragX / constraints.maxWidth).fastCoerceIn(-1f, 1f)
                with(density) {
                    4f.dp.toPx() * fraction.sign * EaseOut.transform(abs(fraction))
                }
            }
        }

        val isLtr = LocalLayoutDirection.current == LayoutDirection.Ltr
        val currentTabWidth by rememberUpdatedState(tabWidth)
        val currentIsLtr by rememberUpdatedState(isLtr)
        val currentSelectedIndex by rememberUpdatedState(selectedIndex)
        val animationScope = rememberCoroutineScope()
        var committedIndex by remember {
            mutableIntStateOf(selectedIndex().coerceIn(0, tabsCount - 1))
        }
        var isDragging by remember { mutableStateOf(false) }
        val dampedDragAnimation = remember(animationScope, tabsCount) {
            DampedDragAnimation(
                animationScope = animationScope,
                initialValue = committedIndex.toFloat(),
                valueRange = 0f..(tabsCount - 1).toFloat(),
                visibilityThreshold = 0.001f,
                initialScale = 1f,
                pressedScale = 1.18f,
                onDragStarted = {},
                onDragStopped = {},
                onDrag = { _, _ -> },
            )
        }
        LaunchedEffect(dampedDragAnimation) {
            snapshotFlow {
                isDragging || dampedDragAnimation.pressProgress > 0.01f ||
                    abs(dampedDragAnimation.value - dampedDragAnimation.targetValue) > 0.001f
            }.collect { isAnimatingOrDragging = it }
        }
        LaunchedEffect(dampedDragAnimation) {
            snapshotFlow { currentSelectedIndex() }
                .collectLatest { index ->
                    val coerced = index.coerceIn(0, tabsCount - 1)
                    if (coerced != committedIndex) {
                        committedIndex = coerced
                        if (!isDragging) {
                            dampedDragAnimation.animateToValue(coerced.toFloat())
                        }
                    }
                }
        }

        val interactiveHighlight = remember(animationScope) {
            InteractiveHighlight(
                animationScope = animationScope,
                position = { size, _ ->
                    Offset(
                        if (currentIsLtr) (dampedDragAnimation.value + 0.5f) * currentTabWidth + panelOffset
                        else size.width - (dampedDragAnimation.value + 0.5f) * currentTabWidth + panelOffset,
                        size.height / 2f
                    )
                }
            )
        }

        // Glass track: refracts the screen backdrop with the same vibrancy,
        // blur and lens effects as the bottom navigation pill.
        Box(
            Modifier
                .graphicsLayer { translationX = panelOffset }
                .drawBackdrop(
                    backdrop = backdrop,
                    shape = { Capsule() },
                    effects = {
                        vibrancy()
                        blur(8f.dp.toPx())
                        lens(20f.dp.toPx(), 20f.dp.toPx())
                    },
                    layerBlock = {
                        val progress = dampedDragAnimation.pressProgress
                        val scale = lerp(1f, 1f + 8f.dp.toPx() / size.width, progress)
                        scaleX = scale
                        scaleY = scale
                    },
                    onDrawSurface = { drawRect(containerColor) }
                )
                .then(interactiveHighlight.modifier)
                .height(44.dp)
                .fillMaxWidth()
        )

        // Primary-tinted indicator pill with the same spring value, press scale
        // and velocity-driven jelly stretch as the bottom bar's selection orb.
        Box(
            Modifier
                .padding(horizontal = 4.dp)
                .graphicsLayer {
                    translationX =
                        if (isLtr) dampedDragAnimation.value * tabWidth + panelOffset
                        else size.width - (dampedDragAnimation.value + 1f) * tabWidth + panelOffset
                    scaleX = dampedDragAnimation.scaleX
                    scaleY = dampedDragAnimation.scaleY
                    val velocity = dampedDragAnimation.velocity / 10f
                    scaleX /= 1f - (velocity * 0.75f).fastCoerceIn(-0.2f, 0.2f)
                    scaleY *= 1f - (velocity * 0.25f).fastCoerceIn(-0.2f, 0.2f)
                }
                .clip(Capsule())
                .background(indicatorColor)
                .height(36.dp)
                .fillMaxWidth(1f / tabsCount)
        )

        // Text-only labels sit above the opaque pill.
        Row(
            Modifier
                .graphicsLayer { translationX = panelOffset }
                .fillMaxWidth()
                .height(44.dp)
                .padding(4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            labels.forEachIndexed { index, label ->
                Box(
                    Modifier
                        .weight(1f)
                        .fillMaxHeight()
                        .clickable(interactionSource = null, indication = null) { onSelected(index) },
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = label,
                        color = if (committedIndex == index) scheme.onPrimary else scheme.onSurfaceVariant,
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                    )
                }
            }
        }

        // Unified gesture layer over the whole pill (observed in the initial pass,
        // never consumed): dragging anywhere scrubs the pill 1:1 with the finger
        // and snaps to the nearest segment on release; a tap springs the pill to
        // the tapped segment and commits it.
        Box(
            Modifier
                .width(maxWidth)
                .height(44.dp)
                .pointerInput(tabsCount) {
                    awaitPointerEventScope {
                        while (true) {
                            val down = awaitPointerEvent(PointerEventPass.Initial)
                                .changes.firstOrNull { it.pressed && !it.previousPressed } ?: continue
                            val downPos = down.position
                            val startValue = dampedDragAnimation.value
                            val fingerFloatAtDown = if (currentIsLtr) {
                                (downPos.x - 4.dp.toPx()) / currentTabWidth - 0.5f
                            } else {
                                (size.width - downPos.x - 4.dp.toPx()) / currentTabWidth - 0.5f
                            }
                            val grabIsLocal = abs(fingerFloatAtDown - startValue) <= 0.5f
                            var lastPos = downPos
                            var didDrag = false
                            isDragging = true
                            dampedDragAnimation.press()
                            var upPos: Offset? = null
                            while (upPos == null) {
                                val event = awaitPointerEvent(PointerEventPass.Initial)
                                val change = event.changes.firstOrNull { it.id == down.id } ?: break
                                if (!change.pressed && change.previousPressed) {
                                    upPos = change.position
                                } else if (change.pressed) {
                                    val dxTotal = (change.position.x - downPos.x) * if (currentIsLtr) 1f else -1f
                                    if (!didDrag && abs(dxTotal) >= 24.dp.toPx()) didDrag = true
                                    if (didDrag) {
                                        val fingerFloatNow = if (currentIsLtr) {
                                            (change.position.x - 4.dp.toPx()) / currentTabWidth - 0.5f
                                        } else {
                                            (size.width - change.position.x - 4.dp.toPx()) / currentTabWidth - 0.5f
                                        }
                                        val rawIndex = if (grabIsLocal) {
                                            startValue + dxTotal / currentTabWidth
                                        } else {
                                            fingerFloatNow
                                        }
                                        val maxIndex = (tabsCount - 1).toFloat()
                                        val elasticIndex = when {
                                            rawIndex < 0f -> rawIndex * 0.35f
                                            rawIndex > maxIndex -> maxIndex + (rawIndex - maxIndex) * 0.35f
                                            else -> rawIndex
                                        }
                                        dampedDragAnimation.snapValue(elasticIndex)
                                        panelDragX += change.position.x - lastPos.x
                                    }
                                    lastPos = change.position
                                }
                            }
                            isDragging = false
                            dampedDragAnimation.release()
                            val end = upPos ?: continue
                            if (didDrag) {
                                val targetIndex = dampedDragAnimation.value.fastRoundToInt().fastCoerceIn(0, tabsCount - 1)
                                if (targetIndex != committedIndex) {
                                    committedIndex = targetIndex
                                    onSelected(targetIndex)
                                }
                                dampedDragAnimation.animateToValue(targetIndex.toFloat())
                                animationScope.launch {
                                    val anim = Animatable(panelDragX)
                                    anim.animateTo(0f, spring(1f, 300f, 0.5f)) { panelDragX = anim.value }
                                }
                            } else {
                                val x = if (currentIsLtr) end.x - 4.dp.toPx()
                                    else size.width - end.x - 4.dp.toPx()
                                val tappedIndex = (x / currentTabWidth).toInt().fastCoerceIn(0, tabsCount - 1)
                                if (tappedIndex != committedIndex) {
                                    committedIndex = tappedIndex
                                    dampedDragAnimation.animateToValue(tappedIndex.toFloat())
                                    onSelected(tappedIndex)
                                }
                            }
                        }
                    }
                }
        )
    }
}

private fun androidx.compose.ui.graphics.Color.luminance(): Float =
    0.2126f * red + 0.7152f * green + 0.0722f * blue
