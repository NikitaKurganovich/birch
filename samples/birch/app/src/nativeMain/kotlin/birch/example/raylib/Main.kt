package birch.example.raylib

import birch.example.samples.DemoSelection
import birch.raylib.BirchRaylib
import kotlinx.cinterop.ExperimentalForeignApi
import raylib.SetTraceLogLevel

@OptIn(ExperimentalForeignApi::class)
fun main(args: Array<String>) {
    // Ray log noise down; the window itself owns the frame loop (LOG_WARNING == 2 in raylib).
    SetTraceLogLevel(2)
    BirchRaylib.runWindow(
        title = "Birch Demo",
        width = 420,
        height = 520,
        content = {
            DemoSelection()
        },
    )
}
