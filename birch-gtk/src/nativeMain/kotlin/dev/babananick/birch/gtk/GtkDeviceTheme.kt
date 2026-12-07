@file:OptIn(kotlinx.cinterop.ExperimentalForeignApi::class)

package dev.babananick.birch.gtk

import androidx.compose.runtime.MutableState
import androidx.compose.runtime.State
import androidx.compose.runtime.mutableStateOf
import dev.babananick.birch.core.style.DeviceTheme
import dev.babananick.birch.gtk.cinterop.GtkSettings
import dev.babananick.birch.gtk.cinterop.birch_gtk_settings_get_default
import dev.babananick.birch.gtk.cinterop.birch_gtk_settings_is_dark
import dev.babananick.birch.gtk.cinterop.birch_gtk_settings_on_theme_change
import dev.babananick.birch.gtk.cinterop.birch_gtk_signal_disconnect
import kotlinx.cinterop.COpaquePointer
import kotlinx.cinterop.CPointer
import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.cinterop.StableRef
import kotlinx.cinterop.asStableRef
import kotlinx.cinterop.staticCFunction

private val themeChangeDisposeCallback = staticCFunction { ptr: COpaquePointer? ->
    ptr?.asStableRef<Any>()?.dispose()
    Unit
}

private val themeChangedCallback = staticCFunction { ptr: COpaquePointer? ->
    val observer = ptr?.asStableRef<GtkDeviceThemeObserver>()?.get()
    observer?.refresh()
    Unit
}

/**
 * Observes `GtkSettings` (`gtk-interface-color-scheme`, `gtk-application-prefer-dark-theme`,
 * and `gtk-theme-name`) and exposes live updates through [state]. Falls back safely to
 * [DeviceTheme.Light] on headless / tiling environments without a settings daemon.
 */
internal class GtkDeviceThemeObserver(
    private val onThemeChanged: ((DeviceTheme) -> Unit)? = null,
) {
    private val settings: CPointer<GtkSettings>? = birch_gtk_settings_get_default()
    private val mutableState: MutableState<DeviceTheme> = mutableStateOf(readDeviceTheme())
    private val handlerIds = mutableListOf<ULong>()
    private var disposed: Boolean = false

    val state: State<DeviceTheme> get() = mutableState

    init {
        if (settings != null) {
            val props = listOf(
                "gtk-interface-color-scheme",
                "gtk-application-prefer-dark-theme",
                "gtk-theme-name",
            )
            for (prop in props) {
                val ref = StableRef.create(this)
                val id = birch_gtk_settings_on_theme_change(
                    settings,
                    prop,
                    themeChangedCallback,
                    ref.asCPointer(),
                    themeChangeDisposeCallback,
                )
                if (id != 0uL) {
                    handlerIds.add(id)
                } else {
                    ref.dispose()
                }
            }
        }
    }

    private fun readDeviceTheme(): DeviceTheme =
        if (settings != null && birch_gtk_settings_is_dark(settings) != 0) {
            DeviceTheme.Dark
        } else {
            DeviceTheme.Light
        }

    internal fun refresh() {
        if (disposed) return
        val next = readDeviceTheme()
        if (mutableState.value != next) {
            mutableState.value = next
            onThemeChanged?.invoke(next)
        }
    }

    fun dispose() {
        if (disposed) return
        disposed = true
        if (settings != null) {
            for (id in handlerIds) {
                birch_gtk_signal_disconnect(settings, id)
            }
        }
        handlerIds.clear()
    }
}
