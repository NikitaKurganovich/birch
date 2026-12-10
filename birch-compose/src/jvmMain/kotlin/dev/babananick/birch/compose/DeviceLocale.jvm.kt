package dev.babananick.birch.compose

import androidx.compose.runtime.Composable
import androidx.compose.ui.UiComposable
import dev.babananick.birch.core.style.DeviceLocale
import java.util.Locale

@Composable
@UiComposable
internal actual fun rememberHostDeviceLocale(): DeviceLocale =
    DeviceLocale(listOf(Locale.getDefault().toLanguageTag()))
