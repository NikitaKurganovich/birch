package dev.babananick.birch.example.samples

import androidx.compose.runtime.Composable
import dev.babananick.birch.core.layout.LayoutConstraints
import dev.babananick.birch.core.layout.LayoutPolicy
import dev.babananick.birch.core.layout.layout
import dev.babananick.birch.core.style.StyleSpec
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
 * Custom-layout acceptance artifact: a Compose-`Layout`-style widget.
 *
 *  - [GridCells]: equal-width grid; children placed in row-major order.
 *  - [ScrollableGrid]: the same custom policy inside a scrollable viewport
 *    (`ScrollableLayout` / `Modifier.scrollable`).
 */
@Composable
public fun CustomLayoutDemo() {
    Column(
        modifier = Modifier.padding(all = 16.dp).grow(1f),
        arrangement = Arrangement.spacedBy(12.dp),
    ) {
        Text("Custom layout", textStyle = TextStyle(fontSize = 20.dp))

        // --- plain custom layout: 3-column equal grid ---
        Layout(
            modifier = Modifier.size(width = 300.dp, height = 160.dp),
            measurePolicy = gridColumns(columns = 3, gap = 8f),
            content = {
                repeat(9) { i ->
                    Column(
                        modifier = Modifier.padding(4.dp),
                        style = cellStyle(),
                    ) { Text("$i") }
                }
            },
        )

        // --- scrollable custom layout ---
        Text("Scrollable custom layout")
        ScrollableLayout(
            modifier = Modifier.grow(1f).size(width = 300.dp, height = 200.dp),
            measurePolicy = gridColumns(columns = 3, gap = 8f),
            content = {
                repeat(60) { i ->
                    Column(
                        modifier = Modifier.padding(4.dp),
                        style = cellStyle(),
                    ) { Text("$i") }
                }
            },
        )
    }
}

/** Equal-width [columns] grid; children placed row-major; rows are intrinsic height. */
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
    val totalW = availableWidth.let { if (it > 0f) it else cellW * cols + gap * (cols - 1) }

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
                val p = placeables[idx]
                p.place(col * (cellW + gap), y, cellW, rowH)
            }
            y += rowH + gap
        }
    }
}

private fun cellStyle(): StyleSpec = style {
    borderWidth = 1.dp
    borderColor = Color(0xFF3D5AFEu)
}
