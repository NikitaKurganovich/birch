package dev.babananick.birch.example.web

import dev.babananick.birch.core.devtools.DevOverlay
import dev.babananick.birch.core.ui.Arrangement
import dev.babananick.birch.core.ui.Modifier
import dev.babananick.birch.core.ui.dp
import dev.babananick.birch.core.ui.grow
import dev.babananick.birch.core.widgets.Column
import dev.babananick.birch.example.samples.DemoSelection
import dev.babananick.birch.web.startBirchWeb

/**
 * Browser entry point shared by js(IR) and wasmJs builds: both executable binaries
 * invoke `main` on load (see build.gradle.kts). Mounts the shared DemoSelection into
 * `<div id="birch-root">` of index.html, with the DevTools overlay at the bottom.
 */
public fun main() {
    startBirchWeb(containerId = "birch-root") {
        // Fill the 100vh root so growing demo content (the scroll viewport)
        // is bounded by the window instead of the intrinsic content height.
        Column(modifier = Modifier.grow(1f), arrangement = Arrangement.spacedBy(12.dp)) {
            DemoSelection()
            DevOverlay()
        }
    }
}
