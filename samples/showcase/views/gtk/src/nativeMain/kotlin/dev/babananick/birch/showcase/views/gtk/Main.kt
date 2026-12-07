package dev.babananick.birch.showcase.views.gtk

import dev.babananick.birch.core.devtools.DevOverlay
import dev.babananick.birch.core.ui.Alignment2D
import dev.babananick.birch.core.ui.Modifier
import dev.babananick.birch.core.ui.dp
import dev.babananick.birch.core.ui.grow
import dev.babananick.birch.core.ui.padding
import dev.babananick.birch.core.widgets.Box
import dev.babananick.birch.gtk.BirchGtk
import dev.babananick.birch.showcase.views.ViewsShowcaseApp

fun main(args: Array<String>) {
    var cssPath: String? = null
    var showDevTools = false
    var i = 0
    while (i < args.size) {
        when (args[i]) {
            "--css" -> if (i + 1 < args.size) {
                cssPath = args[i + 1]
                i++
            }
            "--devtools" -> showDevTools = true
        }
        i++
    }

    BirchGtk.runWindow(
        title = "Birch Views Showcase (GTK4)",
        width = 460,
        height = 620,
        userCssPath = cssPath,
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
