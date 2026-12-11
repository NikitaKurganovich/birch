package dev.babananick.birch.compose

import androidx.compose.runtime.Composable
import androidx.compose.ui.UiComposable
import dev.babananick.birch.core.style.DeviceLocale

/** Reads the current host locale preferences and subscribes to host changes where available. */
@Composable
@UiComposable
internal expect fun rememberHostDeviceLocale(): DeviceLocale
