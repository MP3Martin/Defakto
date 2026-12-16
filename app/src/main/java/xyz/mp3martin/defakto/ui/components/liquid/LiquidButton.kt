package xyz.mp3martin.defakto.ui.components.liquid

// Ported from Kyant0/AndroidLiquidGlass catalog components (Apache-2.0),
// https://github.com/Kyant0/AndroidLiquidGlass

import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.clickable
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import android.os.Build
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.ui.draw.clip
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.isSpecified
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import androidx.compose.ui.util.fastCoerceAtMost
import androidx.compose.ui.util.lerp
import xyz.mp3martin.defakto.ui.theme.LocalAppColors
import com.kyant.backdrop.Backdrop
import com.kyant.backdrop.drawBackdrop
import com.kyant.backdrop.effects.blur
import com.kyant.backdrop.effects.lens
import com.kyant.backdrop.effects.vibrancy
import com.kyant.backdrop.highlight.Highlight
import com.kyant.backdrop.shadow.Shadow
import com.kyant.shapes.Capsule
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.tanh


@Composable
fun LiquidButton(
    onClick: () -> Unit,
    backdrop: Backdrop,
    modifier: Modifier = Modifier,
    isInteractive: Boolean = true,
    enabled: Boolean = true,
    tint: Color = Color.Unspecified,
    surfaceColor: Color = Color.Unspecified,
    borderColor: Color = Color.Unspecified,
    borderWidth: Dp = 1.dp,
    borderBrush: Brush? = null,
    shadowAlpha: Float? = null,
    contentColor: Color = Color.Unspecified,
    content: @Composable RowScope.() -> Unit
) {
    val animationScope = rememberCoroutineScope()
    val effectiveBackdrop = backdrop
    val isDarkTheme = isSystemInDarkTheme()
    val scheme = MaterialTheme.colorScheme
    val appColors = LocalAppColors.current
    // Actual applied scheme (respects the in-app theme override), used for the
    // variant and disabled styling below.
    val darkColors = scheme.background.luminance() < 0.5f
    // Light disabled buttons must never look brighter than enabled secondaries.
    val disabledFill = if (darkColors) scheme.surfaceContainerLow else appColors.disabledFillLight
    val secondaryFill = lerp(
        MaterialTheme.colorScheme.surfaceContainerHigh,
        MaterialTheme.colorScheme.primary,
        if (isDarkTheme) 0.10f else 0.06f
    )
    val lightBorderColor = MaterialTheme.colorScheme.outlineVariant
    val rimAlpha = if (enabled) (if (isDarkTheme) 0.16f else 0.15f) else 0.05f
    // A caller-supplied border (color or brush) replaces the default rim and
    // the light-mode stroke, and fades with the rest of the button when disabled.
    val hasCustomBorder = borderBrush != null || borderColor.isSpecified
    // Final secondary style (Slate-Blue): every enabled secondary without a
    // caller-supplied border uses it, overriding any clear-glass surfaceColor.
    val finalSecondary = enabled && !tint.isSpecified && !hasCustomBorder
    val finalSecondaryFill = appColors.secondaryButtonFill
    val secondaryRimBrush = if (darkColors) {
        val buttonHeightPx = with(LocalDensity.current) { 48.dp.toPx() }
        Brush.verticalGradient(
            colors = listOf(appColors.secondaryButtonRimTop.copy(alpha = 0.55f), appColors.secondaryButtonRimBottom.copy(alpha = 0.25f)),
            startY = 0f,
            endY = buttonHeightPx,
        )
    } else {
        null
    }
    // Explicit contentColor wins, then the final secondary white label; content
    // that sets its own Text color still overrides both via LocalContentColor.
    val effectiveContentColor = when {
        contentColor.isSpecified -> contentColor
        finalSecondary -> Color.White
        else -> Color.Unspecified
    }
    // Dark secondaries keep the same specular rim highlight (glow) as primaries.
    val effectiveRimAlpha = if (hasCustomBorder) 0f else if (finalSecondary && !darkColors) 0f else rimAlpha
    val effectiveShadowAlpha = shadowAlpha ?: if (isDarkTheme) 0.10f else 0.03f

    val interactiveHighlight = remember(animationScope) {
        InteractiveHighlight(
            animationScope = animationScope
        )
    }
    val isInteracting by remember(interactiveHighlight) {
        derivedStateOf { interactiveHighlight.pressProgress > 0f }
    }

    Row(
        modifier
            // Pressed/dragged distortion translates the pill past its layout
            // bounds; keep it above sibling content while doing so.
            .zIndex(if (isInteracting) 1f else 0f)
            .drawBackdrop(
                backdrop = effectiveBackdrop,
                shape = { Capsule() },
                effects = {
                    vibrancy()
                    blur(2f.dp.toPx())
                    lens(12f.dp.toPx(), 24f.dp.toPx())
                },
                highlight = {
                    Highlight.Default.copy(
                        width = 1.dp,
                        blurRadius = 1.dp,
                        alpha = effectiveRimAlpha
                    )
                },
                shadow = {
                    Shadow(alpha = effectiveShadowAlpha)
                },
                layerBlock = if (isInteractive && enabled) jellyLayerBlock(interactiveHighlight) else null,
                onDrawSurface = {
                    if (!enabled) {
                        // Recessed flat fill, always lower-contrast than enabled secondary.
                        drawRect(disabledFill)
                    } else {
                        if (tint.isSpecified) {
                            drawRect(tint, blendMode = BlendMode.Hue)
                            drawRect(tint.copy(alpha = 0.75f))
                        }
                        when {
                            finalSecondary -> drawRect(finalSecondaryFill)
                            surfaceColor.isSpecified -> drawRect(surfaceColor)
                            !tint.isSpecified -> {
                                // Default secondary: elevated frosted slate that
                                // stands off the background without competing with primary.
                                drawRect(secondaryFill)
                            }
                        }
                    }
                    when {
                        borderBrush != null -> {
                            drawRoundRect(
                                brush = borderBrush,
                                size = size,
                                cornerRadius = CornerRadius(size.minDimension / 2f),
                                style = Stroke(borderWidth.toPx()),
                            )
                        }
                        borderColor.isSpecified -> {
                            drawRoundRect(
                                color = if (enabled) borderColor else borderColor.copy(alpha = borderColor.alpha * 0.5f),
                                size = size,
                                cornerRadius = CornerRadius(size.minDimension / 2f),
                                style = Stroke(borderWidth.toPx()),
                            )
                        }
                        finalSecondary && secondaryRimBrush != null -> {
                            drawRoundRect(
                                brush = secondaryRimBrush,
                                size = size,
                                cornerRadius = CornerRadius(size.minDimension / 2f),
                                style = Stroke(1.dp.toPx()),
                            )
                        }
                        finalSecondary -> {
                            drawRoundRect(
                                color = appColors.secondaryButtonBorder,
                                size = size,
                                cornerRadius = CornerRadius(size.minDimension / 2f),
                                style = Stroke(1.dp.toPx()),
                            )
                        }
                        !enabled && !darkColors -> {
                            drawRoundRect(
                                color = appColors.disabledBorderLight,
                                size = size,
                                cornerRadius = CornerRadius(size.minDimension / 2f),
                                style = Stroke(1.dp.toPx()),
                            )
                        }
                        !darkColors -> {
                            drawRoundRect(
                                color = lightBorderColor.copy(alpha = if (enabled) 0.6f else 0.2f),
                                size = size,
                                cornerRadius = CornerRadius(size.minDimension / 2f),
                                style = Stroke(1.dp.toPx()),
                            )
                        }
                    }
                }
            )
            .clickable(
                interactionSource = null,
                indication = if (isInteractive) null else LocalIndication.current,
                enabled = enabled,
                role = Role.Button,
                onClick = onClick
            )
            .then(
                if (isInteractive && enabled) {
                    Modifier
                        .then(interactiveHighlight.modifier)
                        .then(interactiveHighlight.gestureModifier)
                } else {
                    Modifier
                }
            )
            .height(48f.dp)
            .padding(horizontal = 16f.dp),
        horizontalArrangement = Arrangement.spacedBy(8f.dp, Alignment.CenterHorizontally),
        verticalAlignment = Alignment.CenterVertically,
        content = {
            if (effectiveContentColor.isSpecified) {
                CompositionLocalProvider(LocalContentColor provides effectiveContentColor) { content() }
            } else {
                content()
            }
        }
    )
}

