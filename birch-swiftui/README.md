# birch-swiftui

SwiftUI render backend for Birch — **Phase 2 scaffold**. The Kotlin side
(`birch-ios`, package `birch.ios.swiftui`) owns the Birch node tree and mirrors
it across an exported bridge protocol; this directory holds the Swift side that
turns those snapshots into real, diffable SwiftUI views.

Architecture (same shape as Compose SwiftUI / Compose HTML):

```
Kotlin                                     Swift (this folder)
@Composable Column / Text / …      ──▶     BirchNodeModel (ObservableObject)
  BirchNode tree, property              BirchNodeView per model
  snapshots pushed via bridge   ──▶     SwiftUI re-renders only changed nodes
Kotlin callbacks (onClick)         ◀──     Button action → performClick()
```

Because children keep stable identities (model UUIDs) and updates go through
observable models, SwiftUI animations, transitions and native control state
behave as in a hand-written SwiftUI app.

## Xcode setup

1. Build the Birch framework for iOS as usual (for `example-ios` the project's
   first build phase runs `build-frameworks.sh`).
2. Add `Sources/BirchSwiftUI.swift` to the app target (drag the file in — it is
   a plain SwiftUI/UIKit file, no package manager needed).
3. Swap the entry point in Swift:

```swift
// UIKit backend (unchanged fallback):
let host = BirchExampleApp.shared.start()

// SwiftUI backend:
let bridge = BirchSwiftUIBridge()
let host = BirchExampleApp.shared.startSwiftUI(bridge: bridge)
view.addSubview(host.view)
```

`BirchSwiftUIBridge` implements the Kotlin-exported `SwiftUIBridgeProtocol`;
`startSwiftUI(bridge:)` is defined on `BirchExampleApp`
(`samples/src/iosMain/kotlin/birch/example/ios/BirchExampleApp.kt`) because
`@Composable` content cannot be expressed from Swift — expose Kotlin entry
points that capture the content and take the bridge as a parameter.

If your framework is not named `BirchExample`, adjust the `import` at the top
of `BirchSwiftUI.swift`.

## What is mapped

| Birch | SwiftUI |
| --- | --- |
| Column / Row (all arrangements) | `VStack` / `HStack` + packing spacers |
| Box (anchor, grow children) | `ZStack` + alignment / full-frame |
| ScrollableColumn | `ScrollView` — real scrolling |
| Text (size, weight, align, color) | `Text` + `.font` / `.multilineTextAlignment` |
| Button (enabled, any children) | `Button` — hosts arbitrary content, unlike the UIKit backend |
| Spacer | fixed zero-size view (does not expand; use `grow`) |
| StyleSpec paint (background, border, radius, opacity) | `.background(in:)` + `.overlay` + `.opacity` |
| `Modifier.padding` | uniform `.padding` (scaffold approximation) |
| `safeArea` | SwiftUI safe area handles insets natively |

## Scaffold limitations

- `Modifier.size(...)` and `Modifier.scale(...)` are not mapped yet.
- Padding is a uniform inset (per-side padding not represented).
- `BoxScope.align` per-child overrides are not mapped (the Box default anchor is).
- Arrangement free-space modes are emulated with explicit `Spacer`s; SwiftUI has
  no native SpaceBetween/Around/Evenly.
- Text `fontFamily` and `lineHeight` are not mapped.
- DevTools overlay (`DevOverlay`) renders through Birch widgets, so it works,
  but reads node stats only (no SwiftUI-side insight).

These are all additive: extend `SwiftUINode` (Kotlin snapshot), `refresh(from:)`
and the relevant view.

## Why not use the NucleusFramework/ComposeSwiftUI library directly?

That library exposes SwiftUI's API surface from Kotlin (`VStack`, `TabView`, …),
which would fork Birch's cross-platform widget layer per platform. This backend
keeps Birch's single widget contract and only borrows the architecture:
per-node observable models on the Swift side, stable child identities, and a
Gradle/plugin-writable Swift renderer. Its MIT license makes borrowing the
bridge patterns straightforward as well.
