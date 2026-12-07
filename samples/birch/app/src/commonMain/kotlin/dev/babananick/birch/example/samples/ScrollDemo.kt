package dev.babananick.birch.example.samples

import androidx.compose.runtime.Composable
import dev.babananick.birch.core.style.StyleSpec
import dev.babananick.birch.core.style.style
import dev.babananick.birch.core.ui.Arrangement
import dev.babananick.birch.core.ui.Color
import dev.babananick.birch.core.ui.Modifier
import dev.babananick.birch.core.ui.dp
import dev.babananick.birch.core.ui.grow
import dev.babananick.birch.core.ui.padding
import dev.babananick.birch.core.widgets.Button
import dev.babananick.birch.core.widgets.Column
import dev.babananick.birch.core.widgets.ScrollableColumn
import dev.babananick.birch.core.widgets.Text

/**
 * Scroll acceptance artifact: a ScrollableColumn with a visible viewport border
 * inside a fixed-ish layout, plus a Button below it (outside the scroll) so the
 * scroll extent and clipping are obvious. Mount it via DemoSelection "Scroll"
 * and compare rendering across web / Android / GTK4.
 */
@Composable
public fun ScrollDemo() {
    Column(
        modifier = Modifier.padding(all = 16.dp).grow(1f),
        arrangement = Arrangement.spacedBy(12.dp),
    ) {
        Text("Scroll demo", textStyle = titleStyle())

        ScrollableColumn(
            modifier = Modifier.grow(1f),
            arrangement = Arrangement.spacedBy(6.dp),
            style = scrollViewportStyle(),
        ) {
            for (i in 0 until 60) {
                Text("row $i")
            }
        }

        Button(onClick = {}) {
            Text("Scroll")
        }
    }
}

/** 1px accent border marking the scroll viewport's extent. */
private fun scrollViewportStyle(): StyleSpec = style {
    borderWidth = 1.dp
    borderColor = Color(0xFF3D5AFEu)
}

private fun titleStyle() = dev.babananick.birch.core.ui.TextStyle(fontSize = 20.dp)
