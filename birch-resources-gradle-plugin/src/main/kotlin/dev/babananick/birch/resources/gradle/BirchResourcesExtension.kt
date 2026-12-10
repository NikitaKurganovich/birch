package dev.babananick.birch.resources.gradle

import org.gradle.api.Action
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

    /** Stage 2 Web emitter options (`js(IR)` / `wasmJs` targets); see [BirchWebExtension]. */
    val web: BirchWebExtension = objectFactory.newInstance(BirchWebExtension::class.java)

    /** Nested `birchResources { web { ... } }` block for the Web native export (R4). */
    fun web(configure: Action<BirchWebExtension>) = configure.execute(web)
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
