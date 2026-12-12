package dev.babananick.birch.compose

import android.os.Build
import androidx.compose.runtime.Composable
import androidx.compose.ui.UiComposable
import androidx.compose.ui.platform.LocalConfiguration
import dev.babananick.birch.core.style.DeviceLocale

@Composable
@UiComposable
internal actual fun rememberHostDeviceLocale(): DeviceLocale {
    val configuration = LocalConfiguration.current
    val tags = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
        // `Configuration.getLocales()`/`LocaleList` are API 24+; minSdk is 23.
        val locales = configuration.locales
        List(locales.size()) { index -> locales[index].toLanguageTag() }
    } else {
        @Suppress("DEPRECATION")
        listOfNotNull(configuration.locale?.toLanguageTag())
    }
    return if (tags.isEmpty()) DeviceLocale.Default else DeviceLocale(tags)
}
