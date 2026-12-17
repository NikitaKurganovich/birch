package dev.babananick.birch.android

import android.os.Build
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalConfiguration
import dev.babananick.birch.core.style.DeviceLocale

/** Observes ordered locale preferences from the current Android configuration. */
@Composable
public fun rememberDeviceLocale(): DeviceLocale {
    val configuration = LocalConfiguration.current
    return remember(configuration) {
        val tags = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
            // `Configuration.getLocales()`/`LocaleList` are API 24+; minSdk is 23.
            val locales = configuration.locales
            List(locales.size()) { index -> locales[index].toLanguageTag() }
                .mapNotNull { it.takeIf { tag -> tag.isNotBlank() } }
        } else {
            @Suppress("DEPRECATION")
            listOfNotNull(configuration.locale?.toLanguageTag()?.takeIf { it.isNotBlank() })
        }
        if (tags.isEmpty()) DeviceLocale.Default else DeviceLocale(tags)
    }
}
