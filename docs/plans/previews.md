# Preview Tooling Plan (`birch-preview`)

> **Status: Planned** (not yet started).
> **Priority: P3 — Medium (Phases 0–1 After `TextField` & Core Hardening Wave 2; Phase 2 Last)** | **Complexity: Medium (Phases 0–1) / High Maintenance (Phase 2)** | **Late-Change Risk: Low** — see [Roadmap Prioritization](roadmap.md#plan-prioritization).

Android Studio's `@Preview` machinery relies on Compose UI bytecode transforms and closed IntelliJ Platform internals that cannot be imported by Birch. Instead, Birch's preview plan builds an honest, fast **headless JVM renderer** first — powering both CI screenshot regression tests and a future IntelliJ/Android Studio plugin.

## Why a headless JVM renderer comes first

Because `birch-core` is pure Kotlin with a JVM target, a `WidgetFactory` + tree walker can render any Birch composable directly to a `java.awt.image.BufferedImage` using `Graphics2D` — in milliseconds, with **zero Android SDK, emulator, or browser startup**:

```mermaid
flowchart TD
    Preview["@BirchPreview composable"] --> Factory["HeadlessWidgetFactory + single-tick BirchComposition (JVM)"]
    Factory --> Layout["FlexLiteLayoutEngine (Rect bounds)"]
    Layout --> Painter["Java2D Graphics2D painter -> BufferedImage (PNG)"]
    Painter --> Phase1["Phase 1: Gradle renderPreviews + golden pixel diff in CI"]
    Painter --> Phase2["Phase 2: IntelliJ / Android Studio Preview tool window"]
```

## Fidelity contract

A JVM preview is an approximation of native web, Android, GTK4, and iOS renderers, and will advertise that honestly rather than hiding differences:
- `PreviewFlags` track active approximations (`GLASS_APPROX`, `FONT_SUBSTITUTE`, `PLATFORM_EXACT`).
- Rendered preview images include an opt-out footer strip displaying the renderer (`birch-jvm`) and active flags.
- Fonts and canvas dimensions are locked for deterministic golden-image diffs across machines.

## Priority & Sequencing Notes

- **Why P3:** `birch-preview` is a decoupled downstream consumer of `WidgetFactory` and `FlexLiteLayoutEngine` (making no changes to `birch-core`'s composition runtime or existing renderers), so waiting carries minimal late-change penalty. With [Compose Multiplatform Interop](../interop/compose-multiplatform.md) (`PR #28`), P2 core (`native-interop.md`), plain-field `BirchNode` (partial `#15`, `PR #42`), and multiplatform CI (`PR #31`, `PR #46`) now shipped, the remaining prerequisites before golden-image previews are Core Hardening Wave 2 (`Modifier` allocation cleanup for `#9`/`#15`, constraint-based `FlexLiteLayoutEngine`, transparent `Box`/`Column`/`Row` separation from `Surface` for `#3`) and [`text-field.md`](text-field.md).
- **Split execution — High-value CI Phases 0–1 vs. Deferred IDE Plugin Phase 2:**
  - **Phases 0–1 (Headless JVM renderer + `@BirchPreview` Gradle golden-image CI task):** Build right after `TextField` and Core Hardening Wave 2 settle — adds headless visual/renderer regression CI coverage alongside remaining `#13` test gaps (`birch-android` unit tests, `birch-swiftui` XCTest, and `:birch-compose` `webTest` in CI) and exercises `FlexLiteLayoutEngine` with zero Skiko/Compose UI dependency (complementary to `:birch-compose`'s JVM target, which tests `ComposeDirectRenderer` via Skiko, and the Hyprland desktop screenshot script in `.agents/skills/pr-creation/`).
  - **Phase 2 (IntelliJ IDEA / Android Studio plugin):** Carries the highest ongoing maintenance overhead (IntelliJ Platform SDK churn, classloader isolation, Gradle Tooling API) and zero architectural lock-in penalty from waiting; defer to last across the roadmap until widgets and `@BirchPreview` stabilize.
- **Current `WidgetFactory` surface (20 node factories + upcoming `textField()`):**
  - `FlexLiteLayoutEngine` is **already extracted** in `birch-core/src/commonMain/kotlin/dev/babananick/birch/core/layout/FlexLiteLayout.kt` (`PR #20`, extended with `FlowRow`/`FlowColumn` in `PR #38` and custom `Layout` in `PR #39`/`#42`), and is planned to move into desktop/JVM-only `:birch-layout-flex` (`dev.babananick.birch.layout.flex`) per [Flex-Lite Layout Extraction](flex-layout-extraction.md).
  - `HeadlessWidgetFactory` must implement all current `WidgetFactory` contracts (`root`, `box`, `column`, `row`, `scrollColumn`, `flowRow`, `flowColumn`, `layout`, `lazyList`, `text`, `button`, `switch`, `checkbox`, `radioButton`, `spacer`, `image`, `dialog`, `bottomSheet`, `popup`, `host` placeholder tracked via `PreviewFlags`), plus upcoming `textField()` ([`text-field.md`](text-field.md)).

## Planned phases

### Phase 0 — Headless JVM renderer (`birch-preview`)
- New JVM-only module containing `HeadlessWidgetFactory`, `SceneRenderer` (`FlexLiteLayoutEngine` producing immutable `LayoutRect` bounds), `Java2DScene` (`Graphics2D` painting solid/gradient fills, rounded rects, borders, images, text, controls, and top-layer overlays), and public `PreviewRenderer.render(content, width, height, theme): BufferedImage`.
- Verified by JVM tests rendering `CounterApp`, showcase screens, and form layouts deterministically without Android SDK.

### Phase 1 — `@BirchPreview` & Gradle PNG task
- Ships a binary-retained annotation:
  ```kotlin
  @Retention(AnnotationRetention.BINARY)
  @Target(AnnotationTarget.FUNCTION)
  annotation class BirchPreview(val width: Int = 320, val height: Int = 240, val dark: Boolean = false)
  ```
- A `birch.preview` Gradle convention plugin adds a `renderPreviews` task that scans compiled JVM classes for no-arg `@BirchPreview` composables, writes `build/previews/<name>.png`, and supports pixel-diff golden regression checks in CI.
- Playwright screenshots of `birch-web` and headless desktop screenshots (`capture_desktop_screenshots.py`) remain complementary end-to-end checks.

### Phase 2 — IntelliJ IDEA & Android Studio plugin
- Separate `intellij-plugin` module targeting IntelliJ Platform 2024+.
- Adds gutter icons beside `@BirchPreview` functions and a preview tool window with Light/Dark, Refresh, and Resize controls, backed by an in-process classpath render fast-path (cached by FQN + file mtime) with Gradle Tooling API fallback.
- Interactive live click-through preview is explicitly deferred until static previews prove the pipeline.

## Key files & symbols

- `birch-core/src/commonMain/kotlin/dev/babananick/birch/core/WidgetFactory.kt` — Interface `HeadlessWidgetFactory` will implement
- `birch-core/src/commonMain/kotlin/dev/babananick/birch/core/layout/FlexLiteLayout.kt` — Shared `FlexLiteLayoutEngine` and `LayoutMeasurer` (targeted for `:birch-layout-flex`)
- [Flex-Lite Layout Extraction Plan](flex-layout-extraction.md) — Planned `:birch-layout-flex` extraction (`dev.babananick.birch.layout.flex`)
- [TextField Widget Plan](text-field.md) — Upcoming `BirchTextFieldNode` contract to render in `HeadlessWidgetFactory`
- [Roadmap & Design Decisions](roadmap.md) — Overall roadmap context
