# Birch Preview Tooling — Plan

> Status: PLANNED · Created 2026-11-09 · Feeds Phase A (renderer prerequisites) and
> Phase F (screenshot tests) of docs/plans/ROADMAP-v1.1.md.

## 0. The honest starting point

**What Compose has and why it doesn't transfer.** `@Preview` in Android Studio is not
reusable machinery: it is (a) bytecode-transformation of `@Preview`-annotated functions
by the Compose compiler plugin, (b) a renderer running inside the IDE task pool with
inflated `View`s or Android Compose, and (c) IntelliJ-Platform UI code that is closed
API surface. None of the three components is importable into Birch. Any plan that
begins "reuse Compose's preview infrastructure" is fiction — this plan explicitly
doesn't.

**What Birch DOES have that makes previews cheaper than for Compose:**

| Birch fact | Why it helps previews |
|---|---|
| `birch-core` is pure Kotlin (JVM included), only `androidx.compose.runtime` | A preview renderer can run in **plain JVM** — no Android SDK, no emulator, no device |
| Nodes are an in-memory tree (`BirchApplier` mutates, renderers walk) | A renderer is just another `WidgetFactory` + tree walker — exactly what birch-raylib already is (~1 file per renderer) |
| Style is typed tokens (`StyleSpec`: paint, border, radius, textStyle) and renderer-independent | Drawing is mechanical: rects, rounded rects, lines, glyphs |
| All layout today is flex-lite arithmetic (birch-raylib's `layoutLinear` / bounds fill) | The hardest part of any first-renderer (layout) is already written once and can be ported |
| Theming is plain data | Preview parameterization (light/dark, font scale) is trivial |

**Why not skip the renderer and use the web target for previews?** Running
`jsBrowserDevelopmentRun` + Playwright screenshots *works* for visual diffs (keep it as
an option in Phase 1), but previews inside an IDE need synchronous, in-process rendering
— a browser round-trip is seconds, not milliseconds. The JVM renderer is the dependency
for both the IDE plugin and CI screenshot tests; it comes first for two reasons, not one.

## 1. Phase 0 — Headless JVM renderer (`birch-preview` module)

The foundational piece. One new module, JVM-only:

```
birch-preview/src/main/kotlin/birch/preview/
  SceneRenderer.kt   // BirchNode tree -> SceneNode tree (bounds computed here)
  Java2DScene.kt     // walk SceneNode tree, draw via java.awt.Graphics2D
  HeadlessWidgetFactory.kt
  PreviewRenderer.kt // public entry
```

- **Layout:** port the flex-lite layout from birch-raylib into the renderer package —
  `measureTree` + `arrangeTree` producing per-node `bounds: Rect`. Raylib keeps its
  copy for now; a common-native extraction is considered *after* Phase 0 proves the
  ported version (avoid coupling this plan's risk to a refactor).
- **Drawing:** `Graphics2D` with anti-aliasing — solid/gradient paints (Phase 0:
  solid + vertical gradient), rounded rects, borders, text with font mapping from
  `TextStyle` (system fonts; AWT handles fallback).
- **Texture-like features degrade honestly:** `Paint.Glass` renders as translucent
  fill with a note in the corner (`data object Glass` is the v2 iOS effect; previews
  need *fidelity flags*, not lies — see §2).
- **Entry point:**
  ```kotlin
  fun PreviewRenderer.render(
      content: @Composable () -> Unit,
      width: Int, height: Int,
      theme: BirchTheme? = null,          // optional theme substitution
  ): BufferedImage
  ```
  (Kotlin, not Java — the snippet above is the shape.) Internally:
  `BirchComposition(HeadlessWidgetFactory, mainDispatcher = direct,
  frameClock = singleTickClock, content)`, apply, walk tree, draw, return image.
- **Determinism by construction:** fixed image size, fixed fonts (bundle/lock the
  defaults), no `Date.now()` in content — golden-image tests become stable.

**Acceptance:** renders `CounterApp` identically (±1px) on two machines; unit test in
`birch-preview` renders a mini-UI and asserts pixels non-blank; runs with
`JAVA_HOME` JDK 21 in CI (no Android SDK).

## 2. Fidelity contract (disagree-with-myself insurance)

A preview is an approximation. Component preview tools that hide this teach users to
mistrust it. Concretely:

- `PreviewFlags` enum: `PLATFORM_EXACT` (web/raylib/iOS renderer overrides replace JVM
  drawing when present — off by default), `GLASS_APPROX`, `FONT_SUBSTITUTE`.
- The rendered image carries a footer strip (opt-out) stating: renderer = birch-jvm,
  flags in effect. Cheap, ugly, honest.

## 3. Phase 1 — Static previews: `@BirchPreview` + Gradle PNG task

- `birch-preview` ships:
  ```kotlin
  @Retention(AnnotationRetention.BINARY)
  @Target(AnnotationTarget.FUNCTION)
  annotation class BirchPreview(val width: Int = 320, val height: Int = 240,
      val dark: Boolean = false)
  ```
  Applied to `@Composable fun ...()` taking no args (params unsupported in Phase 1 —
  wrap in a lambda that supplies them). Annotation is *metadata only*: KSP-less
  discovery via ClassGraph/kotlin-metadata scan of compiled classes keeps the
  implementation simple; a compiler-plugin route is Phase 2 territory if scan is slow.
- Gradle task `renderPreviews` (registered by a `birch.preview` convention plugin):
  scan classpath of `example-shared` (or any KMP module's JVM jar) → for each
  `@BirchPreview` function → instantiate via no-arg reflection call →
  `PreviewRenderer.render` → write `build/previews/<name>.png`.
- Useful immediately even without any IDE: PR-diffable PNGs = visual regression tests
  (`pixelmatch`-style diff in the Gradle task, fails build on delta > threshold).

**Acceptance:** `./gradlew renderPreviews` on `example-shared` produces N PNGs;
intentional style change shows up in the diff task as failure with difference image
written next to the goldens.

## 4. Phase 2 — IntelliJ/Android Studio plugin (the real "previews")

Realistic scope, assuming full-time focus — this is **weeks**, so plan it as:

1. **Skeleton (3–5 d):** `intellij-plugin` Gradle module, plugin.xml, tool window,
   extension point `birchPreviewProvider`.
2. **Render pipeline (1–2 wk):** render previews from within the IDE process —
   invoke the project's `renderPreviews` task via Tooling API **as a fallback** and
   an in-process classpath render as fast-path; cache images keyed on
   (function FQN, source file mtime); file-watcher for incremental re-render.
3. **Editor integration (1–2 wk):** gutter icon next to the `@BirchPreview` function;
   clicking it opens the tool window (or a floating editor like Compose's), with
   "Light/Dark/Refresh/Resize" actions.
4. **Distribution:** JetBrains Marketplace listing ("Birch Previews"), works in
   IntelliJ IDEA and Android Studio (IntelliJ-Platform 2024+ baseline).

**Explicitly NOT in the plugin:** interactive preview (hot click-through) — that
requires a live renderer where the panel owns a running composition and routes input;
possible with the JVM renderer as the base, but it is a separate roadmap item after
static previews prove the pipeline.

## 5. Risks / counterarguments logged

| Risk | Mitigation |
|---|---|
| JVM-rendered previews drift from real renderers (web/raylib/iOS) | fidelity flags + footer (§2); pixel tests per flagship renderer stay in Phase 1's Playwright option |
| Reflection-scan of `@BirchPreview` is slow on big modules | Phase 1 caches scans; Phase 2 switches to compiler-plugin or KSP if profiling demands |
| Plugin effort balloons | hard MVP cut-off at §4.3; Marketplace release ships before polish |
| Composable functions with parameters | Phase 1 supports lambdas-wrapping only; parameter support rides on Phase 2's compiler plugin if needed |
| AWT font metrics differ from every real renderer | fonts locked in the renderer; golden tests catch drift |

## 6. Dependency on ROADMAP-v1.1

- Phase A (snapshot-backed nodes) must land first — JVM renderer walks the same tree
  contracts everybody else does.
- Phase F adopts Phase 1's diff task as the release screenshot gate.
