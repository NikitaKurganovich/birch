package birch.example.raylib

import birch.core.devtools.DevOverlay
import birch.core.ui.Alignment2D
import birch.core.ui.Modifier
import birch.core.ui.dp
import birch.core.ui.grow
import birch.core.ui.padding
import birch.core.widgets.Box
import birch.example.samples.DemoSelection
import birch.raylib.BirchRaylib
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

    // Ray log noise down; the window itself owns the frame loop (LOG_WARNING == 2 in raylib).
    SetTraceLogLevel(2)
    BirchRaylib.runWindow(
        title = "Birch Demo (raylib)",
        width = 420,
        height = 520,
    ) {
        if (showDevTools) {
            Box(modifier = Modifier.grow(1f)) {
                DemoSelection()
                DevOverlay(
                    modifier = Modifier
                        .align(Alignment2D.BottomEnd)
                        .padding(12.dp),
                )
            }
        } else {
            DemoSelection()
        }
    }
}
