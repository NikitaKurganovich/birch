# Flex-Lite Layout Extraction Plan (`birch-layout-flex`)

> **Status: Planned** (independent of, and sequenced right after, raylib removal in `PR #45`).
> **Priority: P1.5 — High (Core Surface Slimming)** | **Complexity: Low–Medium** | **Late-Change Risk: Low** — see [Roadmap Prioritization](roadmap.md#plan-prioritization).

This plan extracts `FlexLiteLayoutEngine` and its supporting layout-spec types out of `:birch-core` into a dedicated Kotlin Multiplatform module `:birch-layout-flex` so Android, Web (`js` / `wasmJs`), iOS (`UIKit` / `SwiftUI`), `:birch-compose`, `:birch-animation`, and `:birch-interop` stop compiling and shipping dead flex-lite layout code.

---

## Motivation

`birch-core/src/commonMain/kotlin/dev/babananick/birch/core/layout/FlexLiteLayout.kt` (~1,020 LOC) was promoted into `birch-core` in PR #20 so desktop renderers could share one container/overlay layout solver:

- **Unused on non-desktop/non-preview targets:** `birch-web` (CSS Flexbox/Grid), `birch-android` / `birch-compose` (`ComposeDirect`), `birch-ios` (UIKit Auto Layout & SwiftUI stacks), `birch-animation`, and `birch-interop` never call `FlexLiteLayoutEngine`, `LayoutMeasurer`, `LayoutRect`, `LayoutResult`, `LayoutInsets`, `ModifierLayoutSpec`, `toLayoutSpec()`, or `scaleElement()`.
- **Needed only by native desktop & JVM preview targets:** Only `:birch-gtk` (and the planned headless JVM renderer `:birch-preview` in [Preview Tooling](previews.md)) consumes `FlexLiteLayoutEngine`.
- **Target scoping eliminates dead code everywhere else:** Declaring only `jvm()`, `linuxX64()`, `macosArm64()`, and `mingwX64()` in `:birch-layout-flex` keeps `FlexLiteLayoutEngine` completely out of Android DEX, Web JS/Wasm bundles, and iOS frameworks.

---

## Architectural Boundary & API Split

### 1. Module Name & Package

- **Gradle module:** `:birch-layout-flex` (directory `birch-layout-flex/`).
- **Kotlin package:** `dev.babananick.birch.layout.flex` (dedicated package name rather than reusing `dev.babananick.birch.core.layout`, avoiding JVM/KMP split-package collisions with `:birch-core`).

### 2. What Stays in `:birch-core` (`package dev.babananick.birch.core.layout`)

- All of `birch-core/src/commonMain/kotlin/dev/babananick/birch/core/layout/CustomLayout.kt`: `LayoutConstraints`, `BirchMeasurable`, `BirchPlaceable`, `BirchPlacementScope`, `BirchLayoutResult`, `layout()`, `LayoutPolicy`.
- **`LayoutSize`** (currently in `FlexLiteLayout.kt`) **must stay in `:birch-core`** — move it into `CustomLayout.kt` (preserving `dev.babananick.birch.core.layout.LayoutSize`) because:
  - `BirchMeasurable.intrinsicSize: LayoutSize` in `CustomLayout.kt` exposes it directly;
  - `birch-web` (`DomRenderer.kt`) and `birch-compose` (`BirchCustomLayout.kt`) import `dev.babananick.birch.core.layout.LayoutSize`.
- *(Optional cleanup while editing `CustomLayout.kt`: delete unused `ChildPlacement`, which has zero references across the repository.)*

### 3. What Moves to `:birch-layout-flex` (`package dev.babananick.birch.layout.flex`)

- `LayoutRect`, `LayoutInsets`, `ModifierLayoutSpec`, `Modifier.toLayoutSpec()` *(now delegates to `ResolvedModifier`, which landed in Wave 2A)*, `BirchNode.scaleElement()`, `LayoutMeasurer`, `LayoutResult`, and `FlexLiteLayoutEngine`.
- **Zero `internal` dependencies:** Audit confirmed `FlexLiteLayout.kt` uses only `public` APIs from `:birch-core`, so `:birch-layout-flex` compiles against `:birch-core` without widening visibility on any core internal members.
- **Default `measureText` cleanup:** Give `LayoutMeasurer.measureText(node: BirchTextNode): LayoutSize = LayoutSize.Zero` a default implementation in `:birch-layout-flex` so `:birch-gtk` can delete its dead `override fun measureText` boilerplate in `GtkNodes.kt`, while keeping `measureText` overridable for unit tests and future headless JVM [Preview Tooling](previews.md).

### 4. Target Set & Dependency Visibility

- **`:birch-layout-flex` targets:** `jvm()`, `linuxX64()`, `macosArm64()`, `mingwX64()` only — **no** `androidTarget()`, `js()`, `wasmJs()`, or `ios*()`.
- **`:birch-layout-flex` dependencies:**
  - `commonMain`: `api(project(":birch-core"))` (its public API accepts/returns `BirchNode`, `LayoutSize`, `Modifier`, `ScaleElement`).
  - `commonTest`: `implementation(project(":birch-test"))`, `implementation(libs.kotlin.test)`, `implementation(libs.coroutines.test)`.
- **Consumer dependency visibility:**
  - `:birch-gtk` uses `implementation(project(":birch-layout-flex"))` — verified all `FlexLiteLayout` usage in `GtkNodes.kt` and `GtkCss.kt` is `internal`, so downstream GTK applications do not see `:birch-layout-flex` on their compile classpath.

---

## Step-by-Step Extraction Plan

### Step 1 — Create `:birch-layout-flex` & Move Production Code

1. Register `include(":birch-layout-flex")` in `settings.gradle.kts`.
2. Create `birch-layout-flex/build.gradle.kts` applying `id("birch.kmp")` and `id("birch.compose")` (needed for composable test harnesses in `commonTest`), declaring `jvm()`, `linuxX64()`, `macosArm64()`, and `mingwX64()` targets and the `commonMain` / `commonTest` dependencies above.
3. Move `LayoutSize` from `FlexLiteLayout.kt` into `birch-core/src/commonMain/kotlin/dev/babananick/birch/core/layout/CustomLayout.kt` (keeping `package dev.babananick.birch.core.layout`).
4. Move the remaining contents of `FlexLiteLayout.kt` into `birch-layout-flex/src/commonMain/kotlin/dev/babananick/birch/layout/flex/FlexLiteLayout.kt`:
   - Change `package dev.babananick.birch.core.layout` → `package dev.babananick.birch.layout.flex`.
   - Import `dev.babananick.birch.core.layout.*` (`BirchLayoutResult`, `BirchMeasurable`, `BirchPlaceable`, `BirchPlacementScope`, `LayoutConstraints`, `LayoutSize`).
   - Add default `= LayoutSize.Zero` on `LayoutMeasurer.measureText(node: BirchTextNode)`.
5. Delete `birch-core/src/commonMain/kotlin/dev/babananick/birch/core/layout/FlexLiteLayout.kt`.

### Step 2 — Update `:birch-gtk`

1. `birch-gtk/build.gradle.kts` — add `implementation(project(":birch-layout-flex"))` to `commonMain.dependencies`.
2. `birch-gtk/src/nativeMain/kotlin/dev/babananick/birch/gtk/GtkNodes.kt`:
   - Keep `import dev.babananick.birch.core.layout.LayoutSize`.
   - Update `FlexLiteLayoutEngine`, `LayoutMeasurer`, `LayoutRect`, `LayoutResult`, `scaleElement`, and `toLayoutSpec` imports from `dev.babananick.birch.core.layout.*` → `dev.babananick.birch.layout.flex.*`.
   - Delete the unreachable `override fun measureText(node: BirchTextNode)` override.
3. `birch-gtk/src/nativeMain/kotlin/dev/babananick/birch/gtk/GtkCss.kt` — update `import dev.babananick.birch.core.layout.toLayoutSpec` → `import dev.babananick.birch.layout.flex.toLayoutSpec`.

### Step 3 — Split & Migrate Tests Cleanly

**Test-visibility constraint:** `BirchNode.insertChildAt(...)` is `internal` to `:birch-core`, and `Test*Node` / `RecompositionBudgetHarness` live in `birch-core/src/commonTest`. Tests moved into `:birch-layout-flex/src/commonTest` cannot call `internal` core members directly.

1. **Add `birch-layout-flex/src/commonTest/kotlin/dev/babananick/birch/layout/flex/FlexTestSupport.kt`:**
   - Provide lightweight `FlexTest*Node` subclasses extending the `public abstract` `Birch*Node` contracts plus a `FlexTestWidgetFactory` implementing `WidgetFactory`.
   - Implement `attach(parent: BirchNode, vararg children: BirchNode)` using `BirchApplier`'s **public** `down(parent)` / `insertBottomUp(index, child)` / `up()` APIs (zero visibility changes needed in `:birch-core`).
2. **Move full FlexLite test suites (`birch-core` → `birch-layout-flex`):**
   - `birch-core/src/commonTest/kotlin/dev/babananick/birch/core/layout/FlexLiteLayoutTest.kt` → `birch-layout-flex/src/commonTest/kotlin/dev/babananick/birch/layout/flex/FlexLiteLayoutTest.kt`
   - `birch-core/src/commonTest/kotlin/dev/babananick/birch/core/layout/FlowLayoutTest.kt` → `birch-layout-flex/src/commonTest/kotlin/dev/babananick/birch/layout/flex/FlowLayoutTest.kt`
   - Update imports to `dev.babananick.birch.layout.flex.*` and use `FlexTestSupport`'s `attach(...)` helper.
3. **Split mixed test files (keep non-FlexLite tests inside `birch-core`):**
   - `LayoutAndViewportFuzzTest.kt`:
     - Move `flexLiteLayoutHandlesBoundaryConstraintsNegativeValuesAndHugeText` → `birch-layout-flex/src/commonTest/kotlin/dev/babananick/birch/layout/flex/FlexLiteFuzzTest.kt`.
     - Keep `lazyViewportWindowFuzzHandlesExtremeOverscanExtentsAndScrollOffsets` and `extremeStateMutationsConvergeWithinCappedRecompositionBudget` in `birch-core` (renamed to `birch-core/src/commonTest/kotlin/dev/babananick/birch/core/lazy/ViewportAndRecompositionFuzzTest.kt`).
   - `CustomLayoutTest.kt`:
     - Keep core composable, node-emission, and `LayoutConstraints` normalization tests in `birch-core` (`layoutEmitsBirchLayoutNodeWithChildrenInOrder`, `layoutPropagatesMeasurePolicyAndModifier`, `scrollableLayoutWrapsCustomNodeInScrollNode`, `scrollableModifierOnLayoutWrapsInScrollNode`, `layoutConstraintsNormalizeInvalidAndNanBoundsAndDynamicScrollablePreservesState`).
     - Move the 5 `FlexLiteLayoutEngine` tests (`flexLiteCustomLayoutMeasuresAndPlacesChildren`, `flexLiteCustomLayoutReportsOwnSizeWhenNoExplicitSize`, `scrollableCustomLayoutReportsScrollContent`, `flexLiteCustomLayoutPaddingInsetsContent`, `scrollableGridLayoutReceivesBoundedWidthAndUnplacedChildrenGetZeroRect`) → `birch-layout-flex/src/commonTest/kotlin/dev/babananick/birch/layout/flex/FlexLiteCustomLayoutTest.kt`, driven through `StandaloneRendererHarness` from `:birch-test`.

### Step 4 — Wire CI, IDE Run Configs & Docs

1. `.github/workflows/ci.yml`:
   - Add `:birch-layout-flex:jvmTest` to `jvm-tests`.
   - Add `:birch-layout-flex:linuxX64Test` to `linux-native-tests`.
   - Add `:birch-layout-flex:macosArm64Test` to `apple-tests`.
   - Add `:birch-layout-flex:mingwX64Test` to `windows-native-tests`.
   - *(Deliberately omit `:birch-layout-flex` from `web-tests` and `iosSimulatorArm64Test`.)*
2. `.idea/runConfigurations/`:
   - Add `:birch-layout-flex:jvmTest` to `Tests_JVM_and_Compose.xml`.
   - Add `:birch-layout-flex:linuxX64Test` to `Tests_Linux_Native_GTK4.xml`.
3. Update module/package references in docs & plans:
   - [Desktop GTK4 Renderer](../renderers/desktop-gtk.md), [Build System](../internals/build-system.md), [Layout Deep Dive](../layout/layout-deep-dive.md), [Custom Layout](../layout/custom-layout.md), [GTK Desktop Renderer Plan](gtk-renderer.md), [Preview Tooling Plan](previews.md), [TextField Widget Plan](text-field.md), and [Roadmap](roadmap.md) (including [Core Hardening Wave 2](roadmap.md#core-hardening-and-base-contracts-wave-2)) to point at `:birch-layout-flex` (`dev.babananick.birch.layout.flex.FlexLiteLayoutEngine`).

### Step 5 — Verification

1. **Multiplatform test suites:**
   ```bash
   export JAVA_HOME=/home/linuxbrew/.linuxbrew/opt/openjdk@21
   export PATH="$JAVA_HOME/bin:$PATH"

   ./gradlew :birch-core:jvmTest :birch-layout-flex:jvmTest :birch-test:jvmTest :birch-interop:jvmTest :birch-animation:jvmTest :birch-compose:jvmTest --console=plain
   BIRCH_REQUIRE_GTK_DISPLAY=1 GSK_RENDERER=cairo xvfb-run -a -s "-screen 0 1280x800x24" \
     ./gradlew :birch-core:linuxX64Test :birch-layout-flex:linuxX64Test :birch-interop:linuxX64Test :birch-animation:linuxX64Test :birch-gtk:linuxX64Test --console=plain
   ./gradlew :birch-core:jsBrowserTest :birch-core:wasmJsBrowserTest :birch-web:jsBrowserTest :birch-web:wasmJsBrowserTest --console=plain
   ```
2. **Mobile & Web builds + zero leftover FlexLite symbols in `birch-core`:**
   ```bash
   ./gradlew :birch-android:assembleDebug :samples:birch:android:assembleDebug :samples:birch:app:jsBrowserDistribution :samples:birch:app:wasmJsBrowserDistribution --console=plain
   rg "FlexLiteLayout|LayoutMeasurer|LayoutRect|toLayoutSpec" birch-core/src/
   ```
   The `rg` check inside `birch-core/src/` must return **0 matches**.
3. **Desktop GTK4 sample binaries link cleanly:**
   ```bash
   ./gradlew :samples:birch:gtk:linkDebugExecutableLinuxX64 :samples:showcase:views:gtk:linkDebugExecutableLinuxX64 --console=plain
   ```

---

## Pitfalls & Future Alignment

- **Do not move `LayoutSize` out of `birch-core`:** `CustomLayout.kt`, `birch-web`, and `birch-compose` require `dev.babananick.birch.core.layout.LayoutSize`.
- **Do not keep `package dev.babananick.birch.core.layout` inside `:birch-layout-flex`:** split packages across KMP/JVM modules cause resolution conflicts. Use `dev.babananick.birch.layout.flex`.
- **Alignment with [Core Hardening Wave 2](roadmap.md#core-hardening-and-base-contracts-wave-2):** When unified cross-backend modifier precedence (`Modifier.resolveLayoutSpec()`) is added to `birch-core/ui/Modifier.kt`, `birch-layout-flex` can delegate `toLayoutSpec()` to it (or retire the duplicate parser) while keeping `FlexLiteLayoutEngine` itself out of `birch-core`.

---

## Key files & symbols

- `birch-core/src/commonMain/kotlin/dev/babananick/birch/core/layout/FlexLiteLayout.kt` — Current engine to move into `:birch-layout-flex`
- `birch-core/src/commonMain/kotlin/dev/babananick/birch/core/layout/CustomLayout.kt` — Shared custom-layout API staying in `birch-core` (receives `LayoutSize`)
- `birch-gtk/src/nativeMain/kotlin/dev/babananick/birch/gtk/GtkNodes.kt` & `GtkCss.kt` — Primary remaining consumer of `FlexLiteLayoutEngine`
- `docs/plans/previews.md` — Planned JVM preview consumer ([Preview Tooling Plan](previews.md))
- `docs/plans/roadmap.md` — Overall roadmap context
