# Device Theme (Light & Dark Mode)

Birch follows a clear separation of responsibility for OS dark mode: **hosts observe and report; apps decide.** A platform host publishes the system's light or dark preference via `LocalDeviceTheme`, and your app chooses whether to follow it.

## Opting into automatic light/dark theming

Use `rememberPresetTheme()` to pick `BirchPresetThemes.light()` or `BirchPresetThemes.dark()` based on `LocalDeviceTheme.current`, and provide it to `LocalBirchTheme`:

```kotlin
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import birch.core.style.LocalBirchTheme
import birch.core.style.rememberPresetTheme

@Composable
fun App() {
    val theme = rememberPresetTheme()
    CompositionLocalProvider(LocalBirchTheme provides theme) {
        MainScreen()
    }
}
```

When the user toggles dark mode in the OS, `LocalDeviceTheme` updates live and `rememberPresetTheme()` returns the matching preset.

## Driving a custom theme from `LocalDeviceTheme`

For your own themes, read `LocalDeviceTheme.current` directly:

```kotlin
val deviceTheme = LocalDeviceTheme.current
val theme = remember(deviceTheme) {
    when (deviceTheme) {
        DeviceTheme.Light -> MyLightTheme
        DeviceTheme.Dark -> MyDarkTheme
    }
}
CompositionLocalProvider(LocalBirchTheme provides theme) {
    MainScreen()
}
```

You can also override `LocalDeviceTheme` explicitly in a subtree (for example, to preview dark mode or let users pick an in-app override).

## How each host observes the OS setting

| Host | Signal source | Live updates? |
|---|---|---|
| **Web (`birch-web`)** | `window.matchMedia("(prefers-color-scheme: dark)")` + `"change"` listener | Yes |
| **Android (`birch-android`)** | `rememberDeviceTheme()` reading `LocalConfiguration.current.uiMode` (`UI_MODE_NIGHT_MASK`) | Yes |
| **iOS (`birch-ios` UIKit & SwiftUI)** | Hidden `TraitObservingView` listening to `traitCollectionDidChange` (`UIUserInterfaceStyleDark`) | Yes |
| **Desktop (`birch-raylib`)** | No OS signal in v1 — defaults to `DeviceTheme.Light`; pass `deviceTheme` to `BirchRaylib.runWindow(...)` | Manual parameter |
| **Desktop (`birch-gtk`)** | `GtkDeviceThemeObserver` observing `GtkSettings` `notify` signals (falls back to `Light` without a settings daemon) | Yes |

> **Theme-less web apps:** Even if an app never sets `LocalBirchTheme`, `birch-web`'s default stylesheet includes `@media (prefers-color-scheme: dark)` fallbacks so unstyled pages still adapt cleanly.

## Key files & symbols

- `birch-core/src/commonMain/kotlin/birch/core/style/DeviceTheme.kt` — `DeviceTheme`, `LocalDeviceTheme`, `rememberPresetTheme`
- `birch-web/src/commonMain/kotlin/birch/web/BirchWeb.kt` — `observeDeviceTheme` (internal)
- `birch-android/src/main/kotlin/birch/android/DeviceThemeAndroid.kt` — `rememberDeviceTheme`
- `birch-ios/src/iosMain/kotlin/birch/ios/BirchKit.kt` — `TraitObservingView` (private)
- `birch-raylib/src/nativeMain/kotlin/birch/raylib/BirchRaylibHost.kt` — `BirchRaylib.runWindow(deviceTheme = ...)`
- `birch-gtk/src/nativeMain/kotlin/birch/gtk/GtkDeviceTheme.kt` — `GtkDeviceThemeObserver` (internal)
