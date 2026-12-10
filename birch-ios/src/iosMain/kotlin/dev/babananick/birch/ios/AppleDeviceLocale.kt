@file:OptIn(kotlinx.cinterop.ExperimentalForeignApi::class)

package dev.babananick.birch.ios

import androidx.compose.runtime.State
import androidx.compose.runtime.mutableStateOf
import dev.babananick.birch.core.style.DeviceLocale
import platform.Foundation.NSCurrentLocaleDidChangeNotification
import platform.Foundation.NSLocale
import platform.Foundation.NSNotificationCenter
import platform.Foundation.NSObjectProtocol
import platform.Foundation.NSOperationQueue
import platform.Foundation.preferredLanguages

internal fun readAppleDeviceLocale(): DeviceLocale {
    val tags = NSLocale.preferredLanguages.mapNotNull { (it as? String)?.takeIf(String::isNotBlank) }
    return if (tags.isEmpty()) DeviceLocale.Default else DeviceLocale(tags)
}

internal class AppleDeviceLocaleObserver {
    private val mutableState = mutableStateOf(readAppleDeviceLocale())
    private val center = NSNotificationCenter.defaultCenter
    private var token: NSObjectProtocol? = null

    val state: State<DeviceLocale> get() = mutableState

    fun start() {
        if (token != null) return
        mutableState.value = readAppleDeviceLocale()
        token = center.addObserverForName(
            name = NSCurrentLocaleDidChangeNotification,
            obj = null,
            queue = NSOperationQueue.mainQueue,
        ) { mutableState.value = readAppleDeviceLocale() }
    }

    fun dispose() {
        token?.let(center::removeObserver)
        token = null
    }
}
