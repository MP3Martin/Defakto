package xyz.mp3martin.defakto.ui.components.liquid

import xyz.mp3martin.defakto.ui.theme.LocalAppColors

// Frosted glass checkbox in the same style as LiquidChip (Kyant catalog port).

import android.os.Build
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import com.kyant.backdrop.Backdrop
import com.kyant.backdrop.drawBackdrop
import com.kyant.backdrop.effects.blur
import com.kyant.backdrop.effects.lens
import com.kyant.backdrop.effects.vibrancy
import com.kyant.backdrop.highlight.Highlight

@Composable
fun LiquidCheckbox(
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    backdrop: Backdrop,
    modifier: Modifier = Modifier
) {
    val animationScope = rememberCoroutineScope()
    val interactiveHighlight = remember(animationScope) {
        InteractiveHighlight(animationScope = animationScope)
    }
    // Unchecked resting surface matches the off-state LiquidToggle track fill.
    val boxTint = if (checked) LocalAppColors.current.selectedAccent
        else LocalAppColors.current.disabledTrack
    Box(
        modifier
            .size(26.dp)
            .clip(RoundedCornerShape(8.dp))
            .drawBackdrop(
                backdrop = backdrop,
                shape = { RoundedCornerShape(8.dp) },
                effects = {
                    vibrancy()
                    if (Build.VERSION.SDK_INT >= 31) blur(6.dp.toPx())
                    if (Build.VERSION.SDK_INT >= 33) lens(6.dp.toPx(), 8.dp.toPx())
                },
                highlight = {
                    Highlight.Default.copy(width = 1.dp, blurRadius = 1.dp, alpha = 0.7f)
                },
                onDrawSurface = { drawRect(boxTint) }
            )
            .clickable(
                interactionSource = null,
                indication = null,
                role = Role.Checkbox,
                onClick = { onCheckedChange(!checked) }
            )
            .then(interactiveHighlight.modifier)
            .then(interactiveHighlight.gestureModifier),
        contentAlignment = Alignment.Center,
    ) {
        if (checked) {
            Icon(
                Icons.Filled.Check,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onPrimary,
                modifier = Modifier.size(17.dp),
            )
        }
    }
}
