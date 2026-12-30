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
import dev.babananick.birch.showcase.views.ViewsTab

fun main(args: Array<String>) {
    var cssPath: String? = null
    var showDevTools = false
    var initialTab = ViewsTab.RESOURCES
    var i = 0
    while (i < args.size) {
        when (args[i]) {
            "--css" -> if (i + 1 < args.size) {
                cssPath = args[i + 1]
                i++
            }
            "--devtools" -> showDevTools = true
            "--tab" -> if (i + 1 < args.size) {
                initialTab = parseTab(args[i + 1]) ?: ViewsTab.RESOURCES
                i++
            }
        }
        i++
    }

    BirchGtk.runWindow(
        title = "Birch Views Showcase (GTK4)",
        width = 520,
        height = 700,
        userCssPath = cssPath,
    ) {
        if (showDevTools) {
            Box(modifier = Modifier.grow(1f)) {
                ViewsShowcaseApp(initialTab = initialTab)
                DevOverlay(
                    modifier = Modifier
                        .align(Alignment2D.BottomEnd)
                        .padding(12.dp),
                )
            }
        } else {
            ViewsShowcaseApp(initialTab = initialTab)
        }
    }
}

private fun parseTab(value: String): ViewsTab? = when (value.trim().lowercase()) {
    "resources" -> ViewsTab.RESOURCES
    "images" -> ViewsTab.IMAGES
    "lazy" -> ViewsTab.LAZY
    "grids" -> ViewsTab.GRIDS
    "birch_views", "views" -> ViewsTab.BIRCH_VIEWS
    "overlays" -> ViewsTab.OVERLAYS
    "flow" -> ViewsTab.FLOW
    "custom_layout", "custom" -> ViewsTab.CUSTOM_LAYOUT
    "text_fields", "text-fields" -> ViewsTab.TEXT_FIELDS
    else -> null
}
