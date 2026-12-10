@file:OptIn(kotlinx.cinterop.ExperimentalForeignApi::class)

package dev.babananick.birch.compose

import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.UiComposable
import dev.babananick.birch.core.style.DeviceLocale
import platform.Foundation.NSCurrentLocaleDidChangeNotification
import platform.Foundation.NSLocale
import platform.Foundation.NSNotificationCenter
import platform.Foundation.NSOperationQueue
import platform.Foundation.preferredLanguages

@Composable
@UiComposable
internal actual fun rememberHostDeviceLocale(): DeviceLocale {
    var locale by remember { mutableStateOf(readAppleDeviceLocale()) }
    DisposableEffect(Unit) {
        val center = NSNotificationCenter.defaultCenter
        val token = center.addObserverForName(
            name = NSCurrentLocaleDidChangeNotification,
            obj = null,
            queue = NSOperationQueue.mainQueue,
        ) { locale = readAppleDeviceLocale() }
        onDispose { center.removeObserver(token) }
    }
    return locale
}

private fun readAppleDeviceLocale(): DeviceLocale {
    val tags = NSLocale.preferredLanguages.mapNotNull { (it as? String)?.takeIf(String::isNotBlank) }
    return if (tags.isEmpty()) DeviceLocale.Default else DeviceLocale(tags)
}
