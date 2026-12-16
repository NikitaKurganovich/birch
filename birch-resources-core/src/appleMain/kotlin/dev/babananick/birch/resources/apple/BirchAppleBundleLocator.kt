@file:OptIn(kotlin.concurrent.atomics.ExperimentalAtomicApi::class)

package dev.babananick.birch.resources.apple

import dev.babananick.birch.resources.asObjectOrNull
import dev.babananick.birch.resources.asStringOrNull
import dev.babananick.birch.resources.parseJson
import dev.babananick.birch.resources.updateCompat
import kotlin.concurrent.atomics.AtomicReference
import platform.Foundation.NSBundle
import platform.Foundation.NSData
import platform.Foundation.NSLog
import platform.Foundation.NSProcessInfo
import platform.Foundation.NSURL
import platform.Foundation.NSString
import platform.Foundation.NSUTF8StringEncoding
import platform.Foundation.create
import platform.Foundation.dataWithContentsOfFile

/**
 * Deterministic pure-Kotlin bundle discovery for generated Apple resource
 * packs (R5), fixing `moko-resources`' bundleSearcher cinterop warning
 * (`moko #900`) and Xcode Previews resolution (`moko #396`).
 *
 * Generated bundles carry a root manifest (`birch-resources.json`) and a
 * module-derived name, so discovery is marker-based instead of class-based
 * (Kotlin/Native exposes no public `KClass → ObjCClass` bridge for
 * `NSBundle.bundleForClass`):
 *
 * 1. `NSBundle.mainBundle` child named `<bundleName>.bundle` — app targets
 *    and statically linked frameworks embed the bundle at the app root
 *    (SwiftPM `Bundle.module` resources land here too).
 * 2. Every loaded bundle scanned for a child named `<bundleName>.bundle` —
 *    dynamic frameworks carry the nested bundle next to their binary.
 * 3. Every loaded bundle hosting the [MANIFEST_NAME] manifest at its root
 *    with a matching `bundleName` — resources merged into the framework root
 *    (statically linked frameworks without a nested bundle).
 * 4. Xcode Previews (`XCODE_RUNNING_FOR_PREVIEWS=1`): the host app's
 *    `Contents/Resources/` copy of `<bundleName>.bundle`.
 *
 * Falls back to `NSBundle.mainBundle` so lookups fail with clear
 * "resource not found" errors instead of a null-bundle crash.
 */
public object BirchAppleBundleLocator {

    /** Manifest file the Gradle Apple emitter writes into every bundle root. */
    public const val MANIFEST_NAME: String = "birch-resources.json"

    private val cachedBundles = AtomicReference<Map<String, NSBundle>>(emptyMap())

    /** Locates `<bundleName>.bundle`; never returns null. */
    public fun locate(bundleName: String): NSBundle {
        val name = bundleName.removeSuffix(".bundle")
        cachedBundles.load()[name]?.let { return it }
        val mainBundle = NSBundle.mainBundle

        val found = childNamed(mainBundle, name)
            ?: loadedBundles().firstNotNullOfOrNull { childNamed(it, name) }
            ?: loadedBundles().firstOrNull { manifestBundleName(it) == name }
            ?: if (NSProcessInfo.processInfo.environment["XCODE_RUNNING_FOR_PREVIEWS"] == "1") {
                previewsResourceBundle(name)
            } else {
                null
            }
        if (found != null) {
            cachedBundles.updateCompat { current -> if (name in current) current else current + (name to found) }
            return found
        }
        NSLog(
            "Birch resources: bundle '%@' not found in the app, loaded bundles or frameworks; " +
                "falling back to NSBundle.mainBundle so lookups fail loudly instead of crashing.",
            name,
        )
        return mainBundle
    }

    private fun childNamed(bundle: NSBundle, name: String): NSBundle? {
        val url = bundle.URLForResource(name, withExtension = "bundle") ?: return null
        return NSBundle.bundleWithURL(url)
    }

    /**
     * Every loaded bundle *and* framework: `allBundles` excludes frameworks,
     * so a nested `<Name>.bundle` shipped inside a dynamic framework would
     * otherwise never be discovered.
     */
    @Suppress("UNCHECKED_CAST")
    private fun loadedBundles(): List<NSBundle> =
        (NSBundle.allBundles + NSBundle.allFrameworks).mapNotNull { it as? NSBundle }

    private fun hostsManifest(bundle: NSBundle): Boolean =
        bundle.pathForResource(MANIFEST_NAME, ofType = null, inDirectory = null, forLocalization = null) != null

    /** Reads the `bundleName` field of the bundle manifest (pure-Kotlin JSON). */
    private fun manifestBundleName(bundle: NSBundle): String? {
        val path = bundle.pathForResource(MANIFEST_NAME, ofType = null, inDirectory = null, forLocalization = null)
            ?: return null
        val data: NSData = NSData.dataWithContentsOfFile(path) ?: return null
        val text = NSString.create(data, NSUTF8StringEncoding) ?: return null
        return try {
            parseJson(text.toString()).asObjectOrNull()?.get("bundleName").asStringOrNull()
        } catch (_: IllegalArgumentException) {
            null
        }
    }

    /**
     * Xcode Previews stages resource bundles next to the preview runner app
     * (its `Contents/Resources/` copy is already covered by the main-bundle
     * child search). Note `URLForResource(subdirectory:)` resolves relative to
     * the bundle's own resources directory, so passing `Contents/Resources`
     * there would look in `Contents/Resources/Contents/Resources` — instead
     * the app bundle's *parent* directory is searched.
     */
    private fun previewsResourceBundle(name: String): NSBundle? {
        if (name.isBlank() || name.contains('/') || name.contains('\\') || name.contains("..")) return null
        val container = NSBundle.mainBundle.bundlePath.substringBeforeLast('/')
        if (container.isEmpty() || container == "/") return null
        val url = NSURL.fileURLWithPath("$container/$name.bundle")
        return NSBundle.bundleWithURL(url)
    }
}
