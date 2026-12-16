package xyz.mp3martin.defakto.ui.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.kyant.backdrop.Backdrop
import xyz.mp3martin.defakto.domain.HealthInsurer
import xyz.mp3martin.defakto.ui.components.liquid.LiquidChip

/** Selector of all seven Czech public health insurers, labelled e.g. "111 – VZP". */
@Composable
fun HealthInsurerSelector(
    selectedCode: String,
    onSelect: (HealthInsurer) -> Unit,
    backdrop: Backdrop,
    modifier: Modifier = Modifier,
) {
    val selected = HealthInsurer.fromCode(selectedCode)
    Column(modifier = modifier, verticalArrangement = Arrangement.spacedBy(8.dp)) {
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            HealthInsurer.entries.forEach { insurer ->
                LiquidChip(
                    selected = insurer.code == selected.code,
                    onClick = { onSelect(insurer) },
                    label = insurer.selectorLabel,
                    backdrop = backdrop,
                )
            }
        }
        Text(
            selected.fullName,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}
