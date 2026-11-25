package birch.example.gtk

import birch.core.devtools.DevOverlay
import birch.core.ui.Alignment2D
import birch.core.ui.Modifier
import birch.core.ui.dp
import birch.core.ui.grow
import birch.core.ui.padding
import birch.core.widgets.Box
import birch.example.samples.DemoSelection
import birch.gtk.BirchGtk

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
