# Web CSS Contract

On the web (`birch-web`), Birch does not fight CSS — it exposes stable class names and `--birch-*` custom properties as a documented styling contract. You can style everything in Kotlin, override specific tokens in plain CSS, or disable the built-in stylesheet altogether.

## Default stylesheet (`defaultStyles = true`)

`startBirchWeb(containerId = "birch-root", defaultStyles = true)` injects a small neutral-modern `<style>` block into `document.head` so fresh apps look clean with zero theme code:

- Sets base `--birch-*` fallback variables on `:root` (`--birch-surface`, `--birch-on-surface`, `--birch-accent`, `--birch-on-accent`, `--birch-radius`).
- Includes `@media (prefers-color-scheme: dark)` fallbacks for light/dark adaptation.
- Styles button interaction states (`:hover:not(:disabled)`, `:active:not(:disabled)`, `:focus-visible`, `:disabled`).
- Sets `.birch-root` to a full-viewport vertical flex column (`width: 100%; height: 100vh`) with `system-ui` typography.

Pass `defaultStyles = false` if you want to supply 100% of your own CSS (class names are still attached to every element).

## Stable widget class names

Every Birch widget renders a predictable HTML tag with stable class names:

| Birch widget | HTML element | CSS class(es) |
|---|---|---|
| Root | `<div>` | `.birch-root` |
| `Box` | `<div>` | `.birch-box` |
| `Column` | `<div>` | `.birch-column` |
| `Row` | `<div>` | `.birch-row` |
| `ScrollableColumn` | `<div>` | `.birch-scroll .birch-column` |
| `LazyColumn` / `LazyRow` | `<div>` | `.birch-lazy-list` (`.birch-lazy-canvas`, `.birch-lazy-item`) |
| `Text` | `<div>` | `.birch-text` |
| `Button` | `<button type="button">` | `.birch-button` |
| `Switch` | `<input type="checkbox" switch role="switch">` | `.birch-switch` (plus `.birch-switch-native` when browser supports native `<input switch>`) |
| `Checkbox` | `<input type="checkbox">` | `.birch-checkbox` |
| `RadioButton` | `<input type="radio">` | `.birch-radio` |
| `Spacer` | `<div>` | `.birch-spacer` |
| `Host` | `<div>` | `.birch-host` (plus `.birch-slot` for `NativeSlot`) |

## Theme tokens as CSS variables (`ThemeCssSync`)

When `defaultStyles = true`, `startBirchWeb` installs `ThemeCssSync` inside the composition. On every commit of `LocalBirchTheme`, `ThemeCssSync` reads `theme.tokenValues` and writes each `Color` and `Dp` token onto `document.documentElement` (`:root`):

- Token names are normalized to kebab-case: lowercase, non-alphanumeric runs replaced with `-`, trimmed.
  - `tokenKey<Color>("accent")` → `--birch-accent: rgba(61, 90, 254, 1)`
  - `tokenKey<Color>("onSurface")` → `--birch-onsurface: rgba(27, 27, 31, 1)`
  - `tokenKey<Color>("on-surface")` → `--birch-on-surface: ...`
  - `tokenKey<Dp>("radius")` → `--birch-radius: 12px`
- When you swap to a theme that no longer declares a previous token, `ThemeCssSync` removes the stale `--birch-*` property automatically.
- Tracking is per-composition (stored with `remember`), so multiple Birch roots on one page do not collide in module-level global state.

> **Naming tip:** Because `cssTokenName` lowercases without inserting hyphens before camelCase capitals (`"onSurface"` becomes `--birch-onsurface`), use hyphenated names like `tokenKey<Color>("on-surface")` if you want to override the default stylesheet's `--birch-on-surface` variable directly from Kotlin tokens.

## Overriding styles from plain CSS

Because default rules use plain class selectors and `:root` variables, your own stylesheet (loaded after Birch initializes or with higher specificity) can restyle Birch widgets cleanly:

```css
/* Override default palette without touching Kotlin */
:root {
  --birch-accent: #e91e63;
  --birch-radius: 16px;
}

.birch-button {
  letter-spacing: 0.02em;
}
```

Note that inline Kotlin `style { ... }` properties are written via `element.style.setProperty(...)`, so inline Kotlin styles win over external CSS rules (just like inline styles win over themes in Kotlin). When a property is removed from a `StyleSpec` or `Modifier`, `DomPeer` explicitly calls `removeProperty(...)` so CSS fallbacks resume cleanly.

## Key files & symbols

- `birch-web/src/commonMain/kotlin/dev/babananick/birch/web/BirchWeb.kt` — `startBirchWeb`, `startBirchWebIn`, `ensureBirchWebBaseStyles`, `buildBirchWebBaseCss` (internal), `ThemeCssSync`, `cssTokenName` (internal)
- `birch-web/src/commonMain/kotlin/dev/babananick/birch/web/DomRenderer.kt` — `DomPeer`, `DomWidgetFactory`, `cssColor`, `cssPaint`
