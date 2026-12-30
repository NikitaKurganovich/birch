# Built-in Widgets

`birch-core` includes containers, virtualized lists, interactive controls, and display widgets. Widgets resolve paint in order from inline style, theme `DefaultStyleKeys`, and renderer fallback.

## Quick reference

| Composable | Node contract | Default `StyleKey` | Role |
|---|---|---|---|
| `Box` | `BirchBoxNode` | `DefaultStyleKeys.Surface` | Overlay stack; later children paint on top |
| `Column` | `BirchColumnNode` | `DefaultStyleKeys.Surface` | Vertical stack |
| `Row` | `BirchRowNode` | `DefaultStyleKeys.Surface` | Horizontal stack |
| `FlowRow` | `BirchFlowRowNode` | `DefaultStyleKeys.Surface` | Horizontal stack that wraps onto new lines |
| `FlowColumn` | `BirchFlowColumnNode` | `DefaultStyleKeys.Surface` | Vertical stack that wraps onto new columns |
| `ScrollableColumn` | `BirchScrollNode` | `DefaultStyleKeys.Surface` | Vertically scrolling stack |
| `LazyColumn` / `LazyRow` | `BirchLazyListNode` | `DefaultStyleKeys.Surface` | Virtualized lazy scrolling lists |
| `Text` | `BirchTextNode` | `DefaultStyleKeys.Text` | Styled text display |
| `BasicTextField` | `BirchTextFieldNode` | `DefaultStyleKeys.BasicTextField` | Bare native text editor |
| `TextField` / `OutlinedTextField` | `BirchTextFieldNode` with Birch decoration | `DefaultStyleKeys.TextField` / `DefaultStyleKeys.OutlinedTextField` | Filled or outlined editor with composable slots |
| `Button` | `BirchButtonNode` | `DefaultStyleKeys.Button` | Clickable container with enabled state |
| `Switch` | `BirchSwitchNode` | `DefaultStyleKeys.Switch` | Two-state toggle switch |
| `Checkbox` | `BirchCheckboxNode` | `DefaultStyleKeys.Checkbox` | Two-state checkbox |
| `RadioButton` | `BirchRadioButtonNode` | `DefaultStyleKeys.RadioButton` | Single mutually-exclusive option selector |
| `Spacer` | `BirchSpacerNode` | *(none)* | Empty space sized by `Modifier` |
| `Image` | `BirchImageNode` | `DefaultStyleKeys.Image` | Native image leaf; local file, byte array, or remote link |
| `Host` | `BirchHostNode` | `DefaultStyleKeys.Surface` | Foreign/platform UI leaf |

## `Image`

Native image leaf. Every renderer shows pixels through the platform's **built-in
image tool** — Android Compose `Image`, iOS `UIImageView`, SwiftUI
`Image`, GTK4 `GtkPicture`, and web `<img>`.
Birch never hand-draws image pixels on top of those native views.

```kotlin
Image(
    source = ImageSource.LocalFile("/data/logo.png"),     // local file
    // source = ImageSource.Bytes(pngOrJpegBytes),        // raw encoded bytes
    // source = ImageSource.Remote("https://x/y.png", headers = mapOf("Authorization" to "Bearer t")),
    contentScale = ContentScale.Fit,                      // Fit | Crop | FillBounds | Inside | None
    contentDescription = "Company logo",                  // accessibility; null = decorative
    modifier = Modifier.size(Dp(64f), Dp(64f)),
)
```

### Remote links + pluggable network engine

Remote `http(s)` links work out of the box. Birch separates *fetching* from
*displaying*: the native view always renders local data, and remote bytes are
obtained through [ImageNetworkEngine]. Override it to plug in **Ktor**, **OkHttp**,
**Retrofit**, a cache, or a test fake:

```kotlin
CompositionLocalProvider(
    LocalBirchImageNetworkEngine provides ImageNetworkEngine { url, headers ->
        myKtorClient.get(url) { headers.forEach { (k, v) -> header(k, v) } }.body()
    },
) { /* Image(...) */ }
```

A per-image `networkEngine = ...` overrides the composition local. The shipped
[DefaultImageNetworkEngine] uses each platform's native HTTP stack where one
exists (Android `HttpURLConnection`, JVM `java.net.http`, Apple `NSURLSession`,
browser `fetch`); pure Kotlin/Native targets without a built-in HTTP client
require a custom `ImageNetworkEngine`. The web renderer uses native `<img src>`
remote loading when no custom engine is installed.

