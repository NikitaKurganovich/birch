# Birch v1.1 Roadmap — Implementation Plan

> Status: Phases A–F implemented and green (2026-11-16) — API audit, perf
> measurement and docs refresh done; only visual acceptance screenshots
> pending.
> Created 2026-11-09 · Decisions locked in design review (see §0).
> This plan supersedes the "v2 list" in docs/ARCHITECTURE.md §6.

## 0. Decision record

Locked during the design review (rejected alternatives recorded so we don't relitigate):

| # | Topic | Decision | Rejected alternative |
|---|-------|----------|----------------------|
| 1 | Arrangement API | **Migrate to `Arrangement.spacedBy(16.dp)`** replacing `Column/Row spacing: Dp` | Keeping `spacing` + separate enums (two ways to say the same thing) |
| 1b | Per-child `Modifier.align` | Deferred | Including now (UIKit constraints + raylib math per child) |
| 1c | Alignment naming (added 2026-11-16) | **`CrossAxisAlignment` renamed to `Alignment`, `ContentAlignment` renamed to `Alignment2D`; every container's parameter is `alignment`** (Box's is the 2-D type) | Keeping Compose's `contentAlignment` (inconsistent param naming across containers) |
| 8 | Sample consolidation (added 2026-11-16) | **One `samples` module** for all screens + web/desktop/iOS entry points; Android/iOS shells stay separate (different build systems) and consume it; the desktop-native entry lives in `samples/src/nativeMain` (2026-11-17: custom KMP hierarchy template splits native groups per platform family — desktop-native vs iOS — so the name is honest without sharing raylib deps with iOS) | Merging the APK/Xcode shells in (couples every sample build to the Android SDK) |
| 9 | Scrolling (added 2026-11-16) | **`ScrollableColumn` widget, vertical-only v1** — web `overflow-y`, Android `verticalScroll`, raylib clip+wheel; **iOS renders full content with a TODO** (UIScrollView deferred) | `Modifier.verticalScroll` (mixes layout semantics into a modifier); full 4-platform scroll now |
| 2 | Box | **Real overlay container now** (2D alignment, z-order = declaration order) | Flow-stack Box until v2 |
| 3 | Web defaults | **CSS chrome + theme colors as `--birch-*` vars**; dark chrome via `prefers-color-scheme` | Kotlin inline styles (cannot express `:hover`/`:focus`; fights user CSS specificity) |
| 4 | Visual direction | **Neutral modern** (system fonts, subtle grays, one accent) | Material clone (ripple needs JS on web, Roboto licensing) |
| 5 | Raylib font | **Bundle an OFL-licensed TTF** (Regular + SemiBold), load from memory, fall back to `GetFontDefault` | fontconfig probe (fragile across distros); bitmap font (the "obviously raylib" tell) |
| 6 | Perf tooling | **Common counters + overlay rendered by Birch itself** | `expect/actual` bridges to Perfetto/Instruments (data is already common; those tools are better used directly) |
| 7 | Counter granularity | **Per-node counters always on** (plain `Int` fields, no heap objects) | Opt-in global-only; per-node-allocated stat objects |
| 8 | Override depth | **Web: documented CSS contract. Raylib: Kotlin-side paint SPI** (C function-pointer callbacks possible later via existing cinterop) | Kotlin→C ABI export now (experimental tooling); untyped `platformExtras: Map<String,String>` on `StyleSpec` |
| 9 | Animations | **birch-animation module: primitives + `animate*AsState` + `Crossfade` + `AnimatedVisibility` (fade-only v1)** | Reusing compose-animation (hard-depends on compose-ui) |
| 10 | Device theme | **Hosts observe & report; apps decide; opt-in auto preset** | Silent auto-switch everywhere (no OS signal on desktop) |
| 11 | Node state | **Snapshot-state backing in core**, renderers drop overrides | Keeping per-renderer `override var` boilerplate |
| 12 | Previews | **docs/plans/previews.md; Phase 0 = headless JVM renderer** | Plugin-only plan (no test/CI foundation) |

