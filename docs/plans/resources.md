# Native-First Resource System Plan (`birch-resources`)

> **Status: Foundation implemented in `PR #51`** (Phases R0–R6 baseline shipped with remaining follow-ups tracked below: `PlatformHandle` / `@Immutable` hardening, `FontSource` loading in all five renderers, `DeviceLocale` host observation, the pure-KMP resource runtime with Android `androidx.startup` context fallback, pinned CLDR 49 generation + reproducibility checks, BCP-47 matching, placeholder formatting, the Stage 1 Gradle plugin with Android + JVM backends, the `:birch-resources` Compose integration, the Stage 2 Web native export — CSS color contract, static assets, hybrid locale chunks + `preloadLocale()`, and the ESM/TS facade — the Stage 2 Apple native export — `.lproj` strings/stringsdict, `Assets.xcassets`, macOS-host `actool` compilation, the pure-Kotlin bundle locator + CoreText font registry, and the generated `BirchRes.swift` facade — and the Stage 2 Desktop native export — GTK GResource/CSS + Fontconfig, Windows/external-directory packaging, embedded C/object assets, SVG rasterization, and typed C facades).
> **Priority: P3.5 — After Core Interactive Widgets & CI Previews** | **Complexity: High** | **Late-Change Risk: Medium (SPI in `birch-core`) / Low (opt-in modules)** — see [Roadmap Prioritization](roadmap.md#plan-prioritization).

`birch-resources` is Birch's planned multiplatform resource system. It combines **Compose Multiplatform Resources' modern Gradle build & KGP 2.0 multi-module transport architecture** with **`moko-resources`-style native platform exports and generated native-language facades** across every target Birch supports — including `linuxX64` and `mingwX64`.

The central design rule is simple: **resources belong to the platform, not inside an opaque framework-private archive.** A shared Birch screen and its host native code (Android XML / Jetpack Compose, SwiftUI / UIKit / AppKit, Angular / TypeScript / CSS, or C / Rust / GTK4) consume the exact same compiled platform assets (`R.*`, `.bundle` + `Assets.car`, CSS variables + static URLs + ESM/TS, `GResource` + C headers, and `.rodata` binary blobs) with **zero Compose UI or Skiko dependency**.

---

## Why Neither Compose Resources Nor `moko-resources` Fits Birch Directly

| Capability / Constraint | Compose Resources (`components-resources`) | `moko-resources` (`0.27.x`) | **`birch-resources` (Planned)** |
|---|---|---|---|
| **Native host access** (Android `R.*`, Apple `.bundle`/`Assets.car`, CSS/ESM, GTK4 `GResource`) | No — packs resources into private `.cvr` / `composeResources/` blobs | Partial — Android `R.*` & Apple `.bundle`, no Swift/TS/C facades or CSS vars | **Yes — first-class native bundles + generated typed Swift/TS/C facades** |
| **Linux & Windows Native (`linuxX64`, `mingwX64`)** | Not supported | Not supported (throws in Gradle plugin) | **First-class (`birch-gtk` & Desktop Native)** |
| **Zero Compose UI / Skiko bloat** | No — depends on `compose.foundation` & Skiko; `stringResource()` crashes outside Compose UI (`LocalDensity` missing) | Core is Skiko-free, `resources-compose` pulls Skiko | **Zero Compose UI / Skiko in core & runtime** |
| **Heavy / invasive transitives** | Compose UI + Skiko (~2–4 MB Web) | `icu4j`, Apache `batik`, **5 npm/webpack pkgs** on Web, `bundleSearcher` cinterop (`#900`) | **Pure-Kotlin CLDR plurals, plain static CSS/JSON on Web, pure-Kotlin Apple bundle anchor** |
| **Multi-module KMP transport** | Clean (KGP 2.0 `KotlinTargetResourcesPublication`) | Fragile manual `.klib` zip/unzip repacking (`PackAppleResourcesToKLibAction`) | **KGP 2.0 `KotlinTargetResourcesPublication` + AGP native `res/` merging** |
| **Cross-compilation on Linux/Windows CI** | Clean | Historically broke on Apple (`#848`/`#863` fixed on `develop`) | **Clean — platform compilers (`actool`, `glib-compile-resources`) run only at final link** |
| **Maintenance ownership** | JetBrains (coupled to Compose UI/Skiko) | Single primary maintainer (`76%` of recent commits), mobile-only scope | **Birch-owned, strictly scoped, Configuration Cache native** |

---

## Module Architecture & Boundary with `:birch-core`

Keeping `:birch-core` minimal and resource-library-agnostic ensures that apps remain free to use raw strings/URLs, external libraries (including Compose Resources via `:birch-compose` or `moko-resources`), or `:birch-resources` interchangeably.

```mermaid
flowchart TD
    Gradle["birch-resources-gradle-plugin (JVM plugin artifact)<br/>Build-time plugin (dev.babananick.birch.resources)<br/>• Parses src/&lt;ss&gt;/birchResources/<br/>• Emits Kotlin Res + native bundles + Swift/TS/C facades"]
    Core[":birch-core (Compose Runtime only)<br/>• ImageSource / FontSource<br/>• DeviceLocale / LocalDeviceLocale<br/>• No dependency on resources"]
    ResCore[":birch-resources-core (Pure KMP — ZERO Compose!)<br/>• Resource descriptors<br/>• Pure-Kotlin CLDR & BCP-47<br/>• Native platform handles"]
    Res[":birch-resources (Birch Compose integration)<br/>Open-target @Composable bindings (ZERO Compose UI / Skiko)<br/>• stringResource(), colorResource(), imageResource(), fontResource()<br/>• LocalResourceEnvironment (locale + dark mode + density)"]

    Gradle -->|"generates code & native artifacts"| ResCore
    Core --> Res
    ResCore --> Res
```

### 1. Minimal Neutral SPI in `:birch-core` (Partially Shipped)

`:birch-core` keeps resource contracts resource-library-agnostic so apps remain free to use raw strings/URLs, external libraries (including Compose Resources via `:birch-compose` or `moko-resources`), or `:birch-resources` interchangeably:

- **`dev.babananick.birch.core.image.ImageSource`** *(shipped in `PR #37`, `birch-core/src/commonMain/kotlin/dev/babananick/birch/core/image/ImageSource.kt`)*:
  `PR #37` shipped `LocalFile(path)`, `Bytes(bytes)`, and `Remote(url, headers)` with native rendering across all five backends. Phase R0 extends `ImageSource` cleanly with `@Immutable` + cached/keyed `Bytes` equality (tracked in [Core Hardening Wave 2](roadmap.md#core-hardening-and-base-contracts-wave-2)) and adds a `PlatformHandle(val handle: Any)` variant so Android `@DrawableRes Int`, Apple `UIImage`/`NSImage`, or GTK4 `GdkTexture`/`GResource` URI plug directly into `Image(source = ...)` from `:birch-resources` or `moko-resources`.
- **`FontSource`** *(queued for Phase R0 in `dev.babananick.birch.core.ui`)*:
  Extends [`TextStyle`](../core/units-and-typography.md) cleanly while keeping the existing `FontFamily` enum (`Default`, `Serif`, `Monospace`) backward-compatible:
  ```kotlin
  @Immutable
  public sealed interface FontSource {
      @Immutable public data class System(val family: FontFamily = FontFamily.Default) : FontSource
      @Immutable public data class Named(val familyName: String) : FontSource
      @Immutable public data class Bytes(val data: ByteArray, val familyHint: String? = null) : FontSource
      @Immutable public data class FilePath(val path: String) : FontSource
      @Immutable public data class PlatformHandle(val handle: Any) : FontSource
  }
  ```
- **`DeviceLocale` & `LocalDeviceLocale`** *(queued for Phase R0 in `dev.babananick.birch.core.style`, mirroring [`DeviceTheme`](../../birch-core/src/commonMain/kotlin/dev/babananick/birch/core/style/DeviceTheme.kt))*:
  - `DeviceLocale(val preferredTags: List<String>)` (BCP-47 tags in OS priority order, e.g. `listOf("fr-CA", "en-US")`).
  - Hosts observe OS locale changes (`LocaleList` / `Configuration` on Android, `NSLocale.preferredLanguages` + `NSCurrentLocaleDidChangeNotification` on Apple, `navigator.languages` + `languagechange` event on Web, GLib/LC_MESSAGES on Desktop) and publish `LocalDeviceLocale` via [`BirchRuntime`](../../birch-core/src/commonMain/kotlin/dev/babananick/birch/core/BirchRuntime.kt).

### 2. Pure KMP Runtime: `:birch-resources-core` (Zero Compose Dependency)

Designed for **ViewModels, domain/repository layers, tests, and non-Compose native callers**:

- **Zero dependencies** beyond Kotlin stdlib (+ `kotlinx-coroutines-core` for async Web chunk/file reads and Android `androidx.startup` / `annotation` compile/runtime hooks). **No `androidx.compose.runtime`, no Compose UI, no Skiko, no `:birch-core`.**
- **Descriptor classes** (`StringResource`, `PluralResource`, `StringArrayResource`, `ColorResource`, `DrawableResource`, `FontResource`, `FileResource`) each carry:
  - Stable key/identifier and module anchor,
  - **Direct platform handle / URI properties** on each target (Android `resId: Int`; Apple `bundle: NSBundle` + `key`/`assetName` + `.toUIImage()`/`.toUIColor()`/`.registerFont()`; Web `.url` / `.cssVar` / `.fontFamily`; GTK4 `.gresourceUri` / `.cssVar` / `.fontFamily`; Desktop `.embeddedAssetId` / `.readBytes()`).
- **Pure-Kotlin i18n engine:**
  - Embedded CLDR plural category evaluator (`zero`, `one`, `two`, `few`, `many`, `other`) generated at build time (avoiding `icu4j` on JVM and `@messageformat/core` on Web).
  - BCP-47 locale tag matcher (`language` + `script` + `region` fallback chain matching Android/Apple semantics).
  - Typed placeholder formatter engine (`%1$s`, `%d`, `%2$.2f`, etc.) that formats deterministically in pure Kotlin on Web/Desktop/JVM and delegates or aligns seamlessly with Android `Resources` / Apple `NSString`.

### 3. Birch Compose Integration: `:birch-resources`

Depends on `:birch-resources-core` + `:birch-core` (**zero Compose UI, zero Skiko**):

- **Open-target `@Composable` API:** Functions are **deliberately NOT annotated with `@BirchComposable`** (matching `rememberPresetTheme()` and `animate*AsState()` — see [Compose Multiplatform Interop](../interop/compose-multiplatform.md#compile-time-applier-safety-birchcomposable)), so they work identically inside pure Birch trees *and* across `BirchView` / `ComposeView` interop boundaries:
  - `stringResource(res: StringResource): String` and generated typed formatters (plus `vararg args: Any` fallback).
  - `pluralStringResource(res: PluralResource, quantity: Int, ...): String`
  - `stringArrayResource(res: StringArrayResource): List<String>`
  - `colorResource(res: ColorResource): dev.babananick.birch.core.ui.Color` (resolves light/dark dynamically against `LocalResourceEnvironment`).
  - `imageResource(res: DrawableResource): ImageSource` (resolves light/dark and screen density dynamically).
  - `fontResource(res: FontResource): FontSource`
  - `fileBytesResource(res: FileResource): ByteArray?` (remembered async read) and `suspend FileResource.readBytes(): ByteArray`.
- **`LocalResourceEnvironment`:**
  Auto-composed from `LocalDeviceLocale.current`, `LocalDeviceTheme.current`, and host screen density (`LocalDensity` / display scale), and directly overridable with `CompositionLocalProvider(LocalResourceEnvironment provides ...)` for previews, golden tests, or in-app language/theme toggles.
- **Android `Context` wiring without crashes:**
  - Automatically provided inside `:birch-android` / `:birch-compose` (`BirchView`, `setBirchContent`).
  - Also auto-initialized at process startup via an `androidx.startup.Initializer` so non-UI Kotlin callers (`StringResource.resolve(context)` or zero-arg default context fallback) work cleanly.
- **Optional `:birch-resources-compose` bridge (deferred/opt-in):** Tiny adapter mapping `ColorResource`, `DrawableResource`, and `FontResource` to Compose UI `Color`/`Painter`/`FontFamily` for hybrid `:birch-compose` apps if requested later.

---

## Canonical Input Layout & Gradle DSL

### Canonical Input Directory (`src/<sourceSet>/birchResources/`)

Birch adopts the **Android / Compose Multiplatform XML + qualifier directory layout** inside `src/commonMain/birchResources/` (and target-specific source sets such as `src/androidMain/birchResources/` or `src/commonTest/birchResources/`):

```mermaid
flowchart LR
    Root["shared-ui/src/commonMain/birchResources/"]
    Root --> Values["values/"]
    Root --> ValuesNight["values-night/"]
    Root --> ValuesFr["values-fr/"]
    Root --> ValuesZh["values-zh-rTW/<br/>(also values-b+sr+Latn/)"]
    Root --> Drawable["drawable/"]
    Root --> DrawableNight["drawable-night/"]
    Root --> DrawableXhdpi["drawable-xhdpi/<br/>(mdpi, hdpi, xhdpi, xxhdpi, xxxhdpi)"]
    Root --> Font["font/"]
    Root --> Files["files/"]

    Values --> VStrings["strings.xml<br/>&lt;string&gt;, &lt;plurals&gt;, &lt;string-array&gt;"]
    Values --> VColors["colors.xml<br/>&lt;color name='brand_accent'&gt;#3D5AFE&lt;/color&gt;"]
    ValuesNight --> VNColors["colors.xml — Dark-mode color overrides"]
    ValuesFr --> VFStrings["strings.xml — French strings & plurals"]
    ValuesZh --> VZStrings["strings.xml — Script/region qualifiers"]
    Drawable --> DLogo["app_logo.svg — Vector asset (compiled per platform)"]
    Drawable --> DHero["hero_bg.webp — Default raster asset"]
    DrawableNight --> DNLogo["app_logo.svg — Dark-mode image override"]
    DrawableXhdpi --> DXBadge["badge.png"]
    Font --> FInter["inter_semibold.ttf — TTF / OTF fonts"]
    Files --> FOnboard["onboarding.json — Arbitrary raw files"]
```

**Qualifier normalization rules (validated at compile time):**
- Supported qualifiers in v1: **Locale** (`-<lang>`, `-<lang>-r<REGION>`, `-b+<lang>+<script>+<REGION>`), **Night mode** (`-night` / `-notnight`), and **Density** (`-mdpi`, `-hdpi`, `-xhdpi`, `-xxhdpi`, `-xxxhdpi`).
- Unsupported Android-only qualifiers (e.g., `-sw600dp`, `-land`) fail fast with a clear diagnostic rather than silently misrouting on non-Android platforms.
- Every localized `strings.xml` is validated against the base `values/strings.xml` placeholder signatures at build time (catching missing/mismatched `%1$s` vs `%d` arguments as Gradle build errors).

### Gradle Plugin DSL (`dev.babananick.birch.resources`)

```kotlin
plugins {
    id("dev.babananick.birch.resources")
}

birchResources {
    packageName.set("com.example.shared.res")     // default: "<group>.<module>.resources"
    objectName.set("Res")                         // default: "Res" (or custom, e.g. "SharedRes")
    resourcePrefix.set("shared_")                 // optional Android/Apple collision prefix (defaults to normalized module path in multi-module builds)
    visibility.set(ResourceVisibility.Public)     // Public | Internal

    web {
        localizationMode.set(WebLocalizationMode.Hybrid) // Hybrid | InlineAll | AsyncAll
        inlineLocales.set(listOf("en"))                  // always inlined when Hybrid
        inlineThresholdKb.set(24)                        // also inline small locales <= 24 KiB
        emitTypeScriptFacade.set(true)                   // emits .mjs + .d.ts alongside CSS
    }

    apple {
        emitSwiftFacade.set(true)                        // generates BirchRes.swift
        swiftOutputDir.set(layout.buildDirectory.dir("generated/birchResources/swift"))
        minDeploymentTarget.set("15.0")
    }

    desktop {
        packagingMode.set(DesktopPackagingMode.Auto)     // Embedded | ExternalDir | Auto (ExternalDir in debug, Embedded in release)
        emitGResource.set(true)                          // .gresource + C header for GTK4 / Linux
        emitCHeader.set(true)                            // <module>_res.h for C/C++/Rust hosts
    }
}
```

---

## Typed Placeholder AST & Lossless Native Translation

A major source of crashes in multiplatform resource tools is format specifier mismatch (`%s` prints a string on Android, **segfaults** `[NSString stringWithFormat:]` expecting `char*` on Apple). Birch parses every format string once into a typed placeholder AST:

| Canonical XML Input | Parsed Typed AST | Android XML Output | Apple `.strings` / `.stringsdict` | Generated Kotlin / Swift / TS Signature |
|---|---|---|---|---|
| `Hello, %1$s! (%2$d pts)` | `[Arg(1, String), Arg(2, Int)]` | `Hello, %1$s! (%2$d pts)` | `Hello, %1$@! (%2$lld pts)` | `(arg1: String, arg2: Long)` / `(String, Int)` |
| `Total: %1$.2f` | `[Arg(1, Float(precision=2))]` | `Total: %1$.2f` | `Total: %1$.2f` | `(arg1: Double)` |
| `100%% ready` | `[LiteralPercent]` | `100%% ready` | `100%% ready` | `()` |

Both API styles are emitted:
1. **Descriptor handles** (`Res.string.welcome_message: StringResource`) for storing in ViewModels, screen props, or data models and resolving via `stringResource(Res.string.welcome_message, "Alice", 42)`.
2. **Compile-time typed formatters** (`Res.strings.welcomeMessage("Alice", 42)` in Kotlin, `BirchRes.Strings.welcomeMessage("Alice", 42)` in Swift, `res.strings.welcomeMessage("Alice", 42)` in TypeScript) so mismatched types or missing arguments fail compilation across *all* languages.

---

## Two-Stage Build & Multi-Module Transport Pipeline

Borrowing the cleanest architectural split from Compose Multiplatform Resources (and avoiding `moko-resources`'s `.klib` zip/unzip repacking and `xcrun` coupling during library builds):

```mermaid
flowchart TD
    LibA["Library Module (:feature-a)<br/>src/commonMain/birchResources/"] -->|"Stage 1 — Pure JVM, OS-independent"| Stage1A["Parse XML + validate AST<br/>Emit Res.kt + native staging files<br/>Publish via:<br/>• Android: AGP variant.sources.res/assets<br/>• Native/JS/Wasm: KGP 2.0 KotlinTargetResourcesPublication<br/>• JVM: compilation resources"]
    LibB["Library Module (:feature-b)<br/>src/commonMain/birchResources/"] -->|"Stage 1 — Pure JVM, OS-independent"| Stage1B["Parse XML + validate AST<br/>Emit Res.kt + native staging files<br/>Publish via:<br/>• Android: AGP variant.sources.res/assets<br/>• Native/JS/Wasm: KGP 2.0 KotlinTargetResourcesPublication<br/>• JVM: compilation resources"]

    Stage1A --> Umbrella["Final App / Umbrella Framework / SharedLib Module (:shared-ui)"]
    Stage1B --> Umbrella

    Umbrella -->|"Stage 2 — Link / Bundle / Dist Tasks"| Stage2["Resolve transitive resources once per target & run native compilers:<br/>• Android: AGP merges all AAR res/ + R.* natively<br/>• Apple: Merge .lproj + Fonts + xcrun actool -&gt; &lt;Umbrella&gt;.bundle (+ BirchRes.swift)<br/>• Web: Static assets, birch-resources.css, locale JSON chunks, birch-resources.mjs + .d.ts<br/>• GTK4: glib-compile-resources -&gt; .gresource / .o + @define-color CSS + &lt;module&gt;_res.h<br/>• Desktop: Zero-copy C .o/.rodata (Release/mingwX64) or staged dir (Debug) + &lt;module&gt;_res.h"]
```

### Key Build Engineering Guarantees

1. **Zero `.klib` repacking & zero `xcrun` during library compilation:** Intermediate KMP libraries compile Apple/Desktop/Web klibs on **Linux and Windows CI** with zero macOS tooling required. `xcrun actool` runs **only** when linking/embedding an Apple framework or executable on macOS.
2. **Gradle Configuration Cache & Remote Build Cache ready:** All Gradle tasks follow Configuration Cache rules (aligning with Birch's build optimization work in `#29`), declare explicit `@InputFiles` (`PathSensitivity.RELATIVE`) and `@OutputDirectory`/`@OutputFile`, and store **only project-relative paths** in intermediate metadata JSON (preventing `moko-resources #902`'s cross-checkout cache corruption).
3. **Zero AGP/CMP collision:** Because Birch uses `src/<ss>/birchResources/` and its own runtime package (`dev.babananick.birch.resources`), it never collides with Android's runtime resource lookup (`moko-resources #839`) or `composeResources/`.

---

## Per-Target Native Export, Packaging & Ergonomic APIs

### 1. Android (`R.*` + `res/` + `assets/`)

- **Build wiring:** Registers Stage 1 outputs via AGP's Variant API (`variant.sources.res.addGeneratedSourceDirectory` and `assets`) for both legacy `com.android.library`/`com.android.application` and modern `com.android.kotlin.multiplatform.library` (with `androidResources.enable = true` on AGP 8.11+ / AGP 9), plus IDE indexing registration (`androidSourceSet.res.srcDir(...)`, working around `issuetracker.google.com/329702045`).
- **Native artifacts produced:** Standard `values/strings.xml`, `values-<bcp47>/strings.xml`, `values-night/colors.xml`, `drawable*/`, `font/` (`font-family` XMLs when weighted), `raw/` / `assets/`.
- **Vectors:** `.svg` inputs convert at build time via `com.android.tools:sdk-common`'s `Svg2Vector` into Android VectorDrawable XML (`<vector>`), with zero runtime SVG dependency.
- **Collision safety:** Module-scoped `resourcePrefix` prevents flat `R.*` namespace overwrites across multi-module KMP builds (with an explicit opt-out `resourcePrefix = ""` for single-module apps expecting unprefixed `R.string.app_name`).
- **Ergonomic API:**
  ```kotlin
  // Shared Birch UI
  Text(stringResource(Res.string.welcome_message, user.name))

  // Native Android (Views / XML / Jetpack Compose UI)
  textView.setText(Res.string.welcome_message.androidResId) // standard R.string.*!
  Image(painterResource(Res.drawable.app_logo.androidResId), contentDescription = null)
  ```

### 2. Apple — iOS & macOS (`.bundle` + `Assets.car` + `BirchRes.swift`)

- **Native artifacts produced inside `<UmbrellaName>Resources.bundle`:**
  - `*.lproj/Localizable.strings` & `*.lproj/Localizable.stringsdict` (translated `%@`, `%lld`, CLDR plural keys).
  - `Assets.xcassets` containing `.colorset` (`any` + `dark` appearance entries) and `.imageset` (universal raster `@1x`/`@2x`/`@3x` + dark variants + `.svg` with `"preserves-vector-representation": true` on iOS 13+ / macOS 10.15+), compiled **once** at link/embed time via `xcrun actool` into `Assets.car`.
  - Bundled `.ttf`/`.otf` fonts inside `fonts/`, auto-registered once into the process via `CTFontManagerRegisterFontsForURL` (using CoreText cinterop, cleanly replacing ad-hoc font plumbing) and discoverable via Swift `Font.custom(...)`.
  - Raw `files/` directory preserving relative subpaths.
- **Fixing `moko-resources`'s hardest Apple pain points:**
  - **No `bundleSearcher` cinterop warning (`moko #900`):** Use a generated pure-Kotlin `NSObject` anchor subclass in `appleMain` (`private class BirchBundleAnchor : NSObject`) paired with deterministic bundle discovery (`NSBundle.mainBundle` first for static frameworks/apps → `NSBundle.bundleForClass(BirchBundleAnchor.`class`()!!)` for dynamic frameworks → SwiftPM `Bundle.module` fallback → Xcode Previews `XCODE_RUNNING_FOR_PREVIEWS` bundle path lookup for `moko #396`).
  - **Dynamic vs. Static Framework vs. XCFramework vs. SwiftPM:** Stage 2 copies `<Name>Resources.bundle` into dynamic framework roots (`Foo.framework/<Name>Resources.bundle`), embeds into `.app` bundles via Xcode `embedAndSign*` / `copyResources` tasks for static frameworks, bundles per-slice in XCFrameworks, and emits a clean SwiftPM `Package.swift` resource target layout for `birch-swiftui` / Swift consumers.
  - **macOS vs. iOS layout:** macOS bundles use `Contents/Resources/` and `NSImage` / `NSColor` / `NSFont` while iOS uses flat `.bundle/` and `UIImage` / `UIColor` / `UIFont`, unified behind `appleMain` where CoreFoundation/Foundation/CoreText overlap.
- **Ergonomic API (Kotlin + Generated `BirchRes.swift`):**
  ```kotlin
  // Shared Kotlin / UIKit
  val img: UIImage? = Res.drawable.app_logo.toUIImage()
  val text: String = Res.string.welcome_message.localized("Alice", 42)
  ```
  ```swift
  // Native SwiftUI (generated BirchRes.swift)
  VStack {
      BirchRes.Images.appLogo.swiftUIImage      // Image("app_logo", bundle: BirchRes.bundle) — dark mode + @1x/@2x/@3x automatic!
      Text(BirchRes.Strings.welcomeMessage("Alice", 42))
          .foregroundStyle(BirchRes.Colors.brandAccent.swiftUIColor)
          .font(BirchRes.Fonts.interSemibold(size: 16))
  }
  ```

### 3. Web — `js(IR)` & `wasmJs` (Static Assets + CSS Contract + Hybrid Locales + TS/ESM)

Aligned with Birch's [Web CSS Contract](../styling/web-css-contract.md) and Shadow DOM plan in [Native Interop](native-interop.md):

- **Native artifacts emitted into distribution (`birch-resources/`):**
  - `birch-resources.css`: Defines `--res-color-<name>` variables on `:root` with `@media (prefers-color-scheme: dark)` overrides (matching `ThemeCssSync` conventions) AND document-level `@font-face` declarations (`url("./fonts/...")`). *Critically, `@font-face` is injected into `document.head` rather than inside Shadow DOM roots because browsers ignore `@font-face` inside shadow roots* (as documented in [Native Interop](native-interop.md)).
  - Static hashed/clean-named asset files (`images/...`, `fonts/...`, `files/...`).
  - **Hybrid localization payload (zero npm/webpack bloat):**
    - Base locale (`values/`) and any locale under `inlineThresholdKb` (default `24 KiB`) or listed in `inlineLocales` are compiled directly into Kotlin/JS/Wasm lookup tables + the ESM module — guaranteeing **0 ms synchronous first-frame rendering with zero flash of empty strings**.
    - Larger/secondary locales emit compact `locales/<bcp47>.json` chunks loaded asynchronously on demand via `fetch()`, with `suspend BirchResources.preloadLocale(tag)` (for splash/SSR/router guards) and reactive `MutableState` re-emission inside `stringResource(...)` when a chunk finishes loading.
    - Pure-Kotlin CLDR plural evaluator handles pluralization for both `js(IR)` and `wasmJs` without pulling `bcp-47` or `@messageformat/core` npm packages.
  - **Generated `birch-resources.mjs` + `birch-resources.d.ts`:** Typed ESM/TypeScript facade exporting `Res.strings.*(...)`, `Res.colors.*` (`var(--res-color-...)`), `Res.images.*` (URL + `srcSet` + light/dark selector), `Res.fonts.*`, and `Res.preloadLocale(tag)` for Angular/React/Vanilla TS hosts.
- **Ergonomic API:**
  ```typescript
  // Native TypeScript / Angular host sharing Birch resources
  import { BirchRes } from "@example/shared-ui/birch-resources";

  await BirchRes.preloadLocale(navigator.language);
  const greeting = BirchRes.strings.welcomeMessage("Alice", 42);
  // CSS: color: var(--res-color-brand-accent); font-family: "InterSemiBold", sans-serif;
  ```

### 4. Linux GTK4 (`birch-gtk`) — `GResource` + GTK CSS + C Header

Aligned with [`birch-gtk`](../renderers/desktop-gtk.md) and its CSS priority ladder:

- **Native artifacts produced:**
  - `.gresource.xml` manifest generated at Stage 1, compiled at Stage 2 via `glib-compile-resources` into `<module>.gresource` (external file or compiled `.c`/`.o` linked directly into the executable/sharedLib via `--generate-source`).
  - Portable cross-compilation fallback: if `glib-compile-resources` is absent on the host (e.g., cross-compiling from macOS), falls back to Birch's `.rodata` raw byte table so builds never fail.
  - Generated GTK CSS stylesheet (`birch-resources-gtk.css`) mounted alongside [`GtkStyleSheetManager`](../../birch-gtk/src/nativeMain/kotlin/dev/babananick/birch/gtk/GtkCss.kt) (`@define-color res_<snake_case> ...`, switched on `GtkDeviceThemeObserver` light/dark changes).
  - Bundled fonts registered via Fontconfig (`FcConfigAppFontAddFile` / memory temp-registry or GResource-backed `PangoFontMap` registration) so `GtkLabel` / Pango CSS `font-family` resolves them natively.
  - Native SVG rendering directly via `GdkTexture` / `GdkPixbuf` / `librsvg` (zero runtime conversion needed).
  - **Generated `<module>_res.h` C header** for native C / C++ / Rust (`gtk4-rs`) hosts:
    ```c
    void birch_shared_resources_register(void); // calls g_resources_register + Fontconfig
    const char *birch_res_string_welcome_message(const char *locale, const char *name, int64_t pts);
    const char *birch_res_uri_app_logo(int is_dark); // "resource:///com/example/shared/drawable/app_logo.svg"
    const char *birch_res_css_color_brand_accent(void); // "@res_brand_accent"
    ```

### 5. Desktop Native (`mingwX64` / Fallback) & JVM

- **Zero-copy `.rodata` embedding (Windows / non-GResource desktop targets):**
  - In `Release` / `Embedded` mode, Stage 2 emits raw binary assets into a generated C source/object file (`.rodata` `const uint8_t[]` symbols or assembler `.incbin`) linked into the Kotlin/Native binary, exposed as zero-copy `CPointer<ByteVar>` + length.
  - In `Debug` / `ExternalDir` mode, Stage 2 copies assets into an adjacent `birch-resources/` folder beside the executable for sub-second incremental rebuilds when assets change without relinking Kotlin/Native.
- **Vectors for non-GResource desktop fallbacks:** Build-time SVG rasterization (at `1x`/`2x`) into PNGs during Stage 1/2 so non-SVG desktop targets have zero runtime SVG parser dependency.
- **Generated `<module>_res.h` C header:** Exposes raw embedded spans (`birch_res_bytes_<name>(size_t *out_len)`), localized strings, and ARGB colors for C/C++/Rust desktop hosts.
- **JVM (`birch-preview` / Desktop JVM / Server tests):** Standard classpath packaging under `birch-resources/<package>/...` plus pure-Kotlin CLDR plurals and `Locale.getDefault()` matching (**zero `icu4j`**, **zero `batik`**).

---

## Asset Format & Pipeline Summary

| Resource Type | Canonical Input | Android | Apple (iOS/macOS) | Web (`js` + `wasmJs`) | GTK4 (`linuxX64`) | Desktop Fallback | JVM |
|---|---|---|---|---|---|---|---|
| **Strings & Plurals** | `values*/strings.xml` | `res/values*/strings.xml` (`R.*`) | `*.lproj/Localizable.strings` + `.stringsdict` | Hybrid inlined + `locales/*.json` + pure-Kotlin CLDR | Pure-Kotlin CLDR + C header lookup | Pure-Kotlin CLDR + C header lookup | Pure-Kotlin CLDR + classpath |
| **Colors** | `values*/colors.xml` | `res/values*/colors.xml` (`R.color.*`) | `.colorset` (`Assets.car`) + `BirchRes.swift` | `--res-color-*` CSS vars (light/dark) + TS | `@define-color res_*` GTK CSS + C header | Typed `Color` light/dark table + C header | Typed `Color` light/dark table |
| **Raster Images** | `drawable*/` (`png`/`webp`/`jpg`) | `res/drawable*/` (`R.drawable.*`) | `.imageset` (`Assets.car`) + Swift `Image` | Static URLs + `srcSet` + `Image` TS helper | `GResource` URI / `GdkTexture` | `.rodata` bytes / adjacent dir → `ImageSource.Bytes` | Classpath bytes → `ImageSource.Bytes` |
| **Vector Images** | `drawable*/` (`*.svg`) | Build-time `Svg2Vector` → `<vector>` XML | `.imageset` native SVG (`preserves-vector`) | Native SVG URL / inline | Native SVG via `GdkTexture` / `librsvg` | Build-time PNG raster (`1x`/`2x`) | Build-time PNG or raw SVG bytes |
| **Fonts** | `font/*.ttf`, `*.otf` | `res/font/` (`R.font.*`) | `fonts/` + `CTFontManager` auto-register | Document `<head>` `@font-face` + static file | `GResource` / Fontconfig + Pango family | `.rodata` bytes (`FontSource.Bytes`) | Classpath bytes (`FontSource.Bytes`) |
| **Raw Files** | `files/**` | `assets/birchResources/**` | Bundle `files/**` | Static URL + `fetch()` bytes | `GResource` URI + `readBytes()` | `.rodata` bytes / adjacent dir | Classpath stream |

---

## Phased Implementation Plan

### Phase R0 — Prerequisites & SPI Contracts (`birch-core`)
- **Scope:**
  - Root `LICENSE` file (Apache-2.0) is present in the repository.
  - Extend shipped `dev.babananick.birch.core.image.ImageSource` (`birch-core/src/commonMain/kotlin/dev/babananick/birch/core/image/ImageSource.kt`) with `@Immutable`, cached/keyed `Bytes` equality, and `PlatformHandle`; add `FontSource` (updating `TextStyle` with optional `fontSource: FontSource?` while preserving `FontFamily`) and `DeviceLocale` + `LocalDeviceLocale` in `:birch-core`.
  - Wire `LocalDeviceLocale` observation into [`BirchRuntime`](../../birch-core/src/commonMain/kotlin/dev/babananick/birch/core/BirchRuntime.kt) and host entry points (Android, Apple, Web, GTK4).
  - Implement custom `FontSource` loading across all five renderers (building on `Image` support already shipped in `PR #37`).
- **Verification:** `:birch-core:jvmTest :birch-core:linuxX64Test` + `BirchNode` / `TextStyle` unit tests covering `DeviceLocale` & `FontSource`.

### Phase R1 — Pure Runtime & i18n Engine (`:birch-resources-core`)
- **Status: Shipped in `PR #51`** — `:birch-resources-core` targets `android`, `jvm`, `js(IR)`, `wasmJs`, Apple, `linuxX64`, and `mingwX64` with zero Compose dependency; CLDR 49 tables are regenerated from the pinned `src/cldr` snapshot by `:birch-resources-core:cldrGenerate` and verified by JVM reproducibility/checksum tests; Android ships a process-startup `androidx.startup.Initializer` context holder for non-UI callers.
- **Scope:**
  - Create `:birch-resources-core` KMP module (`android`, `jvm`, `js(IR)`, `wasmJs`, `iosArm64`, `iosSimulatorArm64`, `macosArm64`, `linuxX64`, `mingwX64`) with **zero Compose dependency**.
  - Implement descriptor types, `ResourceEnvironment`, BCP-47 locale fallback matcher, pure-Kotlin CLDR plural rule engine (generating rule tables at build time), and placeholder format engine (`%1$s`, `%1$d`, `%2$.2f`, positional & precision specifiers).
  - Implement Android `androidx.startup.Initializer` fallback context holder.
- **Verification:** Cross-target tests (`jvmTest`, `linuxX64Test`, `jsBrowserTest`, `wasmJsBrowserTest`) verifying CLDR plurals across Slavic/Arabic/East-Asian/English locales, BCP-47 script/region fallback, and placeholder formatting parity.

### Phase R2 — Gradle Plugin Stage 1 & Android + JVM Backends (`birch-resources-gradle-plugin`)
- **Scope:**
  - Create separate `birch-resources-gradle-plugin` build (`dev.babananick.birch.resources`) with Configuration Cache–safe, `@CacheableTask` Stage 1 parser/validator/generator using relative metadata paths.
  - Emit Kotlin `Res` descriptors + typed formatter methods (`Res.strings.*`).
  - Wire **Android** (`com.android.library`, `com.android.application`, and `com.android.kotlin.multiplatform.library` via AGP Variant API + IDE `res` source dir registration + `Svg2Vector`).
  - Wire **JVM** classpath packaging and multi-module aggregation via **KGP 2.0 `KotlinTargetResourcesPublication`**.
- **Verification:** Gradle TestKit functional suite covering incremental builds, Gradle Configuration Cache (`--configuration-cache`), remote build-cache relocation (`moko #902`-style test across two checkouts), multi-module transitive resolution, and Android APK `R.*` resource access from both Birch and native Compose UI / XML Views.

### Phase R3 — Birch Compose Integration (`:birch-resources`)
- **Scope:**
  - Create `:birch-resources` (`:birch-resources-core` + `:birch-core`, zero Compose UI / Skiko).
  - Implement open-target `@Composable` helpers (`stringResource`, `pluralStringResource`, `stringArrayResource`, `colorResource`, `imageResource`, `fontResource`, `fileBytesResource`) and `LocalResourceEnvironment` reacting to `LocalDeviceLocale` + `LocalDeviceTheme`.
  - Wire automatic Android `Context` binding inside `:birch-compose` / `:birch-android`.
- **Verification:** `:birch-resources:jvmTest` verifying reactive recomposition when `LocalResourceEnvironment` / `LocalDeviceTheme` / `LocalDeviceLocale` swaps, plus open-target interop compilation test inside both Birch and `BirchView` / `ComposeView` (with `:birch-compose` in `jvmTest`).

### Phase R4 — Web Native Export (`js(IR)` + `wasmJs`)
- **Status: Shipped in `PR #51`** — the Stage 2 Web emitter (`generateBirchResourcesWeb`) produces the `birch-resources/` distribution (`birch-resources.css` with `--res-color-*` light/dark vars + document-level `@font-face`, static `images/`/`fonts/`/`files/` assets, hybrid `locales/<tag>.json` chunks, and `birch-resources.mjs` + `birch-resources.d.ts`), wired into the `js`/`wasmJs` source sets as generated Kotlin (`ResWeb`) + packable resources; `BirchAsyncResources` in `:birch-resources-core` backs `preloadLocale()` over real `fetch` with reactive recomposition in `stringResource(...)`; `birch-web` links the stylesheet at document level via `ensureBirchResourceStyles()` (never inside Shadow DOM).
- **Scope:**
  - Implement Stage 2 Web emitter: `birch-resources.css` (`--res-color-*` light/dark vars + document `<head>` `@font-face`), static assets, Hybrid localization (inlined base/small locales + `locales/<tag>.json` async chunks + `preloadLocale()`), and generated **`birch-resources.mjs` + `birch-resources.d.ts`**.
  - Integrate `@font-face` / stylesheet injection into `birch-web` host bootstrap (document-level `<head>`, never inside Shadow DOM).
- **Verification:** Headless Chromium (Karma) tests verify 0 ms first-frame rendering for the inlined locale (all inlined payloads are compile-time tables in `Res.catalog` and the ESM `INLINED` map), async `fetch()` locale switch (`WebFetchBackendTest` over data-URL chunks + file assets), dark-mode CSS var output (emitter tests), Shadow DOM document-level stylesheet placement (`ResourceStylesTest`), and TypeScript `tsc --noEmit` + Node runtime check against the generated `.d.ts`/`.mjs` (`WebFacadeTypeScriptTest`, run in CI with typescript@5).

### Phase R5 — Apple Native Export (iOS & macOS)
- **Status: Shipped in `PR #51`** — the Stage 2 Apple bundler (`generateBirchResourcesApple`) emits `<BundleName>.bundle` (`<locale>.lproj/Localizable.strings` with translated `%@`/`%lld` specifiers, `Localizable.stringsdict` CLDR plural variables, `Assets.xcassets` colorsets/imagesets with `preserves-vector-representation` SVGs, `fonts/`, `files/`, and a root `birch-resources.json` manifest), finalized on macOS hosts by `compileBirchResourcesAppleAssets` (`xcrun actool` → `Assets.car`, gracefully skipped on Linux/Windows cross-compilation so klib builds need no Xcode); `:birch-resources-core` gains the pure-Kotlin `BirchAppleBundleLocator` (manifest + all-loaded-bundles discovery covering app embeds, dynamic frameworks, merged static-framework roots, and Xcode Previews — no cinterop bundle searcher, fixing the `moko #900`/`#396` class of issues) and `BirchAppleFontRegistry` (`CTFontManagerRegisterFontsForURL` + family discovery), plus `BirchNativeFileResources` so `FileResource.readBytes()` resolves through the bundle; generated Kotlin ships `ResApple.kt` (appleMain bundle handles, native `NSBundle` string lookup, asset names, font families, file bytes) with `ResAppleIos.kt` (`toUIImage`/`toUIColor` dark-mode aware) and `ResAppleMacos.kt` (`toNSColor`/`toNSFont`; macOS images go through the Swift facade because `NSBundle.imageForResource:` does not resolve in current Kotlin/Native bindings), and the generated **`BirchRes.swift`** facade exposes typed `Strings` formatters (`NSLocalizedString` + `String(format:)`), SwiftUI `Colors`/`Images` with `UIColor`/`NSColor`/`UIImage`/`NSImage` accessors, CoreText-registered `Fonts`, and `Files` URLs for native hosts.
- **Scope:**
  - Implement Stage 2 Apple bundler: `.lproj/*.strings` + `.stringsdict`, `Assets.xcassets` (`colorset` + `imageset` + SVG preservation), link-time `xcrun actool` invocation on macOS (skipping gracefully during cross-compilation klib builds on Linux/Windows), pure-Kotlin `NSObject` anchor class, CoreText `CTFontManagerRegisterFontsForURL` auto-registration, framework / static-framework / XCFramework / SwiftPM bundle copying, and generated **`BirchRes.swift`** (SwiftUI + UIKit/AppKit).
- **Verification:** Linux CI compilation check confirming Apple klibs build *without* Xcode/`xcrun` (with `kotlin.native.enableKlibsCrossCompilation=true`, `:birch-resources-core:compileKotlinIosArm64` + `compileKotlinMacosArm64` pass locally; the repo default keeps Apple compilation on macOS CI); macOS CI build + `iosSimulatorArm64Test` + `samples/birch/ios` & `samples/showcase/interop/ios` native SwiftUI test resolving shared strings, dark-mode colors, SVG icons, and custom fonts via `BirchRes` (add the generated `BirchRes.swift` from `build/generated/birchResources/<sourceSet>/appleBundle/<BundleName>.bundle/` to the Xcode target alongside `BirchSwiftUI.swift`); JVM emitter coverage lives in `BirchAppleResourcesEmitterTest` + the TestKit functional suite.

### Phase R6 — Desktop Native Export (`birch-gtk`, Windows)
- **Status: Foundation shipped in `PR #51`** — `birchResources.desktop` selects `Auto`/`Embedded`/`ExternalDir` packaging and controls GResource/C-header emission. The Stage 2 generator emits light/dark GTK `@define-color res_*` stylesheets, GResource manifests and binaries, relative-path static assets, build-time SVG PNG rasterization through the isolated `rsvg-convert`/`resvg` host tool, and typed `<module>_res.h`/`.c` facades (localized formatted strings, ARGB colors, GResource URIs, and byte spans). Debug binaries stage `birch-resources/` beside the executable; release binaries link generated C and GResource objects. Linux registration uses GResource + Fontconfig for both external and embedded fonts, with a portable C fallback when the GLib toolchain is unavailable. `:birch-resources-core` supports external native file reads, while `mountBirchGtkResourceStyles` mounts/switches generated CSS in `birch-gtk`. Wiring the generated C facade directly into `samples/showcase/interop/gtk/c_host/` (currently a hand-written stub) remains a follow-up.
- **Scope:**
  - Implement Stage 2 Desktop Native emitter: `.gresource.xml` → `glib-compile-resources` (`.gresource`/`.o` with portable fallback) + GTK `@define-color res_*` CSS + Fontconfig registration for `birch-gtk`; zero-copy `.rodata` C/object embedding (`Release`) and external directory (`Debug`) + build-time SVG PNG rasterization for non-GResource desktop targets; generated `<module>_res.h` C header.
- **Verification:** `:birch-gtk:linuxX64Test` + `:samples:birch:gtk` + native C host test in `samples/showcase/interop/` importing `<module>_res.h`.

---

## Technical Risks, Toolchain Compatibility & Licensing

1. **KGP 2.0 `KotlinTargetResourcesPublication` Stability (`KT-70909`):**
   - JetBrains marks aspects of `multiplatformResourcesPublication` as internal/evolving in Compose Multiplatform's Gradle plugin. Isolate all KGP resource-publication calls behind one narrow adapter interface inside `birch-resources-gradle-plugin` so Kotlin 2.x/2.4 bumps affect only one file.
2. **AGP 8 vs. AGP 9 & Android IDE Indexing (`issuetracker.google.com/329702045`):**
   - Test both `com.android.library` and `com.android.kotlin.multiplatform.library` in Gradle TestKit; keep `compileOnly` AGP version adapters clean so older/newer AGPs don't throw `NoClassDefFoundError`.
3. **Gradle Configuration Cache (`#29`) & Remote Build Cache (`moko #902`):**
   - Never capture `Project` references inside task actions or serializable lambdas; store only project-relative resource paths inside generated JSON metadata.
4. **Apple Bundling & Xcode Sandbox Fragility:**
   - Static framework resources must end up in the host `.app` root (not nested inside non-existent framework bundles), and Xcode 15+ `ENABLE_USER_SCRIPT_SANDBOXING` requires declaring all `inputPaths`/`outputPaths` (or copying via Gradle tasks wired into `embedAndSign*` rather than ad-hoc shell `cp`).
5. **Web Bundle Size Guardrails:**
   - Hybrid mode keeps base/small locales fast and synchronous while preventing large translation catalogs (`20+` languages) from inflating `birch-web`'s ~167–244 KiB gzipped runtime payload ([Comparison](../../samples/COMPARISON.md)).
6. **Build-Time SVG Rasterizer Choice for Desktop Fallbacks:**
   - Avoid pulling Apache `batik` (~4+ MB + transitive XML deps) onto *runtime* classpaths. Keep any JVM rasterizer (`Svg2Vector` / `batik-transcoder` or native `resvg` CLI/JNI) strictly scoped to the Gradle plugin build classpath or an optional worker process.
7. **Apache-2.0 Licensing & Birch's Root `LICENSE`:**
   - Birch has an Apache-2.0 root `LICENSE` file in the repository (matching Kotlin, Compose, Compose Resources, and `moko-resources`).
   - If any code is adapted from Apache-2.0 upstreams — e.g., pure-Kotlin CLDR plural table generation from `JetBrains/compose-multiplatform` or CoreText `CTFontManagerRegisterFontsForURL` registration patterns from `icerockdev/moko-resources` — preserve original copyright headers, add prominent modification notices, and record attributions in `THIRD_PARTY_LICENSES` / `NOTICE` per Apache-2.0 Section 4.

---

### Remaining Follow-Ups (Post-PR #51)
- `resourcePrefix` collision-safety option for multi-module Android/Apple builds.
- `Res.drawable` alias alongside `Res.image` and `.androidResId` accessor.
- `Res.plurals.*` codegen/API.
- Host `LocalResourceDensityScale` wiring across renderers.
- KGP multi-module transport beyond JVM for Web/Apple/Desktop.
- Static framework / XCFramework / SwiftPM Apple packaging.
- Wiring the real generated C facade into `samples/showcase/interop/gtk/c_host/` (not yet consumed directly there).

---

## Open Decisions to Finalize Before Phase R0

1. **Birch Repository License:** Confirm Apache-2.0 as the root repository license before publishing `:birch-resources*` or adapting any Apache-2.0 helper code.
2. **Build-Time SVG Rasterizer for Desktop Fallbacks:** Standardize on build-time JVM rasterization (e.g., isolated Gradle Worker with `batik-transcoder` / Skia) vs. optional `resvg` binary for full SVG filter/gradient fidelity.
3. **Multi-Module `resourcePrefix` Default:** Auto-prefix generated Android `R.*` / Apple asset names by normalized Gradle module path to guarantee zero collisions across modules, or default to unprefixed names with a build-time duplicate check?
4. **Swift Facade Delivery (`BirchRes.swift`):** Emit directly into the Xcode/SPM source dir configured via `apple.swiftOutputDir` vs. packaging as a generated local SwiftPM package alongside [`birch-swiftui`](../../birch-swiftui/README.md).
5. **Windows (`mingwX64`) Asset Embedding:** Use the same `.rodata` C byte-array `.o` embedding (portable across MinGW/Clang) vs. Win32 `.rc` resource scripts.

---

## Key Files & Symbols

- [`docs/plans/roadmap.md`](roadmap.md) — Overall roadmap, prioritization, and sequencing
- [`docs/plans/compose-interop.md`](compose-interop.md) — Implemented `:birch-compose` interop & `@BirchComposable` open-target rules
- [`docs/plans/native-interop.md`](native-interop.md) — Core-implemented `:birch-interop` brownfield host embedding (`@BirchExport` KSP queued)
- [`docs/plans/gtk-renderer.md`](gtk-renderer.md) & [`docs/renderers/desktop-gtk.md`](../renderers/desktop-gtk.md) — GTK4 renderer & CSS priority ladder (`GtkStyleSheetManager`)
- [`docs/styling/web-css-contract.md`](../styling/web-css-contract.md) — Web CSS variable contract (`--birch-*`) mirrored by `--res-color-*`
- `birch-core/src/commonMain/kotlin/dev/babananick/birch/core/image/ImageSource.kt` — Shipped `ImageSource` (`LocalFile`, `Bytes`, `Remote`) extended with `PlatformHandle` in R0
- [`birch-core/src/commonMain/kotlin/dev/babananick/birch/core/ui/Units.kt`](../../birch-core/src/commonMain/kotlin/dev/babananick/birch/core/ui/Units.kt) — Target for `FontSource` and `TextStyle` integration
- [`birch-core/src/commonMain/kotlin/dev/babananick/birch/core/style/DeviceTheme.kt`](../../birch-core/src/commonMain/kotlin/dev/babananick/birch/core/style/DeviceTheme.kt) — Precedent for `DeviceLocale` & `LocalDeviceLocale`
- [`birch-core/src/commonMain/kotlin/dev/babananick/birch/core/BirchRuntime.kt`](../../birch-core/src/commonMain/kotlin/dev/babananick/birch/core/BirchRuntime.kt) — Shared host runtime lifecycle (`deviceTheme` / future `deviceLocale`)
- `birch-resources-gradle-plugin/.../BirchAppleResourcesEmitter.kt` — Stage 2 Apple bundler (R5): `.lproj` strings/stringsdict, `Assets.xcassets`, Swift + Kotlin generators, `actool` args
- `birch-resources-core/src/appleMain/kotlin/dev/babananick/birch/resources/apple/` — `BirchAppleBundleLocator` (manifest-based bundle discovery) + `BirchAppleFontRegistry` (CoreText registration)
- `birch-resources-core/src/nativeMain/kotlin/dev/babananick/birch/resources/FileResources.native.kt` — `BirchNativeFileResources` backend registry backing `FileResource.readBytes()` on Apple/desktop natives
