package dev.babananick.birch.example.samples

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import dev.babananick.birch.core.ui.Arrangement
import dev.babananick.birch.core.ui.Modifier
import dev.babananick.birch.core.ui.dp
import dev.babananick.birch.core.ui.grow
import dev.babananick.birch.core.ui.padding
import dev.babananick.birch.core.ui.safeArea
import dev.babananick.birch.core.widgets.Button
import dev.babananick.birch.core.widgets.Column
import dev.babananick.birch.core.widgets.Row
import dev.babananick.birch.core.widgets.Text

@Composable
public fun DemoSelection(){
    var currentType by remember { mutableStateOf(Types.COUNTER) }

    Column(
        // Fill the window: a growing ancestor is what bounds demos that inside
        // use `grow` (the scroll viewport in particular) to the visible area.
        // Without this the whole screen measures at intrinsic content height and
        // a scroll container can never be shorter than its content.
        // safeArea keeps the content out of the status bar / camera cutout.
        modifier = Modifier.safeArea().padding(4.dp).grow(1f),
        arrangement = Arrangement.spacedBy(6.dp)
    ) {
        Row(arrangement = Arrangement.SpaceAround) {
            Button(onClick = { currentType = Types.COUNTER }) {
                Text("Counter")
            }
            Button(onClick = { currentType = Types.ANIMATION }) {
                Text("Animation")
            }
            Button(onClick = { currentType = Types.LAYOUT }) {
                Text("Layout")
            }
            Button(onClick = { currentType = Types.SCROLL }) {
                Text("Scroll")
            }
            Button(onClick = { currentType = Types.CUSTOM_LAYOUT }) {
                Text("Custom")
            }
            Button(onClick = { currentType = Types.DIALOGS }) {
                Text("Dialogs")
            }
        }
        when (currentType) {
            Types.COUNTER -> CounterApp()
            Types.ANIMATION -> AnimationDemo()
            Types.LAYOUT -> LayoutGallery()
            Types.SCROLL -> ScrollDemo()
            Types.CUSTOM_LAYOUT -> CustomLayoutDemo()
            Types.DIALOGS -> DialogsDemo()
        }
    }
}

private enum class Types {
    COUNTER, ANIMATION, LAYOUT, SCROLL, DIALOGS, CUSTOM_LAYOUT
}