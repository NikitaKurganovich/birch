package dev.babananick.birch.resources.gradle

import org.gradle.api.Action
import org.gradle.api.file.DirectoryProperty
import org.gradle.api.model.ObjectFactory
import org.gradle.api.provider.ListProperty
import org.gradle.api.provider.Property
import javax.inject.Inject

abstract class BirchResourcesExtension @Inject constructor(objectFactory: ObjectFactory) {
    /** Generated Kotlin package; baseline default `<group>.<module>.resources`. */
    abstract val packageName: Property<String>

    /** Generated root object name; default `Res`. */
    abstract val objectName: Property<String>

    /** KMP source set containing `birchResources`; default `commonMain`. */
    abstract val sourceSet: Property<String>

    /** Locale assigned to base `values/`; default `en`. */
    abstract val fallbackLocale: Property<String>

    /** Kotlin visibility: `public` or `internal`. */
    abstract val visibility: Property<String>

    /** Automatically adds `birch-resources` and `birch-resources-core` dependencies; default `true`. */
    abstract val autoAddDependencies: Property<Boolean>

    /** Maven version used for `birch-resources` and `birch-resources-core` outside the Birch repo; defaults to the plugin version. */
    abstract val runtimeVersion: Property<String>

    /** Stage 2 Web emitter options (`js(IR)` / `wasmJs` targets); see [BirchWebExtension]. */
    val web: BirchWebExtension = objectFactory.newInstance(BirchWebExtension::class.java)

    /** Nested `birchResources { web { ... } }` block for the Web native export (R4). */
    fun web(configure: Action<BirchWebExtension>) = configure.execute(web)

    /** Stage 2 Apple bundler options (iOS / macOS targets); see [BirchAppleExtension]. */
    val apple: BirchAppleExtension = objectFactory.newInstance(BirchAppleExtension::class.java)

    /** Nested `birchResources { apple { ... } }` block for the Apple native export (R5). */
    fun apple(configure: Action<BirchAppleExtension>) = configure.execute(apple)

    /** Stage 2 desktop-native options (GTK4 and mingwX64); see [BirchDesktopExtension]. */
    val desktop: BirchDesktopExtension = objectFactory.newInstance(BirchDesktopExtension::class.java)

    /** Nested `birchResources { desktop { ... } }` block for the desktop native export (R6). */
    fun desktop(configure: Action<BirchDesktopExtension>) = configure.execute(desktop)
}

abstract class BirchDesktopExtension {
    /** `auto`, `embedded`, or `external`; auto selects external for debug and embedded for release. */
    abstract val packagingMode: Property<String>

    /** Emits a GResource manifest/binary and GTK CSS; default `true`. */
    abstract val emitGResource: Property<Boolean>

    /** Emits the C/C++/Rust facade header; default `true`. */
    abstract val emitCHeader: Property<Boolean>
}

/**
 * Hybrid localization policy for the Web distribution:
 * - `hybrid` (default): the base locale plus every locale whose serialized
 *   payload is at most [inlineThresholdKb] (and every locale listed in
 *   [inlineLocales]) is compiled into the Kotlin/JS lookup tables and the ESM
 *   facade; the rest ship as `locales/<tag>.json` chunks loaded via
 *   `preloadLocale(tag)` (`fetch()`).
 * - `inline-all`: every locale inlines; no chunks are emitted.
 * - `async-all`: every locale except the base (and explicit [inlineLocales])
 *   ships as an async chunk.
 */
abstract class BirchWebExtension {
    /** `hybrid` | `inline-all` | `async-all`; default `hybrid`. */
    abstract val localizationMode: Property<String>

    /** Locales always compiled into the synchronous bundle; default empty. */
    abstract val inlineLocales: ListProperty<String>

    /** Payload size threshold (KiB) under which a locale inlines; default `24`. */
    abstract val inlineThresholdKb: Property<Int>

    /** Emits `birch-resources.mjs` + `birch-resources.d.ts`; default `true`. */
    abstract val emitTypeScriptFacade: Property<Boolean>

    internal fun normalizedMode(): String {
        val mode = localizationMode.get().trim().lowercase()
        require(mode in setOf("hybrid", "inline-all", "async-all")) {
            "birchResources.web.localizationMode must be one of hybrid | inline-all | async-all (was '${localizationMode.get()}')"
        }
        return mode
    }
}

/**
 * Stage 2 Apple bundler policy (R5): `*.lproj/Localizable.strings` +
 * `.stringsdict`, `Assets.xcassets` (colorset + imageset + SVG preservation),
 * link-time `xcrun actool` on macOS hosts, bundled fonts, `files/`, and the
 * generated `BirchRes.swift` (SwiftUI + UIKit/AppKit) facade.
 */
abstract class BirchAppleExtension {
    /** Generates `BirchRes.swift` next to the resource bundle; default `true`. */
    abstract val emitSwiftFacade: Property<Boolean>

    /**
     * Resource-bundle name (without the `.bundle` suffix); default
     * `<SanitizedModuleName>Resources` (e.g. `sharedUiResources.bundle`).
     */
    abstract val bundleName: Property<String>

    /**
     * Minimum deployment target passed to `xcrun actool` on macOS hosts;
     * default `15.0` (iOS 13+ / macOS 10.15+ is required for SVG preservation).
     */
    abstract val minDeploymentTarget: Property<String>

    /**
     * Optional extra directory the generated `BirchRes.swift` is copied to
     * (e.g. an Xcode/SPM source folder). The Swift facade always ships inside
     * the resource bundle; this adds a second copy for direct source builds.
     */
    abstract val swiftOutputDir: DirectoryProperty
}