/** Circular glass icon button in the style of Kyant's LiquidButton exercise. */
@Composable
fun LiquidIconButton(
    onClick: () -> Unit,
    backdrop: Backdrop,
    modifier: Modifier = Modifier,
    tint: Color = Color.Unspecified,
    content: @Composable () -> Unit
) {
    val animationScope = rememberCoroutineScope()
    val interactiveHighlight = remember(animationScope) {
        InteractiveHighlight(animationScope = animationScope)
    }
    val isInteracting by remember(interactiveHighlight) {
        derivedStateOf { interactiveHighlight.pressProgress > 0f }
    }

    Box(
        modifier
            .size(56.dp)
            .zIndex(if (isInteracting) 1f else 0f)
            .drawBackdrop(
                backdrop = backdrop,
                shape = { CircleShape },
                effects = {
                    vibrancy()
                    if (Build.VERSION.SDK_INT >= 31) blur(10.dp.toPx())
                    if (Build.VERSION.SDK_INT >= 33) lens(14.dp.toPx(), 14.dp.toPx())
                },
                layerBlock = jellyLayerBlock(interactiveHighlight),
                onDrawSurface = {
                    if (tint.isSpecified) {
                        drawRect(tint, blendMode = BlendMode.Hue)
                        drawRect(tint.copy(alpha = 0.88f))
                    } else {
                        drawRect(Color.White.copy(alpha = 0.25f))
                    }
                }
            )
            .clickable(
                interactionSource = null,
                indication = null,
                role = Role.Button,
                onClick = onClick
            )
            .then(interactiveHighlight.modifier)
            .then(interactiveHighlight.gestureModifier),
        contentAlignment = Alignment.Center,
    ) {
        content()
    }
}

