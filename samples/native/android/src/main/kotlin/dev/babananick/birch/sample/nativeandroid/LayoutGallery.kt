package dev.babananick.birch.sample.nativeandroid

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

@Composable
fun LayoutGallery(modifier: Modifier = Modifier) {
    Column(
        modifier = modifier
            .fillMaxWidth()
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Text("Layout gallery", fontSize = 20.sp)

        ArrangementSection("SpacedBy(8)", Arrangement.spacedBy(8.dp))
        ArrangementSection("Start", Arrangement.Start)
        ArrangementSection("End", Arrangement.End)
        ArrangementSection("Center", Arrangement.Center)
        ArrangementSection("SpaceBetween", Arrangement.SpaceBetween)
        ArrangementSection("SpaceAround", Arrangement.SpaceAround)
        ArrangementSection("SpaceEvenly", Arrangement.SpaceEvenly)
        ArrangementSection(
            "SpacedBy(8, Center)",
            Arrangement.spacedBy(8.dp),
            height = 56.dp,
            verticalAlignment = Alignment.CenterVertically,
        )
        ArrangementSection(
            "SpacedBy(8, End)",
            Arrangement.spacedBy(8.dp),
            height = 56.dp,
            verticalAlignment = Alignment.Bottom,
        )

        Text("Cross-axis alignment (Row)", fontSize = 20.sp)
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            AlignmentRow(Alignment.Top, Modifier.weight(1f))
            AlignmentRow(Alignment.CenterVertically, Modifier.weight(1f))
            AlignmentRow(Alignment.Bottom, Modifier.weight(1f))
        }

        Text("SpacedBy with alignment override", fontSize = 20.sp)
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(64.dp)
                .demoExtentModifier(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text("tall\nbox", fontSize = 12.sp)
            Text("centered")
        }
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(64.dp)
                .demoExtentModifier(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.Bottom,
        ) {
            Text("tall\nbox", fontSize = 12.sp)
            Text("end-aligned")
        }

        Text("Box anchors", fontSize = 20.sp)
        Column(
            modifier = Modifier.fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                AnchorBox(Alignment.TopStart, Modifier.weight(1f))
                AnchorBox(Alignment.TopCenter, Modifier.weight(1f))
                AnchorBox(Alignment.TopEnd, Modifier.weight(1f))
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                AnchorBox(Alignment.CenterStart, Modifier.weight(1f))
                AnchorBox(Alignment.Center, Modifier.weight(1f))
                AnchorBox(Alignment.CenterEnd, Modifier.weight(1f))
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                AnchorBox(Alignment.BottomStart, Modifier.weight(1f))
                AnchorBox(Alignment.BottomCenter, Modifier.weight(1f))
                AnchorBox(Alignment.BottomEnd, Modifier.weight(1f))
            }
        }

        Text("Box grow child fills", fontSize = 20.sp)
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(88.dp)
                .demoExtentModifier(),
        ) {
            Column(
                modifier = Modifier.fillMaxSize(),
                verticalArrangement = Arrangement.Center,
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Text("fills the Box")
            }
        }
    }
}

private fun Modifier.demoExtentModifier(): Modifier =
    background(Color(red = 0.2f, green = 0.5f, blue = 0.9f, alpha = 0.08f))
        .border(1.dp, Color(0xFF3D5AFE))

@Composable
private fun ArrangementSection(
    name: String,
    arrangement: Arrangement.Horizontal,
    height: Dp? = null,
    verticalAlignment: Alignment.Vertical = Alignment.Top,
) {
    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        Text(name, fontSize = 12.sp)
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .then(if (height != null) Modifier.height(height) else Modifier.height(IntrinsicSize.Min))
                .demoExtentModifier(),
            horizontalArrangement = arrangement,
            verticalAlignment = verticalAlignment,
        ) {
            Text("A")
            Text("BB")
            Text("CCC")
        }
    }
}

@Composable
private fun AlignmentRow(
    alignment: Alignment.Vertical,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier = modifier
            .height(48.dp)
            .demoExtentModifier(),
        verticalAlignment = alignment,
    ) {
        Text("Xy")
    }
}

@Composable
private fun AnchorBox(
    anchor: Alignment,
    modifier: Modifier = Modifier,
) {
    Box(
        modifier = modifier
            .height(48.dp)
            .demoExtentModifier(),
        contentAlignment = anchor,
    ) {
        Text("O", fontSize = 12.sp)
    }
}
