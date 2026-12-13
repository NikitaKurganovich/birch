package dev.babananick.birch.showcase.views.web

import dev.babananick.birch.core.devtools.DevOverlay
import dev.babananick.birch.core.ui.Arrangement
import dev.babananick.birch.core.ui.Modifier
import dev.babananick.birch.core.ui.dp
import dev.babananick.birch.core.ui.grow
import dev.babananick.birch.core.widgets.Column
import dev.babananick.birch.showcase.views.ViewsShowcaseApp
import dev.babananick.birch.showcase.views.resources.ViewsResWeb
import dev.babananick.birch.web.startBirchWeb

public fun main() {
    ViewsResWeb.registerRuntimeResources()
    startBirchWeb(containerId = "birch-root") {
        Column(modifier = Modifier.grow(1f), arrangement = Arrangement.spacedBy(12.dp)) {
            ViewsShowcaseApp()
            DevOverlay()
        }
    }
}
