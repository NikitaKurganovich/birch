package dev.babananick.birch.compose

import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.UiComposable
import dev.babananick.birch.core.style.DeviceLocale
import dev.babananick.birch.web.currentBrowserDeviceLocale
import kotlinx.browser.window
import org.w3c.dom.events.Event

@Composable
@UiComposable
internal actual fun rememberHostDeviceLocale(): DeviceLocale {
    var locale by remember { mutableStateOf(currentBrowserDeviceLocale()) }
    DisposableEffect(Unit) {
        val listener: (Event) -> Unit = { locale = currentBrowserDeviceLocale() }
        window.addEventListener("languagechange", listener)
        onDispose { window.removeEventListener("languagechange", listener) }
    }
    return locale
}
