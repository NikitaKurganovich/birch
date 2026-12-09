package dev.babananick.birch.core.style

import androidx.compose.runtime.Immutable
import androidx.compose.runtime.ProvidableCompositionLocal
import androidx.compose.runtime.staticCompositionLocalOf

/**
 * Device-level locale preference the host reports. [preferredTags] holds
 * BCP-47 language tags in OS priority order, e.g. `listOf("fr-CA", "en-US")`.
 * Consumed by resource resolution (locale matching) and exposed via
 * [LocalDeviceLocale]; observation is the host's job.
 */
@Immutable
public data class DeviceLocale(public val preferredTags: List<String>) {
    public companion object {
        /** Fallback when the host reports nothing; plain English. */
        public val Default: DeviceLocale = DeviceLocale(listOf("en"))
    }
}

/**
 * [DeviceLocale] observed by the host (Android `LocaleList` / `Configuration`,
 * Apple `NSLocale.preferredLanguages` + `NSCurrentLocaleDidChangeNotification`,
 * Web `navigator.languages` + `languagechange`, GTK4 GLib/LC_MESSAGES), or
 * [DeviceLocale.Default] when none was provided. Overridable per subtree with
 * `CompositionLocalProvider(LocalDeviceLocale provides ...)`.
 */
public val LocalDeviceLocale: ProvidableCompositionLocal<DeviceLocale> =
    staticCompositionLocalOf { DeviceLocale.Default }
