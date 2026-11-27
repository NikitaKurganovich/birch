package birch.showcase.views.raylib

import birch.core.devtools.DevOverlay
import birch.core.ui.Alignment2D
import birch.core.ui.Modifier
import birch.core.ui.dp
import birch.core.ui.grow
import birch.core.ui.padding
import birch.core.widgets.Box
import birch.raylib.BirchRaylib
import birch.showcase.views.ViewsShowcaseApp
import kotlinx.cinterop.ExperimentalForeignApi
import raylib.SetTraceLogLevel

@OptIn(ExperimentalForeignApi::class)
fun main(args: Array<String>) {
    var showDevTools = false
    for (arg in args) {
        if (arg == "--devtools") {
            showDevTools = true
        }
    }

    SetTraceLogLevel(2)
    BirchRaylib.runWindow(
        title = "Birch Views Showcase (raylib)",
        width = 460,
        height = 620,
    ) {
        if (showDevTools) {
            Box(modifier = Modifier.grow(1f)) {
                ViewsShowcaseApp()
                DevOverlay(
                    modifier = Modifier
                        .align(Alignment2D.BottomEnd)
                        .padding(12.dp),
                )
            }
        } else {
            ViewsShowcaseApp()
        }
    }
}
