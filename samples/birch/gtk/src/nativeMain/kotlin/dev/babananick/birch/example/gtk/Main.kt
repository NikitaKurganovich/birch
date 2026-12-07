package dev.babananick.birch.example.gtk

import dev.babananick.birch.core.devtools.DevOverlay
import dev.babananick.birch.core.ui.Alignment2D
import dev.babananick.birch.core.ui.Modifier
import dev.babananick.birch.core.ui.dp
import dev.babananick.birch.core.ui.grow
import dev.babananick.birch.core.ui.padding
import dev.babananick.birch.core.widgets.Box
import dev.babananick.birch.example.samples.DemoSelection
import dev.babananick.birch.gtk.BirchGtk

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
        title = "Birch Demo (GTK4)",
        width = 420,
        height = 520,
        userCssPath = cssPath,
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
