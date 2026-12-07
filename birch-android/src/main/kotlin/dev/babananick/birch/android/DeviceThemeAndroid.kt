package dev.babananick.birch.android

import android.content.res.Configuration
import androidx.compose.runtime.Composable
import androidx.compose.ui.platform.LocalConfiguration
import dev.babananick.birch.core.style.DeviceTheme

/**
 * Observes the host configuration's night mode (ROADMAP C2). Reading
 * [LocalConfiguration] subscribes to configuration changes, so the returned
 * [DeviceTheme] tracks dark-mode switches live. Observation only — applying the
 * matching preset theme remains the app's decision (`rememberPresetTheme`).
 */
@Composable
public fun rememberDeviceTheme(): DeviceTheme {
    val uiMode = LocalConfiguration.current.uiMode
    return if (uiMode and Configuration.UI_MODE_NIGHT_MASK == Configuration.UI_MODE_NIGHT_YES) {
        DeviceTheme.Dark
    } else {
        DeviceTheme.Light
    }
}
