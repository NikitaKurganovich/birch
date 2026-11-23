package birch.example.web

import birch.core.devtools.DevOverlay
import birch.core.ui.Arrangement
import birch.core.ui.Modifier
import birch.core.ui.dp
import birch.core.ui.grow
import birch.core.widgets.Column
import birch.example.samples.DemoSelection
import birch.web.startBirchWeb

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
