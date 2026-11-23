# Preview Tooling Plan (`birch-preview`)

> **Status: Planned** (not yet started).

Android Studio's `@Preview` machinery relies on Compose UI bytecode transforms and closed IntelliJ Platform internals that cannot be imported by Birch. Instead, Birch's preview plan builds an honest, fast **headless JVM renderer** first — powering both CI screenshot regression tests and a future IntelliJ/Android Studio plugin.

## Why a headless JVM renderer comes first

Because `birch-core` is pure Kotlin with a JVM target, a `WidgetFactory` + tree walker can render any Birch composable directly to a `java.awt.image.BufferedImage` using `Graphics2D` — in milliseconds, with **zero Android SDK, emulator, or browser startup**:

```text
  @BirchPreview composable
    └── HeadlessWidgetFactory + single-tick BirchComposition (JVM)
          └── Flex-lite layout (Rect bounds)
                └── Java2D Graphics2D painter -> BufferedImage (PNG)
                      ├── Phase 1: Gradle renderPreviews + golden pixel diff in CI
                      └── Phase 2: IntelliJ / Android Studio Preview tool window
```

## Fidelity contract

A JVM preview is an approximation of native web, Android, raylib, and iOS renderers, and will advertise that honestly rather than hiding differences:
- `PreviewFlags` track active approximations (`GLASS_APPROX`, `FONT_SUBSTITUTE`, `PLATFORM_EXACT`).
- Rendered preview images include an opt-out footer strip displaying the renderer (`birch-jvm`) and active flags.
- Fonts and canvas dimensions are locked for deterministic golden-image diffs across machines.

## Planned phases

### Phase 0 — Headless JVM renderer (`birch-preview`)
- New JVM-only module containing `HeadlessWidgetFactory`, `SceneRenderer` (flex-lite layout producing immutable `Rect` bounds), `Java2DScene` (`Graphics2D` painting solid/gradient fills, rounded rects, borders, and text), and public `PreviewRenderer.render(content, width, height, theme): BufferedImage`.
- Verified by JVM tests rendering `CounterApp` deterministically without Android SDK.

### Phase 1 — `@BirchPreview` & Gradle PNG task
- Ships a binary-retained annotation:
  ```kotlin
  @Retention(AnnotationRetention.BINARY)
  @Target(AnnotationTarget.FUNCTION)
  annotation class BirchPreview(val width: Int = 320, val height: Int = 240, val dark: Boolean = false)
  ```
- A `birch.preview` Gradle convention plugin adds a `renderPreviews` task that scans compiled JVM classes for no-arg `@BirchPreview` composables, writes `build/previews/<name>.png`, and supports pixel-diff golden regression checks in CI.
- Playwright screenshots of `birch-web` remain an optional complement for browser-exact verification.

### Phase 2 — IntelliJ IDEA & Android Studio plugin
- Separate `intellij-plugin` module targeting IntelliJ Platform 2024+.
- Adds gutter icons beside `@BirchPreview` functions and a preview tool window with Light/Dark, Refresh, and Resize controls, backed by an in-process classpath render fast-path (cached by FQN + file mtime) with Gradle Tooling API fallback.
- Interactive live click-through preview is explicitly deferred until static previews prove the pipeline.

## Key files & symbols

- `birch-core/src/commonMain/kotlin/birch/core/WidgetFactory.kt` — Interface `HeadlessWidgetFactory` will implement
- `birch-raylib/src/nativeMain/kotlin/birch/raylib/BirchRaylibHost.kt` — Flex-lite layout reference
- `docs/plans/roadmap.md` — Overall roadmap context
