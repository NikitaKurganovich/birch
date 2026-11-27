package birch.showcase.interop.web

import birch.core.devtools.DevOverlay
import birch.core.ui.Arrangement
import birch.core.ui.Modifier
import birch.core.ui.dp
import birch.core.ui.grow
import birch.core.widgets.Column
import birch.showcase.interop.InteropShowcaseApp
import birch.web.startBirchWeb

public fun main() {
    startBirchWeb(containerId = "birch-root") {
        Column(modifier = Modifier.grow(1f), arrangement = Arrangement.spacedBy(12.dp)) {
            InteropShowcaseApp()
            DevOverlay()
        }
    }
}