## Containers

### `Column` and `Row`

Linear stacks along the vertical (`Column`) or horizontal (`Row`) main axis.

```kotlin
Column(
    modifier: Modifier = Modifier,
    arrangement: Arrangement = Arrangement.spacedBy(Dp.Zero),
    alignment: Alignment = Alignment.Fill,
    style: StyleSpec? = null,
    content: @Composable () -> Unit,
)

Row(
    modifier: Modifier = Modifier,
    arrangement: Arrangement = Arrangement.spacedBy(Dp.Zero),
    alignment: Alignment = Alignment.Fill,
    style: StyleSpec? = null,
    content: @Composable () -> Unit,
)
```

Notice that `alignment` defaults to `Alignment.Fill`, stretching children along the cross axis unless you pick `Start`, `Center`, or `End`. See [Arrangement & Alignment](../layout/arrangement-and-alignment.md).

### `FlowRow` and `FlowColumn`

Flow containers lay out like `Row`/`Column` but **wrap**: `FlowRow` moves overflowing children onto new lines when they outgrow the inner width; `FlowColumn` wraps onto new columns when they outgrow the inner height. `arrangement` spaces items along each line/column (`Arrangement.spacedBy`); `crossAxisSpacing` separates stacked lines/columns; `alignment` aligns items within each line (default `Alignment.Start`, no cross stretching). Bound the container on the wrapping axis (e.g. `Modifier.width(...)` / `Modifier.grow(1f)`) for wrapping to engage. `BirchFlowRowNode`/`BirchFlowColumnNode` extend `BirchRowNode`/`BirchColumnNode`, so renderers without flow support degrade to a plain stack; renderers with native flow (web flex-wrap, Compose `FlowRow`/`FlowColumn`, `:birch-layout-flex`'s `FlexLiteLayoutEngine` on desktop) wrap.

```kotlin
FlowRow(
    modifier = Modifier.width(320.dp),
    arrangement = Arrangement.spacedBy(8.dp),
    alignment = Alignment.Center,
    crossAxisSpacing = 8.dp,
) { /* chips, tags, ... */ }

FlowColumn(
    modifier = Modifier.height(240.dp),
    arrangement = Arrangement.spacedBy(8.dp),
    crossAxisSpacing = 8.dp,
) { /* ... */ }
```

### `ScrollableColumn`

Shares the exact parameter shape of `Column`, but scrolls vertically when its children outgrow its bounds:

```kotlin
ScrollableColumn(
    modifier = Modifier.grow(1f),
    arrangement = Arrangement.spacedBy(8.dp),
    alignment = Alignment.Fill,
    style = null,
) {
    repeat(50) { i -> Text("Row $i") }
}
```

A `ScrollableColumn` needs a bounded height (such as `Modifier.grow(1f)` inside a bounded parent or `Modifier.height(...)`) for scrolling to engage. See [Scrolling & Overlays](../layout/scrolling-and-overlays.md), or use [`LazyColumn` / `LazyRow`](../layout/lazy-lists.md) for large dynamic datasets.

### `Box`

Stacks children on top of one another in declaration order (last child on top). Its content lambda has a `BoxScope` receiver providing `Modifier.align(Alignment2D)` for per-child anchoring:

```kotlin
Box(
    modifier = Modifier.size(160.dp, 100.dp),
    alignment = Alignment2D.Center,
) {
    Text("Centered")
    Text("Badge", modifier = Modifier.align(Alignment2D.TopEnd))
}
```

## Leaf & interactive widgets

### `Text`

```kotlin
Text(
    text = "Hello Birch",
    modifier = Modifier,
    textStyle = TextStyle(fontSize = 18.dp, fontWeight = FontWeight.SemiBold),
    style = null,
)
```

Text color precedence: explicit `textStyle.color` > inline `style.foreground` > inline `style.textStyle.color` > inherited container foreground (`Button`, overlays, or explicit inline container `style.foreground`) > inherited container `textStyle.color` > theme `DefaultStyleKeys.Text` foreground > theme `DefaultStyleKeys.Text` textStyle color > platform default. Directly on `BirchTextNode`, `resolveTextColor(node.textStyle, node.style)` applies (`node.textStyle.color` > `style.foreground` > `style.textStyle.color`).

`StyleSpec.textStyle` (and explicit inline `style.foreground`, without default `DefaultStyleKeys.Surface` shadowing `Button`) set on `Button` and containers (`Box`, `Layout`, `Column`, `Row`, `FlowRow`, `FlowColumn`, `ScrollableColumn`, `LazyColumn`, `LazyRow`, overlays) propagates to descendant `Text` widgets via `LocalContentTextStyle` / `LocalContentForeground` across all five renderers (including lazy subcompositions).

### Text fields

Use `BasicTextField` for a bare editor, `TextField` for a filled field, or `OutlinedTextField` for a bordered field. All three accept either a controlled string or `TextFieldState`. The guide covers focus, keyboard options, formatting, and validation. [Text Fields](text-fields.md)

### `Button`

```kotlin
Button(
    onClick = { /* handle tap */ },
    modifier = Modifier,
    enabled = true,
    style = null,
) {
    Text("Submit")
}
```

> **iOS UIKit note:** The UIKit backend (`BirchKit.start`) joins `Text` children into `UIButton`'s title and ignores non-text children. Web, Android, GTK4, and the SwiftUI backend render arbitrary button content.

### `Switch`

```kotlin
Switch(
    checked = isEnabled,
    onCheckedChange = { isEnabled = it },
    modifier = Modifier,
    enabled = true,
    style = null,
)
```

Two-state toggle switch backed by native platform controls (`material3.Switch`, `<input type="checkbox" switch role="switch">`, `GtkSwitch`, `UISwitch`, or SwiftUI `Toggle`).

### `Checkbox`

```kotlin
Checkbox(
    checked = isChecked,
    onCheckedChange = { isChecked = it },
    modifier = Modifier,
    enabled = true,
    style = null,
)
```

Two-state checkbox backed by native platform controls (`material3.Checkbox`, `<input type="checkbox">`, `GtkCheckButton`, `UIButton` with SF Symbols on iOS UIKit, or SwiftUI `Toggle` with `.checkbox` on macOS / SF Symbols on iOS).

### `RadioButton`

```kotlin
RadioButton(
    selected = selectedOption == option,
    onClick = { selectedOption = option },
    modifier = Modifier,
    enabled = true,
    style = null,
)
```

Single radio button backed by native platform controls (`material3.RadioButton`, `<input type="radio">`, grouped `GtkCheckButton`, `UIButton` with SF Symbols on iOS UIKit, or SwiftUI `Button` with SF Symbols). Manage mutual exclusion in state by comparing `selectedOption == option` and updating `selectedOption` in `onClick`.

> **Styling note for selection controls:** Only `style.foreground` (active/checked accent tint), `style.opacity`, and structural `Modifier`s (`padding`, `size`, `scale`, `grow`) are guaranteed to apply across native `Switch`, `Checkbox`, and `RadioButton` controls; `DefaultStyleKeys.Switch`, `DefaultStyleKeys.Checkbox`, and `DefaultStyleKeys.RadioButton` are left unpopulated in `BirchPresetThemes` so native platform chrome stays intact unless overridden.

### `Spacer`

```kotlin
Spacer(modifier = Modifier.height(16.dp))
Spacer(modifier = Modifier.grow(1f)) // pushes following siblings to the far edge
```

`Spacer` has no intrinsic size of its own — give it explicit dimensions or `Modifier.grow(...)`.

## Key files & symbols

- `birch-core/src/commonMain/kotlin/dev/babananick/birch/core/widgets/Widgets.kt` — `Box`, `Column`, `ScrollableColumn`, `Row`, `Text`, `Button`, `Switch`, `Checkbox`, `RadioButton`, `Spacer`, `Host`
- `birch-core/src/commonMain/kotlin/dev/babananick/birch/core/lazy/LazyList.kt` — `LazyColumn`, `LazyRow`
- `birch-core/src/commonMain/kotlin/dev/babananick/birch/core/widgets/BoxScope.kt` — `BoxScope`, `BoxScope.align`
- `birch-core/src/commonMain/kotlin/dev/babananick/birch/core/Nodes.kt` — `BirchBoxNode`, `BirchStackNode`, `BirchColumnNode`, `BirchRowNode`, `BirchScrollNode`, `BirchTextNode`, `BirchButtonNode`, `BirchSwitchNode`, `BirchCheckboxNode`, `BirchRadioButtonNode`, `BirchSpacerNode`, `BirchHostNode`
- `birch-core/src/commonMain/kotlin/dev/babananick/birch/core/lazy/BirchLazyListNode.kt` — `BirchLazyListNode`
