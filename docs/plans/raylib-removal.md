# Raylib Removal Plan (`birch-raylib`)

> **Status: Completed** (executed ahead of [Flex-Lite Layout Extraction](flex-layout-extraction.md)).
> **Priority: P1.5 — High (Pre-Widget Hardening & Cleanup)** | **Complexity: Low–Medium (Mechanical Deletion & Doc Scrub)** | **Late-Change Risk: High (Every New Widget Multiplies Raylib Debt)** — see [Roadmap Prioritization](roadmap.md#plan-prioritization).

This plan documents the forensic audit of `birch-raylib`'s impact on `birch-core`, the strategic rationale for removing `birch-raylib`, and the exact step-by-step execution checklist to delete raylib and all of its build, CI, IDE, sample, and documentation references cleanly.

---

## Core Isolation Audit Summary

A full audit of `birch-core` on `main` shows that **`birch-core` is already isolated from `birch-raylib`** and remains completely stable whether raylib is frozen or removed:

- **Zero raylib dependencies or runtime hacks:** `BirchComposition`, `BirchRuntime`, `BirchApplier`, `BirchNode`, `Nodes.kt`, `OverlayNodes.kt`, `Widgets.kt`, `Overlays.kt`, `OverlayState.kt`, `Modifier.kt`, `Style.kt`, `Theme.kt`, `DeviceTheme.kt`, `Units.kt`, `BirchLazyListNode`, `LazySlotManager`, `LazyViewportWindow`, `BirchImageNode`, `ImageNetworkEngine`, `ImageSource`, `BirchDevTools`, and `DevOverlay` contain **zero** raylib-specific code paths or compromises.
  - Legacy `NodeProp` / `SnapshotStateList` backing (which originated from the early Android mirror) was already removed in PR #42.
  - Raylib's `dlopen(libcurl)` / `dlopen(libwebp)` shim lives exclusively inside `birch-raylib/src/nativeInterop/cinterop/raylib.def`, never in `birch-core`.
  - Desktop native targets (`linuxX64`, `macosArm64`, `mingwX64`) in `birch-core/build.gradle.kts` are shared with `birch-gtk`, `birch-interop`, `birch-animation`, and `birch-test`, so they remain unchanged.
- **Only one narrow raylib-originated area inside `birch-core`:** `FlexLiteLayoutEngine` (`birch-core/src/commonMain/kotlin/dev/babananick/birch/core/layout/FlexLiteLayout.kt`) retains ~110 LOC of synthetic (non-native) leaf sizing and button-child layout fallbacks that in production today are exercised only by `birch-raylib`:
  - 8 constructor sizing parameters (`buttonPaddingH`, `buttonPaddingV`, `emptyButtonWidth`, `emptyButtonHeight`, `switchWidth`, `switchHeight`, `checkboxSize`, `radioButtonSize`);
  - `LayoutMeasurer.measureText(node)` (which forces `birch-gtk` to keep an unreachable `override fun measureText` stub in `GtkNodes.kt`);
  - `intrinsicSize()` leaf branches (`BirchTextNode`, `BirchButtonNode`, `BirchSwitchNode`, `BirchCheckboxNode`, `BirchRadioButtonNode`);
  - `layoutButton()` (skipped whenever `measureNativeOuter(node)` is non-null, as in `birch-gtk`).
  These fallbacks are cleanly gated behind `measureNativeOuter`, are safe to keep if headless JVM [Preview Tooling](previews.md) consumes them, and are cleanly isolated from mobile/web targets by [Flex-Lite Layout Extraction](flex-layout-extraction.md).
- **One cosmetic error string & KDoc mentions:** `WidgetFactory.kt` (`LocalWidgetFactory` default error text) still mentions `BirchRaylib.runWindow on desktop` (and omits `BirchGtk.runWindow`), and 15 `birch-core` files mention `raylib` in KDoc examples only.

---

## Why Remove `birch-raylib`?

Birch's core proposition is **Compose Runtime driving real platform-native UI toolkits** (Browser DOM, Jetpack Compose / Android, iOS UIKit & SwiftUI, GTK4) with zero Skia/Skiko canvas rendering. **Raylib is an immediate-mode game/graphics library, not a UI toolkit**, so maintaining it forces Birch to hand-build an entire UI toolkit in OpenGL and C:

1. **Every new feature multiplies custom-engine debt:**
   - Already built just for raylib: custom immediate-mode `Switch`/`Checkbox`/`RadioButton` drawing, manual word wrapping (`wrapTextLines`), custom `RaylibScissorStack`, manual modal scrim/hit-testing/Escape routing, Base64-embedded Noto Sans TTFs, and 356 lines of raw C `dlopen` bindings for `libcurl` and `libwebp` in `raylib.def`.
   - Impending wall: upcoming `TextField` / text input (cursor, selection, clipboard, IME/CJK preedit, dead keys, BiDi, multiline editing), keyboard focus traversal, accessibility / screen readers, live OS dark mode, native scrollbars/physics, and multi-script font fallback (`BirchFonts.kt` loads only ASCII + Latin-1 + 8 punctuation codepoints).
2. **Disproportionate maintenance churn:**
   - **13 of 26 commits (50%)** in repository history touched `birch-raylib/`.
   - In PR #42 (`8ebfeb09`), `birch-raylib/` accounted for **`+1,404 / -139` lines** — larger than `birch-web/` (`+1,049`) or `birch-compose/` (`+406`).
3. **Not lightweight enough to justify the compromise:**
   - Measured desktop benchmarks (see `samples/COMPARISON.md` and `docs/renderers/desktop-raylib-profiling.md` in git history) show ~75–109 MiB RSS (OpenGL/Mesa/raylib baseline + `+2.19 MiB` UTF-16 Base64 font constants) and idle CPU spent spinning in VSync/`WaitTime()`.
4. **Freezing without removing is the worst option:** Keeping `:birch-raylib` in `settings.gradle.kts` and CI while "frozen" still forces every `WidgetFactory`, `BirchNode`, `Modifier`, or `RendererContractTest` change to patch `birch-raylib` and keeps CI paying the Linuxbrew raylib install cost.

### Benefits vs. Losses

| Aspect | Impact of Removing `birch-raylib` |
|---|---|
| **Benefits** | • Unblocks faster delivery on `TextField`, `Modifier.clickable`/focus/semantics ([Core Hardening Wave 2](roadmap.md#core-hardening-and-base-contracts-wave-2)), `birch-resources`, and navigation.<br>• Eliminates `brew install raylib` and `:birch-raylib:linuxX64Test` from GitHub Actions CI (`linux-native-tests`).<br>• Deletes 4 Gradle modules, `BirchRaylibPlugin` font codegen, `RaylibLocator`, ~860 KB of checked-in TTF binaries + OFL license notice, and the 356-line C `dlopen` shim.<br>• Aligns the entire framework around real native widget toolkits.<br>• Simplifies PR screenshot/site verification and IDE run configurations. |
| **Losses** | • Drops the game/C-host HUD embedding story (`BirchRaylibSurface` + `NodePainter` in `samples/showcase/interop/raylib`); note GTK4 retains C-host native interop via `samples/showcase/interop/gtk/c_host`.<br>• Removes the currently verified non-JVM macOS/Windows desktop backend until GTK4 G3 ([GTK Desktop Renderer Plan](gtk-renderer.md)) or native macOS/Windows backends land (`:birch-compose` continues to cover JVM Desktop).<br>• Removes the C11 + raylib desktop benchmark reference (`samples/native/desktop`). |

---

## Step-by-Step Removal Plan

### Step 1 — Delete Raylib Modules, Build Logic, Native Sample & Raylib Docs

Delete these directories and files:

- **Renderer module:** `birch-raylib/` (Kotlin sources, `raylib.def`, Noto Sans TTFs & `LICENSE-OFL.txt`, native tests)
- **Birch raylib samples:**
  - `samples/birch/raylib/`
  - `samples/showcase/views/raylib/`
  - `samples/showcase/interop/raylib/` (including `c_host/`)
- **Native C11 + raylib reference sample:** `samples/native/desktop/` *(open scope check: delete unless explicitly repurposed as a C11 + GTK4 benchmark counterpart)*
- **Gradle convention plugin & locator:**
  - `build-logic/convention/src/main/kotlin/dev/babananick/birch/convention/BirchRaylibPlugin.kt`
  - `build-logic/convention/src/main/kotlin/dev/babananick/birch/convention/RaylibLocator.kt`
- **Raylib-only documentation pages:**
  - `docs/renderers/desktop-raylib.md`
  - `docs/renderers/desktop-raylib-profiling.md`

### Step 2 — Unregister Gradle Modules, Plugin, `.gitignore` & `gradle.properties`

1. `settings.gradle.kts` — remove:
   - `include(":birch-raylib")`
   - `include(":samples:birch:raylib")`
   - `include(":samples:showcase:interop:raylib")`
   - `include(":samples:showcase:views:raylib")`
2. `build.gradle.kts` — remove `id("birch.raylib") apply false`.
3. `build-logic/convention/build.gradle.kts` — remove the `create("birchRaylib") { ... }` plugin descriptor.
4. `gradle.properties` — **keep** `kotlin.mpp.enableCInteropCommonization=true` and `kotlin.mpp.enableCInteropCommonization.nowarn=true` (`birch-gtk` depends on them per `GtkLocator.kt`), and update the explanatory comment to reference `dev.babananick.birch.gtk.cinterop.*` instead of `raylib.*`.
5. `.gitignore` — remove `samples/native/desktop/build/` and `samples/showcase/interop/raylib/c_host/build/`.
6. `samples/birch/app/build.gradle.kts` — remove `:samples:birch:raylib` comments while keeping `linuxX64()`, `macosArm64()`, and `mingwX64()` targets for GTK4.

### Step 3 — Update CI, IDE Run Configurations & Agent Skills

1. `.github/workflows/ci.yml`:
   - Rename job `Linux Native, GTK4 & Raylib Tests` → `Linux Native & GTK4 Tests`.
   - Rename step `Install GTK4, Xvfb, and Raylib` → `Install GTK4 and Xvfb`.
   - Delete Linuxbrew `brew install raylib`, `BIRCH_RAYLIB_ROOT`, and `LD_LIBRARY_PATH` setup (keep `libgtk-4-dev pkg-config xvfb xauth libxkbcommon-dev`; verify whether `libgl1-mesa-dev` can also be dropped cleanly with GTK4 Cairo tests).
   - Remove `:birch-raylib:linuxX64Test` from the Gradle test invocation.
2. `.idea/runConfigurations/`:
   - Delete 8 raylib run configuration XMLs:
     - `Samples_Desktop_Native_C_Raylib.xml`
     - `Samples_Desktop_Raylib_Linux.xml`, `Samples_Desktop_Raylib_macOS.xml`, `Samples_Desktop_Raylib_Windows.xml`
     - `Showcase_Interop_Desktop_Raylib_C_Host_Linux.xml`
     - `Showcase_Views_Desktop_Raylib_Linux.xml`, `Showcase_Views_Desktop_Raylib_macOS.xml`, `Showcase_Views_Desktop_Raylib_Windows.xml`
   - Rename `Tests_Linux_Native_GTK4_and_Raylib.xml` → `Tests_Linux_Native_GTK4.xml`, update `name="Tests - Linux Native (GTK4)"`, and delete `<option value=":birch-raylib:linuxX64Test" />`.
3. Agent skills & scripts:
   - `.agents/skills/pr-creation/SKILL.md` — remove raylib test, build, and screenshot instructions.
   - `.agents/skills/pr-creation/scripts/capture_desktop_screenshots.py` — remove `raylib`, `views-raylib`, `interop-raylib`, and `native` targets, CLI flags (`--raylib-bin`, `--views-raylib-bin`, `--native-bin`), and defaults.
   - `.agents/skills/pr-creation/scripts/publish_static_site.py` — remove `birch-raylib.png`, `views-raylib.png`, `interop-raylib.png`, and `native-desktop.png` portal entries.
   - `.agents/skills/compose-applier-native-testing/SKILL.md` — remove Raylib references (keep GTK, Apple UI, Android, Web).

### Step 4 — Scrub Code, UI Strings & KDoc Mentions in Remaining Modules

1. **Runtime string & sample UI text:**
   - `birch-core/src/commonMain/kotlin/dev/babananick/birch/core/WidgetFactory.kt` — update `"BirchRaylib.runWindow on desktop"` to `"BirchGtk.runWindow on desktop"`.
   - `samples/showcase/views/app/src/commonMain/kotlin/dev/babananick/birch/showcase/views/FlowDemo.kt` — remove `"Raylib"` from the sample tag list.
   - `samples/showcase/views/app/src/commonMain/kotlin/dev/babananick/birch/showcase/views/BirchViewsDemo.kt` — remove `"and raylib"` from the gradient card description.
2. **KDoc & comment cleanup:**
   - Update KDoc examples in 15 `birch-core` files (`BirchComposition.kt`, `BirchRuntime.kt`, `Nodes.kt`, `DevTools.kt`, `BirchImageNode.kt`, `ImageSource.kt`, `ImageNetworkEngine.kt`, `FlexLiteLayout.kt`, `LazySlotManager.kt`, `LazyViewportWindow.kt`, `DeviceTheme.kt`, `Style.kt`, `Modifier.kt`, `Overlays.kt`, `Widgets.kt`) — replace raylib mentions with GTK4 or remove raylib from renderer lists.
   - Update `birch-interop/src/commonMain/kotlin/dev/babananick/birch/interop/BirchScreen.kt` KDoc.
   - Update sample comments in `AnimationDemo.kt`, `LayoutGallery.kt`, `ScrollDemo.kt`, and `ImageDemo.kt`.

### Step 5 — Scrub Documentation & Root Markdown Files

1. **Docs navigation & top-level indexes (required for `mkdocs build --strict`):**
   - `docs/toc.md` — remove `desktop-raylib.md` and `desktop-raylib-profiling.md` entries and raylib wording.
   - `llms.txt`, `README.md`, `samples/showcase/interop/README.md`, and `samples/COMPARISON.md` (remove §3 Raylib Desktop benchmark and §8 Raylib optimization ROI).
2. **Active documentation pages under `docs/`:**
   - `docs/renderers/`: [overview.md](../renderers/overview.md) (update renderer count from 6 to 5 and remove raylib columns/rows/links), [desktop-gtk.md](../renderers/desktop-gtk.md).
   - `docs/getting-started/`: [quick-start.md](../getting-started/quick-start.md), [environment-setup.md](../getting-started/environment-setup.md), [running-samples.md](../getting-started/running-samples.md).
   - `docs/internals/`: [build-system.md](../internals/build-system.md), [composition-and-nodes.md](../internals/composition-and-nodes.md), [writing-a-renderer.md](../internals/writing-a-renderer.md) (use Java2D/Skia canvas as the immediate-mode walk example).
   - `docs/core/`: [mental-model.md](../core/mental-model.md), [widgets.md](../core/widgets.md), [overlays.md](../core/overlays.md), [units-and-typography.md](../core/units-and-typography.md), [devtools.md](../core/devtools.md).
   - `docs/layout/`: [custom-layout.md](../layout/custom-layout.md), [layout-deep-dive.md](../layout/layout-deep-dive.md), [lazy-lists.md](../layout/lazy-lists.md), [scrolling-and-overlays.md](../layout/scrolling-and-overlays.md).
   - `docs/styling/`: [device-theme.md](../styling/device-theme.md), [modifier-vs-style.md](../styling/modifier-vs-style.md), [paint-and-style-dsl.md](../styling/paint-and-style-dsl.md).
   - `docs/animation/`: [animations.md](../animation/animations.md).
   - `docs/interop/`: [compose-multiplatform.md](../interop/compose-multiplatform.md).
   - `docs/plans/`: [roadmap.md](roadmap.md), [compose-interop.md](compose-interop.md), [gtk-renderer.md](gtk-renderer.md), [native-interop.md](native-interop.md), [navigation.md](navigation.md), [previews.md](previews.md), [resources.md](resources.md), [text-field.md](text-field.md) (remove out-of-scope `birch-raylib` note once raylib is deleted).
3. **Root historical log:**
   - `PROJECT.md` — decide at execution time whether to leave as an untouched historical v1.0–v1.1 log or scrub raylib mentions to achieve zero global grep matches.

### Step 6 — Verification

1. **Zero stray references check:**
   ```bash
   rg -i "raylib|nodepainter|birchfonts|notosans|rlgl" --hidden --glob '!.git/**' --glob '!**/build/**' --glob '!**/.gradle/**'
   ```
   Must return 0 matches (excluding any intentionally preserved historical log lines in `PROJECT.md` if kept).
2. **Multiplatform test suites:**
   ```bash
   export JAVA_HOME=/home/linuxbrew/.linuxbrew/opt/openjdk@21
   export PATH="$JAVA_HOME/bin:$PATH"

   ./gradlew :birch-core:jvmTest :birch-test:jvmTest :birch-interop:jvmTest :birch-animation:jvmTest :birch-compose:jvmTest --console=plain
   BIRCH_REQUIRE_GTK_DISPLAY=1 GSK_RENDERER=cairo xvfb-run -a -s "-screen 0 1280x800x24" \
     ./gradlew :birch-core:linuxX64Test :birch-interop:linuxX64Test :birch-animation:linuxX64Test :birch-gtk:linuxX64Test --console=plain
   ./gradlew :birch-core:jsBrowserTest :birch-core:wasmJsBrowserTest :birch-web:jsBrowserTest :birch-web:wasmJsBrowserTest --console=plain
   ```
3. **Sample builds:**
   ```bash
   ./gradlew :samples:birch:gtk:linkDebugExecutableLinuxX64 :samples:showcase:views:gtk:linkDebugExecutableLinuxX64 :samples:birch:android:assembleDebug :samples:birch:app:jsBrowserDistribution --console=plain
   ```
4. **Documentation strict build (matches `.github/workflows/docs.yml`):**
   ```bash
   mkdocs build --strict
   ```
   Must exit 0 with zero missing-link or navigation warnings.

---

## Pitfalls & Guardrails

- **Do not remove `kotlin.mpp.enableCInteropCommonization=true` from `gradle.properties`:** `birch-gtk` requires it for IDE resolution of `dev.babananick.birch.gtk.cinterop.*` in shared native source sets.
- **Do not drop `linuxX64()`, `macosArm64()`, or `mingwX64()` from `birch-core`:** `birch-gtk`, `birch-interop`, `birch-animation`, and `birch-test` declare and compile those targets.
- **Keep `docs/toc.md` in sync with deleted pages:** `.github/scripts/mkdocs_hooks.py` builds the MkDocs navigation directly from `docs/toc.md`, so leaving links to deleted `desktop-raylib*.md` pages will break `mkdocs build --strict`.

---

## Key files & symbols

- `birch-raylib/` — Standalone immediate-mode desktop renderer module to remove
- `build-logic/convention/src/main/kotlin/dev/babananick/birch/convention/BirchRaylibPlugin.kt` & `RaylibLocator.kt` — Raylib Gradle cinterop/font-embedding plugin and install locator
- `birch-core/src/commonMain/kotlin/dev/babananick/birch/core/WidgetFactory.kt` — `LocalWidgetFactory` error message mentioning `BirchRaylib.runWindow`
- `birch-core/src/commonMain/kotlin/dev/babananick/birch/core/layout/FlexLiteLayout.kt` — Shared layout engine (synthetic leaf defaults only used in production by raylib today; see [Flex-Lite Layout Extraction](flex-layout-extraction.md))
- `.github/workflows/ci.yml` — CI job installing Linuxbrew `raylib` and running `:birch-raylib:linuxX64Test`
- `docs/plans/roadmap.md` — Overall roadmap context
