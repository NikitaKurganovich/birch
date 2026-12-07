# Web Renderer (`birch-web`)

`birch-web` renders Birch trees directly into native browser DOM elements (`org.w3c.dom`). Because `kotlinx-browser` `0.5.0` exposes the identical DOM API on both **`js(IR)`** and **`wasmJs`**, the entire renderer is written once in `commonMain` and ships to both web targets.

## Entry point

```kotlin
import dev.babananick.birch.web.startBirchWeb

fun main() {
    val root = startBirchWeb(
        containerId = "birch-root", // falls back to document.body if not found
        defaultStyles = true,       // inject neutral stylesheet + ThemeCssSync
    ) {
        MyApp()
    }
    // Call root.dispose() if unmounting manually in an SPA
}
```

What `startBirchWeb` sets up for you:
1. Injects the neutral-modern default stylesheet (when `defaultStyles = true`) and installs `ThemeCssSync` to publish active theme tokens as `--birch-*` CSS variables.
2. Injects `<meta name="viewport" content="width=device-width, initial-scale=1, viewport-fit=cover">` if the page has no viewport meta tag (required for `Modifier.safeArea()`).
3. Creates a `<div class="birch-root">` inside `#containerId` (or `document.body`).
4. Observes `window.matchMedia("(prefers-color-scheme: dark)")` and feeds live updates into `LocalDeviceTheme`.
5. Starts `BirchComposition` using `Dispatchers.Default` and `RafFrameClock` (backed by `window.requestAnimationFrame`, reporting inter-frame deltas to `FrameMonitor`).

## DOM & CSS mapping

| Birch construct | DOM / CSS representation |
|---|---|
| `Column` / `Row` | `<div>` with `display: flex`, `flex-direction: column` / `row`, `justify-content`, `align-items`, `gap` |
| `ScrollableColumn` | `<div class="birch-scroll birch-column">` with `overflow-y: auto` |
| `LazyColumn` / `LazyRow` | `<div class="birch-lazy-list">` (`DomLazyListNode`) backed by `LazyViewportWindow`, `.birch-lazy-canvas`, and recycled `.birch-lazy-item` slots |
| `Box` | `<div class="birch-box">` with single-cell CSS Grid (`grid-template-columns/rows: minmax(0, 1fr)`), children in `grid-area: 1 / 1` positioned via `justify-self` / `align-self` |
| `Text` | `<div class="birch-text">` with `textContent` and inline typography styles |
| `Button` | `<button type="button" class="birch-button">` with click listener and `disabled` attribute |
| `Switch` | `<input type="checkbox" switch role="switch" class="birch-switch">` with controlled `click`/`change` handlers; adds `.birch-switch-native` when `'switch' in HTMLInputElement.prototype` (Safari 17.4+) and progressive CSS switch styling otherwise |
| `Checkbox` | `<input type="checkbox" class="birch-checkbox">` with controlled `click`/`change` handlers, `disabled`, and `accent-color` |
| `RadioButton` | `<input type="radio" class="birch-radio">` with controlled `click`/`change` handlers, `disabled`, and `accent-color` |
| `Spacer` | `<div class="birch-spacer">` (`flex: 0 0 auto`) |
| `Modifier.grow` | `flex-grow: <weight>; min-width: 0; min-height: 0` (non-growing nodes get `flex-shrink: 0`) |
| `Modifier.scale` | Standalone CSS `scale: <sx> <sy>` property |
| `Modifier.safeArea` | `padding: env(safe-area-inset-top) env(safe-area-inset-right) env(safe-area-inset-bottom) env(safe-area-inset-left)` |
| `Paint.Glass` | `backdrop-filter: blur(16px) saturate(1.4)` + `background: rgba(255, 255, 255, 0.22)` |

### Inline property tracking (`DomPeer`)

`DomPeer` remembers every inline CSS property it sets. On subsequent updates:
- Unchanged values are skipped (no redundant DOM writes).
- Removed properties (e.g., clearing a `background`, `scale`, or `border`) call `el.style.removeProperty(...)` so stylesheet fallbacks resume.
- Moving a child from a `Box` into a `Column`/`Row` clears stale grid placement via `resetChildPlacement`.

## Going deeper

For custom CSS overrides, class contracts, and `--birch-*` token variable naming, see [Web CSS Contract](../styling/web-css-contract.md).

## Key files & symbols

- `birch-web/src/commonMain/kotlin/dev/babananick/birch/web/BirchWeb.kt` — `startBirchWeb`, `RafFrameClock` (internal), `ThemeCssSync` (internal)
- `birch-web/src/commonMain/kotlin/dev/babananick/birch/web/DomRenderer.kt` — `DomPeer`, `DomWidgetFactory`, `DomRootNode`, `DomBoxNode`, `DomColumnNode`, `DomRowNode`, `DomScrollNode`, `DomTextNode`, `DomButtonNode`, `DomSwitchNode`, `DomCheckboxNode`, `DomRadioButtonNode`, `DomSpacerNode`
- `birch-web/src/commonMain/kotlin/dev/babananick/birch/web/DomLazyList.kt` — `DomLazyListNode`, `DomLazySlotNode`
- `samples/birch/app/src/webMain/kotlin/dev/babananick/birch/example/web/main.kt` — Sample web entry point
