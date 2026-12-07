package dev.babananick.birch.showcase.views

import androidx.compose.runtime.Composable
import dev.babananick.birch.core.style.style
import dev.babananick.birch.core.ui.Arrangement
import dev.babananick.birch.core.ui.Color
import dev.babananick.birch.core.ui.Modifier
import dev.babananick.birch.core.ui.dp
import dev.babananick.birch.core.ui.grow
import dev.babananick.birch.core.ui.height
import dev.babananick.birch.core.ui.padding
import dev.babananick.birch.core.widgets.Column
import dev.babananick.birch.core.widgets.FlowColumn
import dev.babananick.birch.core.widgets.FlowRow
import dev.babananick.birch.core.widgets.Text

private val chipColors = listOf(
    Color(0xFF6366F1u),
    Color(0xFFEC4899u),
    Color(0xFF10B981u),
    Color(0xFFF59E0Bu),
    Color(0xFF3B82F6u),
    Color(0xFF8B5CF6u),
    Color(0xFFEF4444u),
    Color(0xFF14B8A6u),
)

private val tagNames = listOf(
    "Kotlin", "Multiplatform", "Compose", "Layout", "FlowRow", "FlowColumn",
    "Wrap", "Android", "iOS", "Web", "Desktop", "GTK", "SwiftUI",
    "Responsive", "Typography", "Grid", "Flex", "Modifier", "Theme",
)

@Composable
private fun Chip(text: String, color: Color, modifier: Modifier = Modifier) {
    dev.babananick.birch.core.widgets.Box(
        modifier = modifier.padding(horizontal = 10.dp, vertical = 6.dp),
        style = style { background(color) },
    ) {
        Text(text, style = style { foreground = Color.White })
    }
}

/**
 * Flow layout sample: `FlowRow` wraps chips onto new lines and `FlowColumn`
 * wraps onto new columns; spacing maps to `arrangement` + `crossAxisSpacing`.
 * Containers are bounded by available space (no fixed widths) so nothing
 * renders out of bounds.
 */
@Composable
public fun FlowDemo() {
    Column(modifier = Modifier.grow(1f), arrangement = Arrangement.spacedBy(12.dp)) {
        Text("FlowRow — tags wrap onto new lines as width shrinks")
        FlowRow(
            arrangement = Arrangement.spacedBy(8.dp),
            crossAxisSpacing = 8.dp,
        ) {
            tagNames.forEachIndexed { index, tag ->
                Chip(tag, chipColors[index % chipColors.size])
            }
        }

        Text("FlowColumn — items wrap onto new columns when height is bounded")
        FlowColumn(
            modifier = Modifier.height(160.dp),
            arrangement = Arrangement.spacedBy(8.dp),
            crossAxisSpacing = 8.dp,
        ) {
            tagNames.take(10).forEachIndexed { index, tag ->
                Chip(tag, chipColors[index % chipColors.size])
            }
        }
    }
}
