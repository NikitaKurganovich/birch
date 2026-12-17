package dev.babananick.birch.compose

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.UiComposable
import dev.babananick.birch.core.style.DeviceLocale
import java.util.Locale

@Composable
@UiComposable
internal actual fun rememberHostDeviceLocale(): DeviceLocale = remember {
    // The desktop JVM locale is read once per composition slot: reading a fresh
    // value every recomposition would return a new unequal DeviceLocale and
    // defeat state-driven updates.
    DeviceLocale(listOf(Locale.getDefault().toLanguageTag()))
}
