# iOS UIKit Renderer (`birch-ios`)

`birch-ios` renders Birch trees using native UIKit views (`UIStackView`, `UIView`, `UILabel`, `UIButton`, `UISwitch`) driven by a `CADisplayLink` frame clock on the main run loop (`Dispatchers.Main`). It compiles to the dynamic **`BirchKit`** framework for `iosArm64`, `iosSimulatorArm64`, and `iosX64`.

## Embedding Birch in an iOS app

Because `@Composable` functions cannot be called directly from Objective-C/Swift, expose a small Kotlin entry point in your shared module's `iosMain` source set:

```kotlin
// samples/birch/app/src/iosMain/kotlin/dev/babananick/birch/example/ios/BirchExampleApp.kt
package dev.babananick.birch.example.ios

import dev.babananick.birch.ios.BirchKit
import dev.babananick.birch.ios.BirchKitHost
import dev.babananick.birch.example.samples.CounterApp

object BirchExampleApp {
    fun start(): BirchKitHost = BirchKit.start { CounterApp() }
}
```

Then embed `host.view` in your Swift `UIViewController` and keep a strong reference to `host` until teardown (call `host.dispose()` to cancel the composition and invalidate the `CADisplayLink`):

```swift
import UIKit
import BirchExample

final class ViewController: UIViewController {
    private var birchHost: BirchKitHost?

    override func viewDidLoad() {
        super.viewDidLoad()
        let host = BirchExampleApp.shared.start()
        birchHost = host
        host.view.frame = view.bounds
        host.view.autoresizingMask = [.flexibleWidth, .flexibleHeight]
        view.addSubview(host.view)
    }

    deinit {
        birchHost?.dispose()
    }
}
```

## UIKit peer mapping

| Birch widget | UIKit peer | Notes |
|---|---|---|
| Root / `Column` / `Row` | `UIStackView` | `layoutMarginsRelativeArrangement = true`; padding maps to `layoutMargins` |
| `Box` | `UIView` | Per-child Auto Layout `NSLayoutConstraint`s from `Alignment2D` / `BoxScope.align`; z-order via `bringSubviewToFront` |
| `Text` | `UILabel` (`numberOfLines = 0`) | Maps `fontSize` (default `17pt`), `fontWeight`, `textAlign`, and full `StyleSpec` |
| `Button` | `UIButton(UIButtonTypeSystem)` | Taps dispatch through an `@ObjCAction` `TapSink` |
| `Switch` | `UISwitch` | Controlled `UIControlEventValueChanged` listener; `style.foreground` maps to `onTintColor` |
| `Checkbox` | `UIButton(UIButtonTypeSystem)` | Uses SF Symbols (`checkmark.square.fill` / `square`) with `UIControlEventTouchUpInside` |
| `RadioButton` | `UIButton(UIButtonTypeSystem)` | Uses SF Symbols (`largecircle.fill.circle` / `circle`) with `UIControlEventTouchUpInside` |
| `Spacer` | `UIView` | Sized by Auto Layout width/height constraints or low hugging priority |
| `ScrollableColumn` | `UIStackView` *(v1 stub)* | Renders full stack without scrolling yet |
| `LazyColumn` / `LazyRow` | `UIScrollView` (`UIKitLazyListNode`) | Backed by `LazyViewportWindow` + `LazySlotManager` (`UIKitLazySlotNode`) |

Live OS dark mode is observed via a zero-frame hidden `TraitObservingView` subview listening to `traitCollectionDidChange`, updating `LocalDeviceTheme`.

## Building & running `samples/birch/ios`

1. On macOS with Xcode and JDK 21, open `samples/birch/ios/BirchExample.xcodeproj`.
2. Select an iOS Simulator and press **Run**.
3. The first Xcode build phase executes `samples/birch/ios/build-frameworks.sh`, which maps `SDK_NAME` / `ARCHS` / `CONFIGURATION` to `:samples:birch:app:link<Config>Framework<IosTarget>`, stages `BirchExample.framework` into `samples/birch/ios/Frameworks/`, and embeds + signs it into the app bundle.
4. Keep `ENABLE_USER_SCRIPT_SANDBOXING = NO` in the Xcode project so Gradle can write outside DerivedData.

## Known v1 UIKit limitations

- **`ScrollableColumn` does not scroll yet:** Renders as a plain vertical `UIStackView` (`UIScrollView` backing for `ScrollableColumn` is planned; `LazyColumn` / `LazyRow` and the SwiftUI backend already scroll natively).
- **`Button` accepts `Text` children only:** Non-text children inside `Button` are not displayed because `UIButton` concatenates `BirchTextNode` text into `setTitle(...)`.
- **`UIStackView` arrangement approximations:** `SpaceAround` and `SpaceEvenly` degrade to `UIStackViewDistributionEqualSpacing`; `Start`/`End`/`Center` packing on unstretched stacks is a no-op.
- **`Modifier.grow`:** Approximated via low `contentHuggingPriority` (`1f`) rather than proportional weights.
- **`Paint.Glass`:** Renders as a translucent white scrim in v1 (`UIGlassEffect` is planned).
- **`Modifier.safeArea`:** Seeds `layoutMargins` from `safeAreaInsets` (only effective once attached to a window and synced).

Want real `ScrollView`, arbitrary `Button` content, and native SwiftUI views? Check out the Phase 2 scaffold in [iOS SwiftUI Renderer](ios-swiftui.md).

## Key files & symbols

- `birch-ios/src/iosMain/kotlin/dev/babananick/birch/ios/BirchKit.kt` — `BirchKit`, `BirchKit.start`, `BirchKitHost`, `DisplayLinkFrameClock` (internal)
- `birch-ios/src/iosMain/kotlin/dev/babananick/birch/ios/Renderer.kt` — `UIKitWidgetFactory` and `UIKit*Node` peers (internal)
- `samples/birch/ios/build-frameworks.sh` — Xcode framework staging script
- `samples/birch/app/src/iosMain/kotlin/dev/babananick/birch/example/ios/BirchExampleApp.kt` — `BirchExampleApp.start`
