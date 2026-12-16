@file:OptIn(kotlinx.cinterop.ExperimentalForeignApi::class)

package dev.babananick.birch.gtk

import dev.babananick.birch.gtk.cinterop.GtkCssProvider
import dev.babananick.birch.gtk.cinterop.birch_gtk_css_provider_load_path
import dev.babananick.birch.gtk.cinterop.birch_gtk_css_provider_load_string
import dev.babananick.birch.gtk.cinterop.birch_gtk_css_provider_new
import dev.babananick.birch.gtk.cinterop.birch_gtk_display_add_css_provider
import dev.babananick.birch.gtk.cinterop.birch_gtk_display_remove_css_provider
import dev.babananick.birch.gtk.cinterop.birch_gtk_object_ref
import dev.babananick.birch.gtk.cinterop.birch_gtk_object_unref
import kotlinx.cinterop.CPointer

/**
 * Installs the Stage 2 `birch-resources-gtk[-dark].css` pack on a GTK display.
 * Replace it on device-theme changes; colors remain available as `@res_<name>`.
 * Returns a handle that can be removed when the resource pack is no longer used.
 */
public class BirchGtkResourceStyle internal constructor(
    private val display: CPointer<dev.babananick.birch.gtk.cinterop.GdkDisplay>,
    private val provider: CPointer<GtkCssProvider>,
) {
    private var removed = false

    public fun remove() {
        if (removed) return
        removed = true
        birch_gtk_display_remove_css_provider(display, provider)
        birch_gtk_object_unref(provider)
        birch_gtk_object_unref(display)
    }
}

/** Mounts generated GTK resource CSS at the same priority as Birch theme tokens. */
public fun mountBirchGtkResourceStyles(
    display: CPointer<dev.babananick.birch.gtk.cinterop.GdkDisplay>,
    css: String? = null,
    path: String? = null,
): BirchGtkResourceStyle? {
    require(css != null || path != null) { "Provide generated resource CSS text or a stylesheet path" }
    val provider = birch_gtk_css_provider_new() ?: return null
    val loaded = if (path != null) birch_gtk_css_provider_load_path(provider, path) != 0 else {
        birch_gtk_css_provider_load_string(provider, css.orEmpty())
        true
    }
    if (!loaded) {
        birch_gtk_object_unref(provider)
        return null
    }
    birch_gtk_object_ref(display)
    birch_gtk_display_add_css_provider(display, provider, PRIORITY_THEME_TOKENS)
    return BirchGtkResourceStyle(display, provider)
}
