@file:OptIn(kotlinx.cinterop.ExperimentalForeignApi::class, kotlin.concurrent.atomics.ExperimentalAtomicApi::class)

package dev.babananick.birch.resources.apple

import kotlinx.cinterop.ByteVar
import kotlinx.cinterop.allocArray
import kotlinx.cinterop.memScoped
import kotlinx.cinterop.reinterpret
import kotlinx.cinterop.toKString
import kotlin.concurrent.atomics.AtomicReference
import kotlin.concurrent.atomics.update
import platform.CoreFoundation.CFArrayGetCount
import platform.CoreFoundation.CFArrayGetValueAtIndex
import platform.CoreFoundation.CFStringGetCString
import platform.CoreFoundation.CFStringGetLength
import platform.CoreFoundation.CFStringRef
import platform.CoreFoundation.CFTypeRef
import platform.CoreFoundation.CFURLRef
import platform.CoreFoundation.kCFStringEncodingUTF8
import platform.CoreText.CTFontDescriptorCopyAttribute
import platform.CoreText.CTFontManagerCreateFontDescriptorsFromURL
import platform.CoreText.CTFontManagerRegisterFontsForURL
import platform.CoreText.kCTFontManagerScopeProcess
import platform.CoreText.kCTFontFamilyNameAttribute
import platform.Foundation.NSBundle
import platform.Foundation.NSURL

/**
 * CoreText font auto-registration for bundled font files (R5), replacing
 * ad-hoc font plumbing with one shared, idempotent, process-scoped registry
 * (CoreText cinterop, cleanly replacing the per-renderer font registration).
 *
 * Generated Apple packs register every font file staged under `fonts/`
 * inside `<bundleName>.bundle` via `CTFontManagerRegisterFontsForURL`
 * (`.process` scope), then discover the real family name from the font
 * descriptor (`kCTFontFamilyNameAttribute`) so `UIFont`/`NSFont` and Swift's
 * `Font.custom(...)` resolve custom fonts natively.
 */
public object BirchAppleFontRegistry {

    /**
     * Registers [fontFiles] (`resource key → file name` staged under
     * [subdirectory] in [bundle]) and returns `key → discovered family name`.
     * Safe to call repeatedly; discovered entries are cached, and CoreText
     * registration itself is idempotent per URL.
     */
    public fun registerBundleFonts(
        bundle: NSBundle,
        subdirectory: String = "fonts",
        fontFiles: Map<String, String>,
    ): Map<String, String> {
        for ((key, fileName) in fontFiles) {
            if (key in families.load()) continue
            discoverFamily(bundle, subdirectory, fileName)?.let { family ->
                families.update { current -> if (key in current) current else current + (key to family) }
            }
        }
        return families.load() // snapshot; callers must not observe later mutation
    }

    /** Already-discovered families; first registration wins per key. */
    private val families = AtomicReference<Map<String, String>>(emptyMap())

    private fun discoverFamily(bundle: NSBundle, subdirectory: String, fileName: String): String? {
        val baseName = fileName.substringBeforeLast('.')
        val extension = fileName.substringAfterLast('.', missingDelimiterValue = "")
        if (baseName.isEmpty() || extension.isEmpty()) return null
        val url = bundle.URLForResource(baseName, withExtension = extension, subdirectory = subdirectory) ?: return null
        return registerFontAndDiscoverFamily(url)
    }

    /** Registers one font file URL into the process and reads its family name. */
    public fun registerFontAndDiscoverFamily(url: NSURL): String? {
        val fontUrl: CFURLRef? = url as? CFURLRef
        CTFontManagerRegisterFontsForURL(fontUrl, kCTFontManagerScopeProcess, null)
        val descriptors = CTFontManagerCreateFontDescriptorsFromURL(fontUrl) ?: return null
        if (CFArrayGetCount(descriptors) <= 0L) return null
        val descriptor = CFArrayGetValueAtIndex(descriptors, 0) ?: return null
        val family = CTFontDescriptorCopyAttribute(
            descriptor as platform.CoreText.CTFontDescriptorRef?,
            kCTFontFamilyNameAttribute,
        ) ?: return null
        return cfStringToKString(family)
    }

    private fun cfStringToKString(reference: CFTypeRef): String? {
        val cfString = reference as CFStringRef
        val length = CFStringGetLength(cfString)
        if (length < 0L) return null
        if (length == 0L) return ""
        return memScoped {
            val bufferSize = length * 4L + 1L
            val buffer = allocArray<ByteVar>(bufferSize)
            if (CFStringGetCString(cfString, buffer, bufferSize, kCFStringEncodingUTF8)) {
                buffer.toKString()
            } else {
                null
            }
        }
    }
}
