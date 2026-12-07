package dev.babananick.birch.showcase.views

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
import dev.babananick.birch.core.widgets.FlowRow
import dev.babananick.birch.core.widgets.Text

private enum class ViewsTab {
    LAZY,
    GRIDS,
    BIRCH_VIEWS,
    OVERLAYS,
    IMAGES,
    FLOW,
    CUSTOM_LAYOUT,
}

/**
 * Pure-Birch showcase for Birch-specific view and virtualization capabilities
 * (`LazyColumn`/`LazyRow`, virtualized multi-column grids, `Paint` surfaces,
 * typed `birchTheme` tokens, 2D `Box` overlays, and `DevOverlay`).
 */
@Composable
public fun ViewsShowcaseApp() {
    var activeTab by remember { mutableStateOf(ViewsTab.LAZY) }

    Column(
        modifier = Modifier.safeArea().padding(8.dp).grow(1f),
        arrangement = Arrangement.spacedBy(8.dp),
    ) {
        FlowRow(arrangement = Arrangement.spacedBy(8.dp), crossAxisSpacing = 8.dp) {
            Button(onClick = { activeTab = ViewsTab.LAZY }) {
                Text("Lazy Lists")
            }
            Button(onClick = { activeTab = ViewsTab.GRIDS }) {
                Text("Grids")
            }
            Button(onClick = { activeTab = ViewsTab.BIRCH_VIEWS }) {
                Text("Birch Views")
            }
            Button(onClick = { activeTab = ViewsTab.OVERLAYS }) {
                Text("Overlays")
            }
            Button(onClick = { activeTab = ViewsTab.IMAGES }) {
                Text("Images")
            }
            Button(onClick = { activeTab = ViewsTab.FLOW }) {
                Text("Flow")
            }
            Button(onClick = { activeTab = ViewsTab.CUSTOM_LAYOUT }) {
                Text("Custom Layout")
            }
        }
        when (activeTab) {
            ViewsTab.LAZY -> LazyDemo()
            ViewsTab.GRIDS -> GridDemo()
            ViewsTab.BIRCH_VIEWS -> BirchViewsDemo()
            ViewsTab.OVERLAYS -> OverlaysDemo()
            ViewsTab.IMAGES -> ImageDemo()
            ViewsTab.FLOW -> FlowDemo()
            ViewsTab.CUSTOM_LAYOUT -> CustomLayoutDemo()
        }
    }
}
