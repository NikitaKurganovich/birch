# Birch — Project Status

> Historical engineering log covering the v1.0–v1.1 implementation pass. For current architecture, shipped backends (including `birch-gtk` on Linux and virtualized `LazyColumn`/`LazyRow`), and prioritized plans, see [`docs/toc.md`](docs/toc.md) and [`docs/plans/roadmap.md`](docs/plans/roadmap.md).

## What Birch Is

Birch is a Kotlin Multiplatform UI library that runs on the **Compose Runtime only**
(`androidx.compose.runtime`, no Compose UI). UI is described once with declarative
composables (`Column`, `Row`, `Button`, `Text`, …) and applied into a Redwood-style
node tree (`BirchApplier` / `BirchNode`). Each platform then renders that tree with its
**native** widget toolkit:

| Target            | Renderer                                            | Status      |
|-------------------|-----------------------------------------------------|-------------|
| Web (js IR)       | DOM via kotlinx-browser (`org.w3c.dom`)             | ✅ compiles |
| Web (wasmJs)      | Same DOM renderer (identical kotlinx-browser API)   | ✅ compiles |
| Android           | Compose UI mirror renderer (`BirchView` bridge)     | ✅ compiles |
| Desktop (Linux / macOS / Windows) | raylib via Kotlin/Native cinterop     | ✅ runs      |
| Desktop (GTK4 — Linux) | Native GTK4 widgets + `FlexLiteLayoutEngine` via Kotlin/Native | ✅ runs (`linuxX64`) |
| iOS               | UIKit-backed peers (`BirchKit` framework)           | ✅ compiles |

Docs (`docs/ARCHITECTURE.md`, `docs/THEMING.md`, `docs/native-setup.md`) and this
PROJECT.md + README are written.

Key design decisions:

- **Style ≠ Modifier.** `style { }` is an open, typed-token DSL for paint (colors,
  gradients, glass); `Modifier` is structure only (padding, size, grow).
- **js(IR) is the primary web target**; wasmJs is kept compiling. One DOM facade
  (`Dom.kt`) sits in front of both — kotlinx-browser 0.5.0 exposes the same
  `kotlinx.browser` + `org.w3c.dom` packages on both targets.
- **Build conventions are `.kt` plugins** (`build-logic`) using the type-safe `libs`
  accessor via the `compileOnly(files(libs.javaClass.protectionDomain.codeSource.location))`
  hack. No `alias()` in module build scripts.
- iOS v1 targets UIKit-backed peers; a SwiftUI mirror renderer is a v2 item.

## Goal

A full, buildable Gradle scaffold where the shared `CounterApp` example renders on every
platform, plus the three design docs (`ARCHITECTURE.md`, `THEMING.md`, `native-setup.md`).

## Done

- Root scaffold: `settings.gradle.kts`, `gradle/libs.versions.toml`, wrapper.
- `build-logic` convention plugins (KMP, Compose, Android library, Android app) + `Libs.kt`.
- `birch-core` complete: Units, Modifier, Style DSL, Theme, BirchNode/BirchApplier,
  WidgetFactory, widgets, BirchComposition. **Tests green (9/9).**
- `birch-web` (js + wasmJs) compiles against unified `org.w3c.dom`.
- `birch-raylib` cinterop + renderer green for `linuxX64`, `macosX64`,
  `macosArm64` and `mingwX64`; per-target generated `.def` files carry the
  linker flags and rpath, and `example-raylib` links/runs a window.
- `birch-android` mirror renderer + `example-android` app compile.
  **`example-android:assembleDebug` produces an installable APK (~9.9 MB).**
