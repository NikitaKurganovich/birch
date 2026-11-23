package birch.core.style

import androidx.compose.runtime.Composable
import androidx.compose.runtime.ProvidableCompositionLocal
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf

/** The device-level color scheme the host reports (ROADMAP C1). */
public enum class DeviceTheme { Light, Dark }

/**
 * [DeviceTheme] observed by the host (web prefers-color-scheme, Android
 * UI_MODE_NIGHT_MASK, iOS traitCollection; raylib has no OS signal and defaults to
 * Light unless the app passes one). **Observation is the host's job; applying it is
 * the app's decision** — auto-switch theming is opt-in through [rememberPresetTheme].
 */
public val LocalDeviceTheme: ProvidableCompositionLocal<DeviceTheme> =
    staticCompositionLocalOf { DeviceTheme.Light }

/**
 * The matching [BirchPresetThemes] light/dark preset for the current
 * [LocalDeviceTheme]. The app opts into device-following theming by providing this
 * (or a theme derived from it) via [LocalBirchTheme].
 */
@Composable
public fun rememberPresetTheme(): BirchTheme {
    val device = LocalDeviceTheme.current
    return remember(device) {
        when (device) {
            DeviceTheme.Light -> BirchPresetThemes.light()
            DeviceTheme.Dark -> BirchPresetThemes.dark()
        }
    }
}
