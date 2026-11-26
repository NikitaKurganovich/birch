package birch.example.samples

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import birch.core.BirchComposable
import birch.core.ui.Arrangement
import birch.core.ui.Modifier
import birch.core.ui.dp
import birch.core.ui.grow
import birch.core.ui.padding
import birch.core.ui.safeArea
import birch.core.widgets.Button
import birch.core.widgets.Column
import birch.core.widgets.Row
import birch.core.widgets.Text

@Composable
@BirchComposable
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
        }
        Row(arrangement = Arrangement.SpaceAround) {
            Button(onClick = { currentType = Types.SCROLL }) {
                Text("Scroll")
            }
            Button(onClick = { currentType = Types.LAZY }) {
                Text("Lazy")
            }
            Button(onClick = { currentType = Types.INTEROP }) {
                Text("Interop")
            }
        }
        when (currentType) {
            Types.COUNTER -> CounterApp()
            Types.ANIMATION -> AnimationDemo()
            Types.LAYOUT -> LayoutGallery()
            Types.SCROLL -> ScrollDemo()
            Types.LAZY -> LazyDemo()
            Types.INTEROP -> InteropDemo()
        }
    }
}

private enum class Types {
    COUNTER, ANIMATION, LAYOUT, SCROLL, LAZY, INTEROP
}