- `example-web` validated end-to-end: **`jsBrowserDistribution` emits a 465 KB
  production bundle** with the app in it (`index.html` references `example-web.js` —
  the output name must match webpack's `<projectName>.js`).
- `settings.gradle.kts` dropped `FAIL_ON_PROJECT_REPOS` (the Kotlin/JS plugin injects
  its Node.js distribution repo into the root project for webpack tasks; strict mode
  rejects it as "unknown code"). Default `PREFER_PROJECT` mode keeps modules on the
  settings repositories while the root uses the Node repo.
- Lesson learned: a stale Gradle build cache once served empty webpack stubs
  (537-byte `example-web.js`); `--rerun-tasks` on the compile task clears it.
- `birch-ios` UIKit peers + `BirchKit` host + display-link clock compile; frameworks build.
- `example-ios` Xcode project shell: `BirchExample.xcodeproj` (shared scheme, Info.plist,
  `build-frameworks.sh` build phase) hosts `CounterApp` via the Swift-callable
  `BirchExampleApp` bridge in `example-shared/src/iosMain`. The iOS framework bundles
  the shared UI + UIKit renderer into one dynamic framework.
- Raylib window close now tears the composition down (`root.dispose()`) before
  `CloseWindow()`, on the normal exit and the throw path.
- Docs written: `docs/ARCHITECTURE.md`, `docs/THEMING.md`, `docs/native-setup.md`,
  README.md, this file, `example-ios/README.md`.
- Project configures fully for Android Studio sync (`local.properties` written).

## In Progress (current todos)

1. v1.0 is complete and all four renderers were validated: web dist + Android APK
   build end-to-end; desktop example links/runs; js/wasmJs compile; iOS framework
   assembles; the Xcode shell embeds it (needs a macOS box to verify).
2. **v1.1 execution** (plan: `docs/plans/ROADMAP-v1.1.md`) — phases A and B are
   done, phase C is nearly done:

   - **Phase A (done):** `birch-core/Nodes.kt` is snapshot-backed via a private
     `NodeProp<T>` (equality-guarded `mutableStateOf`, fires `onUpdated`)
     — `onUpdated` still fires so hook-sync renderers are unchanged. Deleted dead
     `birch-web/Dom.kt`; deleted `birch-android/AndroidNodes.kt` (mirror reads core
     nodes directly); dropped the `birchState` Compose leak from `BirchView`;
     removed iOS `override var` boilerplate (spacing syncs via the stack hooks now).
     `startGlobalSnapshotNotifications` returns an `ObserverHandle`, disposed by
     `BirchRoot.dispose()`. `BirchApplier` stays `open` (ApplierTest's protected
     `current`) — documented, not a violation.
   - **Phase B (done):** `Arrangement` sealed interface (`SpacedBy`/`Start`/`End`/
     `Center`/`SpaceBetween`/`SpaceAround`/`SpaceEvenly`), `CrossAxisAlignment`
     ([**with an added `Fill` case — deviation from the locked plan, recorded in the
     roadmap decision record**] Row/Column default `alignment = Fill` to preserve v1
     stretch), `ContentAlignment` 9 anchors. Node contracts swap `spacing` →
     `arrangement`/`alignment`; Box gains `contentAlignment` (overlay semantics).
     Wired through all four renderers: web flex justify/align/gap + absolute
     overlay children; raylib `layoutLinear` rewrite (grow absorbs free space
     first, then per-mode distribution) + `layoutOverlay`; Android 1:1 mapping;
     iOS `UIStackView` distribution/alignment mapping + autolayout-constraint Box.
     **Mid-course addition:** `Arrangement.spacedBy(space, alignment)` carries an
     optional cross-axis override honored by every renderer (`null` = container's
     alignment wins). Acceptance artifact: `LayoutGallery.kt` in example-shared,
     reachable at `…#layout` on web.
   - **Phase C (done):** `DeviceTheme`/`LocalDeviceTheme`/
     `rememberPresetTheme()` + `BirchPresetThemes.dark()` +
     `BirchTheme.tokenValues` (C1). Web: `observeDeviceTheme()` (matchMedia +
     change listener), neutral-modern default stylesheet (`--birch-*` fallbacks,
     `prefers-color-scheme` dark fallbacks, hover/active/focus-visible/disabled
     chrome) + `ThemeCssSync` (writes `--birch-<token>` on `:root`, drops stale
     vars) + `startBirchWeb(defaultStyles)` (C2-web + C3). Android:
     `rememberDeviceTheme()` from the configuration's night mode (C2). iOS:
     hidden `TraitObservingView` pushes `traitCollectionDidChange` into
     `LocalDeviceTheme` (C2). Raylib: `FLAG_VSYNC_HINT|FLAG_MSAA_4X_HINT|
     FLAG_WINDOW_HIGHDPI`, `LocalDeviceTheme` provided, `NodePainter` public
     paint SPI (C5), `Frame` public, and `RaylibDefaults` theme-aware fallbacks
     replacing the hardcoded `BUTTON_FALLBACK_*` palette. **C4 font:** OFL Noto
     Sans Regular + SemiBold (unhinted, ~431 KB each; license in
     `birch-raylib/fonts/LICENSE-OFL.txt`) are Base64-embedded by a Gradle
     `generateFonts` task into `BirchFontsData.kt` and loaded via
     `LoadFontFromMemory` (base size 64, bilinear filtering, weight ≥ SemiBold →
     SemiBold cut) with `GetFontDefault` fallback on any failure; unload tied to
     window teardown. Debug auto-click/mouse scaffolding removed.
   - **Phase D (done):** DevTools per-node counters (`propertyUpdates`,
     `insertions`, `removals`, `childMoves` — plain Ints incremented in
     `BirchNode`'s mutators and `NodeProp.set`, so renderer `onUpdated`
     overrides can't bypass them) aggregated by `BirchNode.devStats()`;
     global `BirchDevTools.applyPasses`/`changedObjects` via a per-composition
     snapshot apply observer (installed in `BirchComposition`, disposed with
     the root) — **plain fields, not snapshot state**, because writing snapshot
     state inside an apply observer feeds the write observer and loops apply
     passes forever. `FrameMonitor` ring buffer (fps, p50/p95) fed by web
     (batched rAF deltas), raylib (layout+draw slice), iOS (display-link
     deltas); Android documented N/A (hosted frames). `DevOverlay` composable
     polls at 4 Hz into its own stats state, runs on every host via
     `LocalBirchRoot`; added to the web and raylib examples. JVM tests cover
     counters + percentile math.
   - **Phase E (done):** new `birch-animation` module (depends only on
     birch-core + compose-runtime). `Animatable<T>` with cancellation-based
     interruption driven by each host's `MonotonicFrameClock`;
     `TweenSpec`/`SpringSpec` (closed-form analytical spring physics)/`SnapSpec`;
     `Easing` incl. a numeric cubic-bezier solver (`FastOutSlowIn`, `EaseOut`,
     arbitrary curves); local 1-D vector converters for `Float`/`Color`/`Dp`
     (compose-animation is off-limits — it hard-depends on compose-ui);
     `animateFloatAsState`/`animateColorAsState`/`animateDpAsState`;
     fade-only `Crossfade` and `AnimatedVisibility` built on `Box` stacking +
     `StyleSpec.opacity`. Opacity support added to the raylib renderer
     (subtree alpha multiplier) and the Android mirror (`graphicsLayer`
     alpha); web/iOS already honored it. Acceptance: `AnimationDemo.kt` in
     example-shared — web at `…#animation`, raylib with `--animation`.
   - **Phase F (done):** API-surface review — renderer modules expose only their
     entry points, SPIs and value types (`runLayout` internal, `BirchFonts`
     internal to the raylib module). Measured (not speculated) overhead check on
     JVM: `devStats()` aggregate walk over a 401-node tree ≈ 69 µs/call (4 Hz
     overlay polling ⇒ ~0.03 % of a frame budget); a full property write
     (equality-guarded snapshot write + `onUpdated` + counter) ≈ 3.8 µs —
     snapshot-write dominated, the counter itself is an Int increment. No
     optimizations were warranted. Docs refreshed: ARCHITECTURE §6 now points
     at ROADMAP-v1.1 and tracks only deferred items; THEMING gained the web
     CSS contract (§7) and device-theme sections (§8); native-setup gained
     test counts and the bundled-font licensing section (§8). PROJECT.md
     reflects A–E complete.
   - **Post-v1.1 wave (2026-11-16, in progress):** (1) all demo screens
     consolidated into one `samples` module (web js+wasmJs, raylib desktop
     entry in the shared `nativeMain` source set (custom hierarchy template:
     desktop-native vs iOS groups), iOS `BirchExampleApp` bridge, and the
     Android-consumable target); `example-android`/`example-ios` stay thin
     shells consuming it, old example-* modules deleted; the raylib
     `generateFonts` task was also fixed to overwrite (it corrupted
     `BirchFontsData.kt` via `appendText` on re-runs). (2) Alignment API
     renamed per decision 1c: `CrossAxisAlignment` → `Alignment`,
     `ContentAlignment` → `Alignment2D`, `Box(contentAlignment)` →
     `Box(alignment)`. (3) LayoutGallery demo containers now carry faint tint +
     1px borders so allocated space is visible; AnimationDemo gained a real
     animated-size box (width+height springs — layout-driven stopgap,
     replaced by `Modifier.scale` on 2026-11-17). (4) Scroll
     wave (2026-11-16): `ScrollableColumn` widget (vertical-only, decision 9)
     — web `overflow-y:auto`, Android `verticalScroll`, raylib
     scissor-clip + wheel + offset hit-testing; iOS renders full content with
     a TODO (UIScrollView deferred). Per-child `BoxScope.align(Alignment2D)`
     honored by all four overlay layouts. New `ScrollDemo` screen wired into
     `DemoSelection`. Full sweep green (all module compiles + jvmTest +
     raylib smoke).
   - Remaining: visual acceptance screenshots (web `#layout`/`#animation`
     vs raylib) — needs a browser on the host; preview plans
     (`docs/plans/previews.md`, GTK plan) are written but not started.
   - **Bug-fix pass (2026-11-17):** scroll wave defects found and fixed.
     (1) Web: `DomScrollNode` passed `"birch-scroll birch-column"` as ONE
     `classList.add` token — `InvalidCharacterError` killed the whole
     recomposer (blank app on the Scroll screen); now two vararg tokens;
     verified end-to-end by running the production JS bundle under jsdom
     (click "Scroll" → viewport + 30 rows + zero errors). (2) Raylib: the
     layout never gave growing children less than intrinsic size
     (`free` clamped ≥0 and added ON TOP of intrinsic), so the scroll
     viewport was always content-height and the wheel clamped to 0;
     `layoutLinear` grow now shares remaining space by weight (Compose
     semantics, can shrink), also accounting for SpacedBy gaps. Plus:
     inverted scroll offset (`+scrollY` → `-scrollY`) in drawNode and
     dispatchClick, wheel clamp uses the padded content-area height,
     dispatchScroll hit-tests with the accumulated scroll offset (mirrors
     dispatchClick), and leftover DEBUG printlns removed.
   - **Modifier.scale wave (2026-11-17):** `ScaleElement` +
     `Modifier.scale(scaleX, scaleY)` in birch-core (visual-only
     center-pivot transform; layout bounds unchanged; identity/non-positive
     inputs emit no element). Renderer mappings: web standalone CSS `scale`
     property (deliberately NOT `transform` — Box overlay placement owns
     `transform` for centering; cleared when the element leaves the
     modifier), Android `graphicsLayer`, raylib matrix push/scale/pop around
     the painted center with hit-testing rewritten to per-level point
     mapping (scale un-scaled around center, scroll undone as
     `y + scrollY`; the old yOffset plumbing is gone), iOS
     `CGAffineTransformMakeScale` on the peer view at insert and every sync.
     AnimationDemo's box is now a fixed 100x60 with an animated scale. The
     raylib cinterop def gained `rlgl.h` — the matrix functions
     (rlPushMatrix/rlScalef/…) are declared there, not in raylib.h. Note:
     `CGAffineTransformMakeIdentity` is a C inline and unbound in Kotlin/
     Native — `MakeScale(1,1)` is used as the reset. Verified: full sweep
     green, raylib smoke clean, jsdom E2E for the scroll screen AND a new
     scale-path E2E (at rest no `scale` style; tapping "grow" animates
     `style.scale` while `width` stays 100px). Known v1 limitation: raylib
     scroll scissor is screen-space, so a scaled scroll node clips unscaled.
   - `samples` source-set rename (2026-11-17): `raylibMain` → `nativeMain`
     via a custom KMP hierarchy template in `samples/build.gradle.kts`
     (defining one replaces the default, whose nativeMain would be shared by
     ALL native targets). Groups: `native` = raylib desktop targets
     (future GTK entry lives here too), `ios` = iOS targets; the common/web
     group structure mirrors the default so android/js/wasmJs keep their
     commonMain edges.
   - **Scroll + web overlay layout fixes (2026-11-20):** the Scroll demo's
     viewport stayed content-height because every ancestor sized to its
     intrinsic content: `DemoSelection` and the web root `Column` now
     `grow(1f)`, and the web `GrowElement` mapping writes
     `min-width`/`min-height: 0` (cleared when grow is removed) so a flex
     item can actually take its share. That unbounded viewport is why the
     raylib wheel/trackpad felt dead (max scroll 0) and why the demo button
     was pushed off-screen. The web Box is now a single-cell CSS grid
     (`minmax(0, 1fr)` tracks, per-child `justify-self`/`align-self`)
     instead of absolute insets: auto-sized Boxes keep their children's
     intrinsic size, so `Crossfade`/`AnimatedVisibility` no longer collapse
     to 0px and overlap the following button. The same change removes the
     CSS-order trap in `Modifier.scale` — a `transform:
     translate(-50%, -50%)` centering offset is composed after `scale`, so
     it was scaled too and drifted the box toward its top-left corner.
   - **IDE cinterop resolution fix (2026-11-17):** `raylib.*` symbols were
     unresolved in the IDE for shared native source sets (compilation worked
     per-target; only the IDE was blind). Fix:
     `kotlin.mpp.enableCInteropCommonization=true` in gradle.properties —
     the IDE only indexes commonized cinterops for shared source sets.
     Side effect: the cinterop's linkerOpts no longer propagate from the
     birch-raylib klib to the samples link step, so raylib discovery +
     linker flags moved to `build-logic/.../RaylibLocator.kt` (shared by
     both modules; `birch.raylib.root/.include/.lib` property overrides and
     `BIRCH_RAYLIB_ROOT` preserved) and samples' raylib executables link
     the static lib via `linkerOpts` themselves. Re-sync Gradle in the IDE
     after this change.

## Environment Notes

- Gradle requires `export JAVA_HOME=/home/linuxbrew/.linuxbrew/Cellar/openjdk@21/21.0.10/libexec`
  (mise JDK 27 breaks Kotlin compilation).
- Android SDK at `~/Android/Sdk` (recorded in `local.properties`).
- raylib: found automatically via Homebrew (`/home/linuxbrew/.linuxbrew`); override
  with `-Pbirch.raylib.root=...` or `-Pbirch.raylib.include=... -Pbirch.raylib.lib=...`.
  The linked binary carries an rpath, so no `LD_LIBRARY_PATH` is needed.
