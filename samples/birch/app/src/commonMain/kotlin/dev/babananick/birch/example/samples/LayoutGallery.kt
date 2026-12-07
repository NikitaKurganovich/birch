package dev.babananick.birch.example.samples

import androidx.compose.runtime.Composable
import dev.babananick.birch.core.style.SolidColor
import dev.babananick.birch.core.style.StyleSpec
import dev.babananick.birch.core.style.style
import dev.babananick.birch.core.ui.Arrangement
import dev.babananick.birch.core.ui.Alignment2D
import dev.babananick.birch.core.ui.Alignment
import dev.babananick.birch.core.ui.Color
import dev.babananick.birch.core.ui.Dp
import dev.babananick.birch.core.ui.Modifier
import dev.babananick.birch.core.ui.dp
import dev.babananick.birch.core.ui.grow
import dev.babananick.birch.core.ui.height
import dev.babananick.birch.core.ui.padding
import dev.babananick.birch.core.ui.size
import dev.babananick.birch.core.ui.width
import dev.babananick.birch.core.widgets.Box
import dev.babananick.birch.core.widgets.Column
import dev.babananick.birch.core.widgets.Row
import dev.babananick.birch.core.widgets.ScrollableColumn
import dev.babananick.birch.core.widgets.Text

/**
 * Layout acceptance artifact: exercises every arrangement mode, cross-axis
 * alignment, and Box anchor. Mount it via the samples module (web `#layout`
 * routing / DemoSelection "Layout") and compare rendering across
 * web / Android / GTK4.
 *
 * Every demo container carries a faint tint plus a 1px border so the space each
 * layout mode allocates is actually visible (paint-only — it can't distort the
 * layout under test).
 */
@Composable
public fun LayoutGallery() {
    ScrollableColumn(
        modifier = Modifier.padding(all = 16.dp).grow(1f),
        arrangement = Arrangement.spacedBy(12.dp),
    ) {
        Text("Layout gallery", textStyle = titleStyle())

        arrangementSection("SpacedBy(8)", Arrangement.spacedBy(8.dp))
        arrangementSection("Start", Arrangement.Start)
        arrangementSection("End", Arrangement.End)
        arrangementSection("Center", Arrangement.Center)
        arrangementSection("SpaceBetween", Arrangement.SpaceBetween)
        arrangementSection("SpaceAround", Arrangement.SpaceAround)
        arrangementSection("SpaceEvenly", Arrangement.SpaceEvenly)
        // Cross-axis variants: an explicit height is what makes them visible —
        // a wrap-height row would render them identically to SpacedBy(8).
        arrangementSection("SpacedBy(8, Center)", Arrangement.spacedBy(8.dp, Alignment.Center), height = 56.dp)
        arrangementSection("SpacedBy(8, End)", Arrangement.spacedBy(8.dp, Alignment.End), height = 56.dp)

        Text("Cross-axis alignment (Row)", textStyle = titleStyle())
        Row(arrangement = Arrangement.SpaceBetween) {
            alignmentRow(Alignment.Start)
            alignmentRow(Alignment.Center)
            alignmentRow(Alignment.End)
        }

        Text("SpacedBy with alignment override", textStyle = titleStyle())
        // Explicit height: the point of this section is cross-axis placement,
        // which needs a tall container to be visible (a wrap-height row would
        // be a thin line and the Center/End difference invisible).
        Row(
            modifier = Modifier.height(64.dp),
            arrangement = Arrangement.spacedBy(8.dp, Alignment.Center),
            style = demoExtentStyle(),
        ) {
            Text("tall\nbox", textStyle = captionStyle())
            Text("centered")
        }
        Row(
            modifier = Modifier.height(64.dp),
            arrangement = Arrangement.spacedBy(8.dp, Alignment.End),
            style = demoExtentStyle(),
        ) {
            Text("tall\nbox", textStyle = captionStyle())
            Text("end-aligned")
        }

        Text("Box anchors", textStyle = titleStyle())
        Column(arrangement = Arrangement.spacedBy(8.dp)) {
            Row(arrangement = Arrangement.spacedBy(8.dp)) {
                anchorBox(Alignment2D.TopStart)
                anchorBox(Alignment2D.TopCenter)
                anchorBox(Alignment2D.TopEnd)
            }
            Row(arrangement = Arrangement.spacedBy(8.dp)) {
                anchorBox(Alignment2D.CenterStart)
                anchorBox(Alignment2D.Center)
                anchorBox(Alignment2D.CenterEnd)
            }
            Row(arrangement = Arrangement.spacedBy(8.dp)) {
                anchorBox(Alignment2D.BottomStart)
                anchorBox(Alignment2D.BottomCenter)
                anchorBox(Alignment2D.BottomEnd)
            }
        }

        Text("Box grow child fills", textStyle = titleStyle())
        // The Box has an explicit height and NO grow: grow on a direct child
        // of a scroll column would add flex-grow + min-height:0 on web, letting
        // the oversubscribed viewport crush it to a line. The CHILD's grow is
        // the demo: it fills the fixed-size Box on every renderer.
        Box(modifier = Modifier.height(88.dp), style = demoExtentStyle()) {
            Column(
                modifier = Modifier.grow(1f),
                arrangement = Arrangement.Center,
                alignment = Alignment.Center,
            ) {
                Text("fills the Box")
            }
        }
    }
}

/** Faint fill + 1px accent border marking the extent of a demo container. */
private fun demoExtentStyle(): StyleSpec = style {
    background = SolidColor(Color(alpha = 0.08f, red = 0.2f, green = 0.5f, blue = 0.9f))
    borderWidth = 1.dp
    borderColor = Color(0xFF3D5AFEu)
}

@Composable
private fun arrangementSection(name: String, arrangement: Arrangement, height: Dp? = null) {
    Column(arrangement = Arrangement.spacedBy(2.dp)) {
        Text(name, textStyle = captionStyle())
        // No `grow`: the demo Row must wrap its content height. Vertical weight
        // inside a wrap-content column measures zero (Android), and flex-grow
        // with min-height:0 lets the scroll viewport crush it (web). Width
        // comes from the parent Column's Fill alignment. `height` is only for
        // the cross-axis-alignment variants, which are invisible without it.
        Row(
            modifier = height?.let { Modifier.height(it) } ?: Modifier,
            arrangement = arrangement,
            style = demoExtentStyle(),
        ) {
            Text("A")
            Text("BB")
            Text("CCC")
        }
    }
}

@Composable
private fun alignmentRow(alignment: Alignment) {
    Row(
        modifier = Modifier.height(48.dp).grow(1f),
        alignment = alignment,
        style = demoExtentStyle(),
    ) {
        Text("Xy")
    }
}

@Composable
private fun anchorBox(anchor: Alignment2D) {
    Box(alignment = anchor, modifier = Modifier.size(48.dp, 48.dp).grow(1f), style = demoExtentStyle()) {
        Text("O", textStyle = captionStyle())
    }
}

private fun titleStyle() = dev.babananick.birch.core.ui.TextStyle(fontSize = 20.dp)
private fun captionStyle() = dev.babananick.birch.core.ui.TextStyle(fontSize = 12.dp)
