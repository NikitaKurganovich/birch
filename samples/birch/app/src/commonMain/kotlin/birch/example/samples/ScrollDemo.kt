package birch.example.samples

import androidx.compose.runtime.Composable
import birch.core.BirchComposable
import birch.core.style.StyleSpec
import birch.core.style.style
import birch.core.ui.Arrangement
import birch.core.ui.Color
import birch.core.ui.Modifier
import birch.core.ui.dp
import birch.core.ui.grow
import birch.core.ui.padding
import birch.core.widgets.Button
import birch.core.widgets.Column
import birch.core.widgets.ScrollableColumn
import birch.core.widgets.Text

/**
 * Scroll acceptance artifact: a ScrollableColumn with a visible viewport border
 * inside a fixed-ish layout, plus a Button below it (outside the scroll) so the
 * scroll extent and clipping are obvious. Mount it via DemoSelection "Scroll"
 * and compare rendering across web / Android / raylib.
 */
@Composable
@BirchComposable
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

private fun titleStyle() = birch.core.ui.TextStyle(fontSize = 20.dp)
