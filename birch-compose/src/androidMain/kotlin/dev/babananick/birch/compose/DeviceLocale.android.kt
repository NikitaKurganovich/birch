package dev.babananick.birch.compose

import androidx.compose.runtime.Composable
import androidx.compose.ui.UiComposable
import androidx.compose.ui.platform.LocalConfiguration
import dev.babananick.birch.core.style.DeviceLocale

@Composable
@UiComposable
internal actual fun rememberHostDeviceLocale(): DeviceLocale {
    val locales = LocalConfiguration.current.locales
    val tags = List(locales.size()) { index -> locales[index].toLanguageTag() }
    return if (tags.isEmpty()) DeviceLocale.Default else DeviceLocale(tags)
}
