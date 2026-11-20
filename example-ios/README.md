# example-ios

Xcode shell for the Birch iOS renderer. It hosts the shared `CounterApp` on a
UIKit view hierarchy through `BirchKit.start`, with zero per-platform UI code.

```
example-ios/
├── BirchExample.xcodeproj     app project (open this)
├── Sources/AppDelegate.swift  UIApplicationDelegate + UIViewController host
├── Support/Info.plist
├── build-frameworks.sh        Gradle build phase (stages the framework)
└── Frameworks/                generated: staged BirchExample.framework
```

## Run it

1. macOS with Xcode 26+ and JDK 17–21 (`docs/native-setup.md` §1).
2. Open `BirchExample.xcodeproj`.
3. Pick an iOS Simulator and Run.

The first build phase (`Build BirchExample framework`) runs
`./gradlew :samples:link<Config>Framework<IosTarget>`, stages the result
in `Frameworks/`, links it (via `FRAMEWORK_SEARCH_PATHS`) and embeds + signs it
into the app bundle. Deleting `Frameworks/` is safe; it is regenerated.

Running on a device additionally needs a Development Team in the target's
Signing & Capabilities settings (simulator builds need none).

## Where the UI comes from

`CounterApp` is `@Composable`, which Objective-C cannot express, so
`samples` exposes a Swift-callable bridge in
`samples/src/iosMain/kotlin/birch/example/ios/BirchExampleApp.kt`:

```swift
let host = BirchExampleApp.shared.start()
view.addSubview(host.view)
```

The `BirchExample` framework bundles both the shared UI and the UIKit renderer
(`birch-ios`), so the Swift target imports one module and links one dynamic
framework. A future SwiftUI mirror renderer (v2) can wrap the same host view in
a `UIViewRepresentable`.

## Troubleshooting

- **`JAVA_HOME` not set / Gradle not found**: Xcode launched from the Dock does
  not inherit your shell environment. Either set `JAVA_HOME` in the scheme's
  environment, or launch Xcode from a terminal that has it exported.
- **Script sandbox errors**: the project sets
  `ENABLE_USER_SCRIPT_SANDBOXING = NO`; keep it that way so Gradle can write
  outside DerivedData.
- **Wrong architecture**: the script maps `SDK_NAME` + `ARCHS` to
  `iosSimulatorArm64`, `iosX64` or `iosArm64`; check the build log line
  `building <Config> framework for <target>`.
