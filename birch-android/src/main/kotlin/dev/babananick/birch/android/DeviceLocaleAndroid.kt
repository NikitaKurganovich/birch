package dev.babananick.birch.android

import androidx.compose.runtime.Composable
import androidx.compose.ui.platform.LocalConfiguration
import dev.babananick.birch.core.style.DeviceLocale

/** Observes ordered locale preferences from the current Android configuration. */
@Composable
public fun rememberDeviceLocale(): DeviceLocale {
    val locales = LocalConfiguration.current.locales
    val tags = List(locales.size()) { index -> locales[index].toLanguageTag() }
    return if (tags.isEmpty()) DeviceLocale.Default else DeviceLocale(tags)
}
