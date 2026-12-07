package dev.babananick.birch.showcase.views

import androidx.compose.runtime.Composable
import dev.babananick.birch.core.layout.LayoutConstraints
import dev.babananick.birch.core.layout.LayoutPolicy
import dev.babananick.birch.core.layout.layout
import dev.babananick.birch.core.style.SolidColor
import dev.babananick.birch.core.style.style
import dev.babananick.birch.core.ui.Arrangement
import dev.babananick.birch.core.ui.Color
import dev.babananick.birch.core.ui.Modifier
import dev.babananick.birch.core.ui.TextStyle
import dev.babananick.birch.core.ui.dp
import dev.babananick.birch.core.ui.grow
import dev.babananick.birch.core.ui.padding
import dev.babananick.birch.core.ui.size
import dev.babananick.birch.core.widgets.Column
import dev.babananick.birch.core.widgets.Layout
import dev.babananick.birch.core.widgets.ScrollableLayout
import dev.babananick.birch.core.widgets.Text

/**
 * Custom-layout showcase (Compose `Layout`-style): a pure-Birch `Layout` with a
 * user `LayoutPolicy` placing children, plus a scrollable variant.
 */
@Composable
public fun CustomLayoutDemo() {
    Column(
        modifier = Modifier.grow(1f),
        arrangement = Arrangement.spacedBy(8.dp),
    ) {
        Text("Custom layout", textStyle = TextStyle(fontSize = 16.dp))

        // equal-width 3-column grid; explicit child placement
        Layout(
            modifier = Modifier.size(width = 300.dp, height = 150.dp),
            measurePolicy = gridColumns(columns = 3, gap = 8f),
        ) {
            repeat(9) { i -> Cell("$i") }
        }

        // same policy, scrollable custom view
        Text("Scrollable custom layout")
        ScrollableLayout(
            modifier = Modifier.grow(1f).size(width = 300.dp, height = 200.dp),
            measurePolicy = gridColumns(columns = 3, gap = 8f),
        ) {
            repeat(60) { i -> Cell("$i") }
        }
    }
}

@Composable
private fun Cell(label: String) {
    Column(
        modifier = Modifier.padding(4.dp),
        style = style {
            background = SolidColor(Color(0x223D5AFEu))
            borderWidth = 1.dp
            borderColor = Color(0xFF3D5AFEu)
        },
    ) { Text(label) }
}

/** Equal-width [columns] grid; row-major; intrinsic row height; scrollable-friendly. */
public fun gridColumns(columns: Int, gap: Float = 0f): LayoutPolicy = LayoutPolicy { measurables, constraints ->
    val cols = columns.coerceAtLeast(1)
    val availableWidth = if (constraints.hasBoundedWidth) constraints.maxWidth else 0f
    val cellW = ((availableWidth - gap * (cols - 1)) / cols).coerceAtLeast(0f)
    val placeables = measurables.map { it.measure(LayoutConstraints.atMost(cellW, Float.POSITIVE_INFINITY)) }

    val rows = (placeables.size + cols - 1) / cols
    var totalH = 0f
    for (row in 0 until rows) {
        var rowH = 0f
        for (col in 0 until cols) {
            val idx = row * cols + col
            if (idx >= placeables.size) break
            if (placeables[idx].height > rowH) rowH = placeables[idx].height
        }
        totalH += rowH + if (row > 0) gap else 0f
    }
    val totalW = if (availableWidth > 0f) availableWidth else cellW * cols + gap * (cols - 1)

    layout(totalW, totalH) {
        var y = 0f
        for (row in 0 until rows) {
            var rowH = 0f
            for (col in 0 until cols) {
                val idx = row * cols + col
                if (idx >= placeables.size) break
                if (placeables[idx].height > rowH) rowH = placeables[idx].height
            }
            for (col in 0 until cols) {
                val idx = row * cols + col
                if (idx >= placeables.size) break
                placeables[idx].place(col * (cellW + gap), y, cellW, rowH)
            }
            y += rowH + gap
        }
    }
}
