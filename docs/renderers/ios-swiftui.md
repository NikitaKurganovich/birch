# iOS SwiftUI Renderer (`birch-swiftui`)

> **Status: Phase 2 scaffold.** Core layout, scrolling, arbitrary `Button` children, `StyleSpec` paint, `Modifier.size`, separate logical + physical 4-edge padding resolved via `@Environment(\.layoutDirection)` (`EdgeInsets`), and `Modifier.scale` (`.scaleEffect`) work end-to-end; `BoxScope.align`, `lineHeight`, and native gradient fills are still pending and clearly listed below.

The SwiftUI backend keeps Birch's single cross-platform Kotlin widget API while rendering real, diffable SwiftUI views on Apple platforms.

## Architecture

```mermaid
flowchart LR
    subgraph KotlinSide["Kotlin (birch-ios · package dev.babananick.birch.ios.swiftui)"]
        KComp["@Composable Column / Text / ...<br/>BirchNode tree"]
        KCallbacks["Kotlin callbacks<br/>(onClick / onCheckedChange)"]
    end

    subgraph SwiftSide["Swift (birch-swiftui/Sources/BirchSwiftUI.swift)"]
        SModel["BirchNodeModel (ObservableObject, Identifiable)<br/>BirchNodeView renders native SwiftUI views"]
        SAction["Button / Toggle calls<br/>performClick() / performCheckedChange()"]
    end

    KComp -->|"SwiftUINode snapshots"| SModel
    SAction -->|"events"| KCallbacks
```

1. Kotlin owns the Compose Runtime, `BirchApplier`, `CADisplayLink` frame clock, and `TraitObservingView` (`LocalDeviceTheme`).
2. `SwiftUIKitWidgetFactory` translates tree mutations and property updates into flat ObjC-visible `SwiftUINode` snapshots and pushes them across `SwiftUIBridge` (`didCreate`, `didAttach`, `didRemoveChildren`, `didMoveChildren`, `didUpdate`).
3. On the Swift side, `BirchSwiftUIBridge` maintains `BirchNodeModel` (`ObservableObject`) instances with stable UUID identities inside a `UIHostingController`, so SwiftUI only re-renders nodes whose published fields changed.

Note on insertion order: Birch inserts nodes bottom-up after their initial properties are populated, so each child's peer is created (`didCreate` with its real properties) before its parent receives `onChildInserted` (`didAttach`). Later property changes are delivered through `didUpdate`.

## Xcode setup

1. Build the Kotlin iOS framework as usual (for `samples/birch/ios`, the Xcode build phase runs `samples/birch/ios/build-frameworks.sh`).
2. Add `birch-swiftui/Sources/BirchSwiftUI.swift` to your Xcode app target (plain Swift file — no SwiftPM setup required). If your framework is not named `BirchExample`, update `import BirchExample` at the top of the file.
3. Expose a Kotlin entry point in `iosMain` calling `BirchKit.startSwiftUI`:

```kotlin
fun startSwiftUI(bridge: SwiftUIBridge): BirchKitHost =
    BirchKit.startSwiftUI(bridge) { DemoSelection() }
```

4. Launch it from Swift:

```swift
let bridge = BirchSwiftUIBridge()
let host = BirchExampleApp.shared.startSwiftUI(bridge: bridge)
view.addSubview(host.view)
```

## What is mapped today

| Birch | SwiftUI view |
|---|---|
| `Column` / `Row` | `VStack` / `HStack` with explicit packing `Spacer`s for all 7 `Arrangement` modes |
| `Box` | `ZStack(alignment:)` with grow children filling both axes |
| `ScrollableColumn` | Native `ScrollView` (real vertical scrolling) |
| `LazyColumn` / `LazyRow` | `LazyVStack` / `LazyHStack` inside `ScrollView`, pulling slots from `LazySlotManager` via `SwiftUINode` |
| `Text` | `Text` with `.font(.system(size:weight:))`, `.multilineTextAlignment`, `.foregroundColor` |
| `Button` | Native `Button` (hosts arbitrary child trees, unlike the UIKit v1 backend) |
| `Switch` | Native `Toggle` with `.toggleStyle(.switch)` and `.tint` from `style.foreground` |
| `Checkbox` | Native `Toggle` (`.checkbox` on macOS, SF Symbol `ToggleStyle` on iOS) |
| `RadioButton` | `Button` rendering SF Symbols (`largecircle.fill.circle` / `circle`) with `.isSelected` accessibility trait |
| `Spacer` | `Color.clear.frame(width: 0, height: 0)` (use `grow` to expand) |
| `StyleSpec` | `.background(color, in: RoundedRectangle)`, `.overlay(strokeBorder)`, `.opacity` |
| `Modifier.padding` / `absolutePadding` | Separate logical and physical 4-edge insets resolved against SwiftUI `@Environment(\.layoutDirection)` into `EdgeInsets` |
| `Modifier.size` / `width` / `height` | Explicit `.frame(width:height:)` sizing |
| `Modifier.scale` | `.scaleEffect(x:y:)` around center |
| `Modifier.safeArea` | Handled natively by SwiftUI safe areas |

## Current scaffold limitations

- Per-child `BoxScope.align(Alignment2D)` is not mapped yet (only the `Box`'s default `alignment` is used).
- `TextStyle.fontFamily` and `lineHeight` are not mapped yet.
- `Paint.Gradient` flattens to a midpoint solid color (`Paint.Gradient.fallbackColor()`); `Paint.Glass` renders as a translucent white scrim.

All of these are additive: extend `SwiftUINode` in Kotlin, copy the fields in `BirchNodeModel.refresh(from:)`, and apply them in `BirchNodeView`.

## Key files & symbols

- `birch-ios/src/iosMain/kotlin/dev/babananick/birch/ios/BirchKit.kt` — `BirchKit.startSwiftUI`
- `birch-ios/src/iosMain/kotlin/dev/babananick/birch/ios/swiftui/SwiftUIBridge.kt` — `SwiftUIBridge`
- `birch-ios/src/iosMain/kotlin/dev/babananick/birch/ios/swiftui/SwiftUINode.kt` — `SwiftUINode`
- `birch-ios/src/iosMain/kotlin/dev/babananick/birch/ios/swiftui/SwiftUIKitRenderer.kt` — `SwiftUIKitWidgetFactory` (internal)
- `birch-swiftui/Sources/BirchSwiftUI.swift` — `BirchSwiftUIBridge`, `BirchNodeModel`, `BirchNodeView`