> **Deviation (2026-11-10, implemented Phase B):** `CrossAxisAlignment` ships with an
> added `Fill` case, and `Row`/`Column` default `alignment = Fill` (preserves v1's
> stretch behavior; the plan's `Start` default would have silently changed every
> existing layout). `Arrangement.SpacedBy` additionally carries an optional
> `alignment: CrossAxisAlignment?` override (mid-course user addition, wired through
> all four renderers; `null` = the container's alignment wins).

## 1. Phase A — Core node state unification (+ review quick wins)

**Why first:** phases B (new node properties) and D (per-node counters) both touch the
node contracts. Unify the state model once so the same nodes aren't rewritten twice.

### A1. Snapshot-backed node properties in core
`birch-core` widget contracts become snapshot-backed; `onUpdated()` still fires so
peer-sync renderers (web/raylib/iOS) are unchanged:

```kotlin
public abstract class BirchColumnNode : BirchContainerNode() {
    private var arrangementState = mutableStateOf(Arrangement.Start)
    public open var arrangement: Arrangement
        get() = arrangementState.value
        set(value) { arrangementState.value = value; onUpdated() }
    // same pattern for every public var
}
```

Consequences:
- `birch-android/src/.../AndroidNodes.kt` (all snapshot overrides, ~120 lines) is **deleted**;
  the mirror renderer reads properties directly — snapshot reads inside composition
  subscribe automatically.
- raylib/iOS renderers unchanged (they already sync via hooks, never read snapshot state).
- Snapshot writes per property set are thread-local and cheap; measured in Phase F.

### A2. Review quick wins (found during the standing review, verified before fixing)
- `birch-web/src/commonMain/.../Dom.kt` — facade is dead since the unified renderer
  (verify zero references, then delete).
- `BirchApplier` is `open` only for tests — restructure tests to use the public API;
  close the class if possible.
- `BirchView.kt`: drop the public `birchState` helper (leaks androidx into Birch's API).
- `startGlobalSnapshotNotifications` registers a global observer per composition —
  multiple compositions leak observers. Guard with a registry (one observer, N scopes).
- raylib `runLayout` public → internal; audit every `public` in renderer modules
  against the "renderer SPI" list in ARCHITECTURE.md.

**Acceptance:** core tests green; Android mirror compiles without node subclasses;
`./gradlew :birch-core:jvmTest` and all renderer compiles green; grep audit shows no
`override var` of node contracts outside core.

## 2. Phase B — Layout: Arrangement, Alignment, overlay Box

### B1. Types (`birch-core/ui/Layout.kt`)

```kotlin
/** Main-axis placement of children. `SpacedBy` carries the gap. */
public sealed interface Arrangement {
    public data class SpacedBy(val space: Dp) : Arrangement
    public data object Start : Arrangement        // axis-relative
    public data object End : Arrangement
    public data object Center : Arrangement
    public data object SpaceBetween : Arrangement // these three ignore nothing:
    public data object SpaceAround : Arrangement  // they fully own free space
    public data object SpaceEvenly : Arrangement

    public companion object {
        public fun spacedBy(space: Dp): Arrangement = SpacedBy(space)
    }
}

/** Cross-axis alignment for Row (vertical) and Column (horizontal). */
public enum class CrossAxisAlignment { Start, Center, End }

/** 2D anchor for Box children. */
public enum class ContentAlignment {
    TopStart, TopCenter, TopEnd,
    CenterStart, Center, CenterEnd,
    BottomStart, BottomCenter, BottomEnd,
}
```

### B2. Widget/node contract changes (breaking — migrated in the same change)

```kotlin
Column(arrangement = Arrangement.spacedBy(16.dp), alignment = CrossAxisAlignment.Start, ...)
Row(arrangement = Arrangement.spacedBy(8.dp),    alignment = CrossAxisAlignment.Center, ...)
Box(contentAlignment = ContentAlignment.Center, ...)   // overlay semantics
```

- `spacing: Dp` is **removed** from `BirchColumnNode`/`BirchRowNode`; replaced by
  `arrangement: Arrangement` (+ `alignment` per above, `contentAlignment` for Box).
- Box children stop stretching (v1 Box = column); each child is measured at its own
  size and anchored per `contentAlignment`. z-order = declaration order (later on top).
- Per-child `Modifier.align(...)` is deferred (decision 1b) — design keeps a path:
  an `AlignElement` modifier element read by container layout.
- Migration: examples (`CounterApp`), docs, renderers updated in the same PR set.

### B3. Per-renderer impact matrix

| Renderer | Arrangement | CrossAxisAlignment | Overlay Box |
|----------|-------------|--------------------|-------------|
| Web (DOM) | `justify-content` (1:1 for all six modes); `gap` from `SpacedBy.space` | `align-items` (1:1) | container `position: relative` + children `position: absolute` + inset math per anchor |
| Android mirror | `Arrangement.*` (1:1) + `spacedBy` | `Alignment.*` (1:1) | `foundation.layout.Box(contentAlignment)` (1:1) |
| raylib | arithmetic in `layoutLinear` (free-space distribution per mode) | per-child cross-axis offset | children not stretched; anchor math; draw order unchanged |
| UIKit | `SpacedBy` → `stack.spacing`; `SpaceBetween` ≈ `.equalSpacing`; `SpaceAround/Evenly` ≈ `.equalSpacing` (documented approximation); `Start/End/Center` = no-op on unstretched stacks | `UIStackView.alignment` (`.leading/.center/.trailing/.fill`) | plain `UIView` container + per-child `NSLayoutConstraint`s (edges/center per anchor; `GrowElement` in Box pins both edges of that axis) |

**Known UIKit gaps (documented, not hidden):** `SpaceAround`/`SpaceEvenly` degrade to
`equalSpacing`; content centering along the main axis on an *unstretched* stack is a
no-op. Fixing exactly would mean replacing `UIStackView` with manual autolayout —
explicitly out of scope; revisit only if the approximation bites real apps.

**Acceptance:** a shared layout test composable (in `example-shared`) exercising all
modes × alignment × Box anchors runs on web, Android and raylib; screenshots compared
manually; UIKit checked in the simulator (macOS task).

## 3. Phase C — Theming & platform defaults

### C1. Device theme plumbing (core)
```kotlin
// birch-core/style/DeviceTheme.kt
public enum class DeviceTheme { Light, Dark }
public val LocalDeviceTheme: ProvidableCompositionLocal<DeviceTheme> =
    staticCompositionLocalOf { DeviceTheme.Light }

@Composable public fun rememberPresetTheme(): BirchTheme =
    when (LocalDeviceTheme.current) { Light -> BirchPresetThemes.light(); Dark -> BirchPresetThemes.dark() }
```
`BirchPresetThemes.dark()` is new (light exists today). Both stay tiny/semantic
(accent, surface, onSurface, radius) per the "not a Material scheme" principle.

### C2. Host observers (each host module owns its platform API)
| Host | Source | API |
|------|--------|-----|
| birch-web | `matchMedia('(prefers-color-scheme: dark)')` + change listener (js + wasmJs) | `startBirchWeb(reportDeviceTheme = false, ...)` wraps content in `LocalDeviceTheme` |
| birch-android | `LocalConfiguration.uiMode` / `UI_MODE_NIGHT_MASK` | `rememberDeviceTheme()` composable in birch-android |
| birch-ios | `traitCollection.userInterfaceStyle` + `traitCollectionDidChange` push | `BirchKit.start(reportDeviceTheme = false, ...)` |
| birch-raylib | none (GLFW has no system theme API; gsettings probe = fragile) | `BirchRaylib.runWindow(deviceTheme = DeviceTheme.Light)` manual param |

Auto-applying `rememberPresetTheme()` stays the **app's** decision; hosts only report.

### C3. Web CSS contract (birch-web)
- `startBirchWeb(defaultStyles: Boolean = true)` — injects the default stylesheet;
  pass `false` for fully custom CSS.
- Stable classes (already exist) are now a **documented contract**:
  `birch-root, birch-column, birch-row, birch-box, birch-text, birch-button, birch-spacer`
  + state hooks (`:hover`, `:focus-visible`, `:active`, `:disabled`).
- Theme sync: the renderer keeps `<style id="birch-theme">` updated from the active
  theme using `Snapshot.observe` (renderer-side dependency tracking — works outside
  composition), writing `--birch-<token-name>` variables. Default CSS references
  `var(--birch-surface, #ffffff)`-style fallbacks so a theme-less app still looks
  intentional, and `@media (prefers-color-scheme: dark)` overrides the *fallbacks*
  only (inline vars from a provided theme always win).
- Default stylesheet content (neutral modern): system-ui font stack; surface/on-surface
  text colors; button = accent pill (8px radius, padding 8×16, hover brightness,
  focus-visible 2px ring, disabled 0.5 opacity); text sizes from `TextStyle` mapping
  (already implemented); no shadows beyond a hairline border on surfaces.

### C4. Raylib defaults (birch-raylib)
- `SetConfigFlags(FLAG_VSYNC_HINT or FLAG_MSAA_4X_HINT or FLAG_WINDOW_HIGHDPI)` before `InitWindow`.
- **Bundled font:** Noto Sans (or Inter) Regular + SemiBold TTFs in resources
  (~0.3–1 MB total, OFL license file included), loaded via `LoadFontFromMemory`
  at a generous base size with linear filtering; `FontWeight < 600 → Regular`,
  `>= 600 → SemiBold`. Falls back to `GetFontDefault` if loading fails.
- Colors/rounding painted from the resolved `StyleSpec`; the *empty* fallbacks come
  from a `RaylibDefaults` object mirroring `BirchPresetThemes` values (a unit test
  asserts the two stay in sync). Window background = theme surface.
- Text rendering polish: `DrawTextPro` with proper baseline, letter spacing 0,
  `MeasureTextEx` reused by the layout pass (already true).

### C5. Kotlin paint SPI (raylib; C callbacks later)
```kotlin
public fun interface NodePainter {
    /** Return true if the node was fully drawn (skips the default painter). */
    public fun draw(node: BirchNode, bounds: Frame, spec: StyleSpec): Boolean
}
// BirchRaylib.runWindow(title, width, height, nodePainter: NodePainter? = null, ...)
```
- `Frame` here is birch-raylib's existing internal rect (`x, y, width, height: Float`) —
  the SPI is defined in the birch-raylib module, so it stays internal to that renderer.
  If DevTools/previews later need shared geometry, promote it to a common `Rect` in
  birch-core as part of that work (tracked there, not speculatively).
- Lets Kotlin hosts skin individual node kinds (custom charts, video surfaces…).
- C-level skins later: a C function pointer can implement `NodePainter` through the
  existing cinterop (Kotlin consuming C is supported; Kotlin→C ABI export is
  experimental and explicitly deferred — decision 8).

**Acceptance:** theme-less web page looks intentional in light **and** dark
(prefers-color-scheme); raylib window with vsync/MSAA/high-DPI, real font, themed
colors; toggling `LocalDeviceTheme` in the example swaps presets on all hosts.

## 4. Phase D — DevTools (per-node counters always on)

### D1. Data (birch-core, `birch.core.devtools`)
- **Per node** (always on, plain `Int` fields on `BirchNode` — no heap allocation):
  `propertyUpdates`, `insertions`, `removals`, `childMoves`.
- **Global** (`BirchDevTools` object, snapshot-state backed so the overlay recomposes):
  - recomposition *apply passes* + changed-object count via
    `Snapshot.registerApplyObserver` (registered once per composition, tied to A2's
    registry fix),
  - frame stats from hosts: `FrameMonitor.recordFrame(durationNanos)` — web (RAF
    delta), raylib (time around layout+draw), iOS (CADisplayLink duration);
    Android mirror has no frame clock of its own — document as "N/A (hosted frames)",
  - derived: fps, p50/p95 frame ms over a sliding window.
- Semantics note (honest naming): per-node counters are **property-write counters**,
  not Compose's scoped-recomposition counts. Documented as such.

### D2. Overlay (common, renders on every platform)
```kotlin
// birch-core/devtools/DevOverlay.kt
@Composable public fun DevOverlay(visible: Boolean = true, modifier: Modifier = Modifier)
```
- Small translucent panel: FPS, frame ms (p50/p95), apply passes/s, property updates/s,
  node count. Drawn with Birch widgets (Box overlay from Phase B!) → zero per-renderer work.
- Apps opt in by adding `<DevOverlay/>` (or hosts: `startBirchWeb(devOverlay = false, ...)`).
- **Observer effect admitted:** the overlay's own recompositions appear in the counts.

**Acceptance:** CounterApp + DevOverlay on web/raylib/iOS shows sane FPS and counts;
deliberate recomposition storm (slider) moves the numbers as expected.

## 5. Phase E — Animation (`birch-animation`, new module)

Depends only on `birch-core` + compose-runtime; runs on every host's frame clock.

### E1. Primitives
- `Animatable<T>(initialValue, typeConverter)` with `suspend fun animateTo(target, spec)`
  — cancellation-based interruption (Compose semantics), driven by
  `MonotonicFrameClock.withFrameNanos` (all hosts already provide it).
- Converters for `Float`, `Color`, `Dp` (1-dim vector math implemented locally —
  compose-animation's vector classes are off-limits).
- `Easing`: `Linear`, `FastOutSlowIn`, `EaseOut`, cubic-bezier constructor;
  `TweenSpec(duration, delay, easing)`, `SpringSpec(dampingRatio, stiffness,
  visibilityThreshold)`, `SnapSpec`.

### E2. State-based API
```kotlin
@Composable public fun animateFloatAsState(targetValue: Float, spec: AnimationSpec<Float> = spring()): State<Float>
@Composable public fun animateColorAsState(...): State<Color>
@Composable public fun animateDpAsState(...): State<Dp>
```

### E3. Containers
- `Crossfade(targetState) { state -> ... }` — **works on every renderer today** via
  `StyleSpec.opacity` (all four support it). Composes old+new during the cross with
  animated alphas.
- `AnimatedVisibility(visible, enter = fadeIn(), exit = fadeOut())` — **fade-only v1**:
  exit keeps the content composed while animating alpha, then removes it. No renderer
  changes needed. Slide/expand deferred until `Modifier.offset`/size-animation exists
  (tracked as follow-up; offset would be `transform: translate` on web, position math
  on raylib, constraint constants on UIKit, `offset` on Android).

**Acceptance:** demo screen in `example-shared` (animated counter, crossfading panel,
visibility toggle) runs identically on web, raylib, Android; interruption (mid-flight
target change) is smooth on all hosts.

## 6. Phase F — Review & API surface pass (gate for release)

- Re-run the public-API audit across all modules against the surface list in
  ARCHITECTURE.md; anything not on it becomes `internal`.
- Immutability sweep: value types (`StyleSpec`, `Modifier.Element`s, `Theme`) are
  immutable — already true; keep it true in review. **Fact-check note:** there are no
  common geometry value types in core yet (`Frame` is raylib-internal, `SizeElement`
  is the only size type) — if geometry types are added, they must be immutable.
  **Deliberately NOT made immutable:** the node tree (it *is* the
  composition→renderer mutation interface; forcing immutability there fights the
  architecture).
- Performance check: snapshot-write overhead measurement (Phase A) and per-node
  counter cost; adjust only if measured, not speculated.
- Docs refresh: ARCHITECTURE (§6 v2 list now points at this roadmap), THEMING
  (CSS contract, device theme), native-setup (font licensing, new module).

### Post-v1.1 follow-ups (added 2026-11-16)

- ~~`Modifier.scale`/transform~~ DONE (2026-11-17): `ScaleElement` +
  `Modifier.scale(scaleX, scaleY)` — visual-only center-pivot scaling,
  layout bounds unchanged, so a scaled node can overlap siblings.
  Renderers: web standalone CSS `scale` property (composes with the Box
  overlay `transform`, cleared when the modifier disappears), Android
  `graphicsLayer`, raylib `rlPushMatrix/rlScalef` matrix around the painted
  center (subtree scales; scroll scissor stays screen-space, noted v1
  limitation) with hit-testing rewritten to laid-space point mapping (scale
  unmapped per level, scroll undone as `y + scrollY` — no more yOffset
  plumbing), iOS `CGAffineTransformMakeScale` applied at insert + every sync
  (`MakeIdentity` is C-inline/unbound, so `MakeScale(1,1)` is the reset).
  AnimationDemo now animates `Modifier.scale` on a fixed 100x60 box.
  raylib cinterop gained `rlgl.h` (matrix functions live there, not
  raylib.h). Verified: full sweep green, raylib smoke clean, jsdom E2E
  (scroll + new scale path: at rest no `scale` style; tapping grow animates
  `style.scale` while `width` stays 100px).
- Horizontal / bidirectional scroll: `ScrollableRow` or an axis parameter on
  `ScrollableColumn` (decision 9 scoped v1 to vertical-only).
- Visual acceptance screenshots: web `#layout` / `#animation` / scroll demo
  vs raylib (needs a browser/display on the host; scroll behavior is
  code-compile-verified only so far).
- Preview plans (`docs/plans/previews.md`, `docs/plans/gtk-renderer.md`):
  written, not started.

## 7. Sequencing & rough effort

| Phase | Depends on | Rough effort | Notes |
|-------|-----------|--------------|-------|
| A. Node state unification | — | 2–4 d | includes review quick wins |
| B. Layout (arrangement/alignment/Box) | A | 4–6 d | UIKit approximation table is the long pole |
| C. Theming & defaults | A (presets need nothing from B) | 4–6 d | can run parallel to B except Box-anchor CSS |
| D. DevTools | A (+ B for the overlay Box) | 2–3 d | |
| E. Animation | A (independent of B/C/D) | 4–6 d | AnimatedVisibility fade-only |
| F. Review & docs | all | 2–3 d | release gate |

(“d” = focused person-days; single-dev estimates, assume web+raylib+Android verified
locally, iOS on a macOS box.)

## 8. Risks

| Risk | Mitigation |
|------|-----------|
| UIKit arrangement/alignment approximations disappoint | documented approximation table; exact autolayout fallback only if real apps hit it |
| Per-node always-on counters subtly change hot-path perf | plain `Int` fields; Phase F measurement gate |
| `spacedBy` migration breaks out-of-tree users | same-PR migration of examples/docs + semver note (0.x) |
| Spring/interruption semantics subtly wrong in birch-animation | port Compose's interruption model (cancel + resume from current value); golden-value tests on JVM |
| Overlay measures itself | label it in the overlay UI; counters remain exact |
| Bundled font bloats raylib binary | 2 static TTFs ≈ ≤1 MB total; acceptable for desktop; property to opt out later |

## 9. Related docs
- Preview tooling plan: docs/plans/previews.md (Phase 0 JVM headless renderer is the
  foundation for Phase F screenshot tests as well).
- GTK desktop renderer plan: docs/plans/gtk-renderer.md (parallel track after Phase B;
  consumes this roadmap's Arrangement/Box model and the shared layout extraction §3).
