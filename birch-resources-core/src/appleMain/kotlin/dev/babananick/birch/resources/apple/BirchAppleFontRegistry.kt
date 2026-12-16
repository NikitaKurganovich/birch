@file:OptIn(kotlinx.cinterop.ExperimentalForeignApi::class, kotlin.concurrent.atomics.ExperimentalAtomicApi::class)

package dev.babananick.birch.resources.apple

import dev.babananick.birch.resources.updateCompat
import kotlinx.cinterop.ByteVar
import kotlinx.cinterop.alloc
import kotlinx.cinterop.allocArray
import kotlinx.cinterop.memScoped
import kotlinx.cinterop.ptr
import kotlinx.cinterop.toKString
import kotlinx.cinterop.value
import kotlin.concurrent.atomics.AtomicReference
import platform.CoreFoundation.CFArrayGetCount
import platform.CoreFoundation.CFArrayGetValueAtIndex
import platform.CoreFoundation.CFErrorGetCode
import platform.CoreFoundation.CFErrorGetDomain
import platform.CoreFoundation.CFErrorRefVar
import platform.CoreFoundation.CFRelease
import platform.CoreFoundation.CFStringCompare
import platform.CoreFoundation.CFStringGetCString
import platform.CoreFoundation.CFStringGetLength
import platform.CoreFoundation.CFStringRef
import platform.CoreFoundation.CFTypeRef
import platform.CoreFoundation.CFURLRef
import platform.CoreFoundation.kCFCompareEqualTo
import platform.CoreFoundation.kCFStringEncodingUTF8
import platform.CoreText.CTFontDescriptorCopyAttribute
import platform.CoreText.CTFontManagerCreateFontDescriptorsFromURL
import platform.CoreText.CTFontManagerRegisterFontsForURL
import platform.CoreText.kCTFontManagerErrorAlreadyRegistered
import platform.CoreText.kCTFontManagerErrorDomain
import platform.CoreText.kCTFontManagerScopeProcess
import platform.CoreText.kCTFontNameAttribute
import platform.Foundation.CFBridgingRetain
import platform.Foundation.NSBundle
import platform.Foundation.NSURL

/**
 * CoreText font auto-registration for bundled font files (R5), replacing
 * ad-hoc font plumbing with one shared, idempotent, process-scoped registry
 * (CoreText cinterop, cleanly replacing the per-renderer font registration).
 *
 * Generated Apple packs register every font file staged under `fonts/`
 * inside `<bundleName>.bundle` via `CTFontManagerRegisterFontsForURL`
 * (`.process` scope), then discover the real font name from the font
 * descriptor (`kCTFontNameAttribute`, the full/PostScript font name) so
 * `UIFont(name:)`/`NSFont(fontName:)` and Swift's `Font.custom(...)`
 * resolve custom fonts natively — family names alone fail for multi-face
 * families.
 */
public object BirchAppleFontRegistry {

    /**
     * Registers [fontFiles] (`resource key → file name` staged under
     * [subdirectory] in [bundle]) and returns `key → discovered font name`.
     * Safe to call repeatedly; discovered entries are cached, and CoreText
     * registration itself is idempotent per URL.
     */
    public fun registerBundleFonts(
        bundle: NSBundle,
        subdirectory: String = "fonts",
        fontFiles: Map<String, String>,
    ): Map<String, String> {
        val bundleScope = bundle.bundleIdentifier ?: bundle.bundlePath
        val result = LinkedHashMap<String, String>(fontFiles.size)
        for ((key, fileName) in fontFiles) {
            val cacheKey = "$bundleScope:$key"
            val existing = families.load()[cacheKey]
            if (existing != null) {
                result[key] = existing
                continue
            }
            discoverFamily(bundle, subdirectory, fileName)?.let { family ->
                families.updateCompat { current -> if (cacheKey in current) current else current + (cacheKey to family) }
                result[key] = family
            }
        }
        return result
    }

    /** Already-discovered names; first registration wins per key. */
    private val families = AtomicReference<Map<String, String>>(emptyMap())

    private fun discoverFamily(bundle: NSBundle, subdirectory: String, fileName: String): String? {
        val baseName = fileName.substringBeforeLast('.')
        val extension = fileName.substringAfterLast('.', missingDelimiterValue = "")
        if (baseName.isEmpty() || extension.isEmpty()) return null
        val url = bundle.URLForResource(baseName, withExtension = extension, subdirectory = subdirectory) ?: return null
        return registerFontAndDiscoverFamily(url)
    }

    /** Registers one font file URL into the process and reads its font name. */
    public fun registerFontAndDiscoverFamily(url: NSURL): String? {
        // Toll-free bridging is not a Kotlin cast: `url as? CFURLRef` is always
        // null. Bridge explicitly; CFBridgingRetain hands us a +1 CF reference
        // we own and must release.
        val bridgedUrl = CFBridgingRetain(url) ?: return null
        val fontUrl = bridgedUrl as CFURLRef
        try {
            val registered = memScoped {
                val errorPtr = alloc<CFErrorRefVar>()
                val ok = CTFontManagerRegisterFontsForURL(fontUrl, kCTFontManagerScopeProcess, errorPtr.ptr)
                val err = errorPtr.value
                if (err != null) {
                    try {
                        val domain = CFErrorGetDomain(err)
                        val alreadyRegistered = domain != null &&
                            CFStringCompare(domain, kCTFontManagerErrorDomain, 0u) == kCFCompareEqualTo &&
                            CFErrorGetCode(err) == kCTFontManagerErrorAlreadyRegistered
                        ok || alreadyRegistered
                    } finally {
                        CFRelease(err)
                    }
                } else {
                    ok
                }
            }
            if (!registered) return null
            val descriptors = CTFontManagerCreateFontDescriptorsFromURL(fontUrl) ?: return null
            try {
                if (CFArrayGetCount(descriptors) <= 0L) return null
                val descriptor = CFArrayGetValueAtIndex(descriptors, 0) ?: return null
                val fontName = CTFontDescriptorCopyAttribute(
                    descriptor as platform.CoreText.CTFontDescriptorRef?,
                    kCTFontNameAttribute,
                ) ?: return null
                try {
                    return cfStringToKString(fontName)
                } finally {
                    CFRelease(fontName)
                }
            } finally {
                CFRelease(descriptors)
            }
        } finally {
            CFRelease(bridgedUrl)
        }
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