/**
 * Shared top-bar circular icon button (main Drive/Search actions and the
 * editor back button): 40dp glass circle with the standard tint, gradient,
 * shadow, and jelly press deformation from [LiquidIconButton].
 */
@Composable
fun LiquidTopBarIconButton(
    onClick: () -> Unit,
    backdrop: Backdrop,
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit
) {
    val scheme = MaterialTheme.colorScheme
    LiquidIconButton(
        onClick = onClick,
        backdrop = backdrop,
        modifier = modifier.size(40.dp),
        // Slightly more passthrough than the standard glass surface so colors
        // behind the top-bar circles refract through more noticeably.
        tint = scheme.surface.copy(alpha = if (scheme.background.luminance() < 0.5f) 0.36f else 0.48f),
        content = content
    )
}

/** Frosted glass filter chip: tinted when selected, clear glass when not. */
@Composable
fun LiquidChip(
    selected: Boolean,
    onClick: () -> Unit,
    label: String,
    backdrop: Backdrop,
    modifier: Modifier = Modifier
) {
    val animationScope = rememberCoroutineScope()
    val interactiveHighlight = remember(animationScope) {
        InteractiveHighlight(animationScope = animationScope)
    }
    val isInteracting by remember(interactiveHighlight) {
        derivedStateOf { interactiveHighlight.pressProgress > 0f }
    }
    val appColors = LocalAppColors.current
    val chipFill = if (selected) appColors.selectedAccent else appColors.chipUnselectedFill
    Box(
        modifier
            .zIndex(if (isInteracting) 1f else 0f)
            .drawBackdrop(
                backdrop = backdrop,
                shape = { Capsule() },
                effects = {
                    vibrancy()
                    if (Build.VERSION.SDK_INT >= 31) blur(8.dp.toPx())
                    if (Build.VERSION.SDK_INT >= 33) lens(10.dp.toPx(), 14.dp.toPx())
                },
                // Same jelly deformation as LiquidButton at half amplitude, so
                // chips stay tactile inside horizontalScroll rows.
                layerBlock = jellyLayerBlock(interactiveHighlight, amplitude = 0.5f),
                onDrawSurface = {
                    drawRect(chipFill)
                    if (!selected) {
                        drawRoundRect(
                            color = appColors.chipUnselectedBorder,
                            size = size,
                            cornerRadius = CornerRadius(size.minDimension / 2f),
                            style = Stroke(1.dp.toPx()),
                        )
                    }
                }
            )
            .clickable(
                interactionSource = null,
                indication = null,
                role = Role.Button,
                onClick = onClick
            )
            .then(interactiveHighlight.modifier)
            .then(interactiveHighlight.gestureModifier)
            .padding(horizontal = 14.dp, vertical = 8.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            label,
            style = MaterialTheme.typography.labelMedium,
            color = if (selected) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurface,
            maxLines = 1,
        )
    }
}
