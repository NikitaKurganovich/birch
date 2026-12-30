@file:OptIn(kotlinx.cinterop.ExperimentalForeignApi::class)

package dev.babananick.birch.resources.apple

import dev.babananick.birch.resources.ColorResource
import dev.babananick.birch.resources.DrawableResource
import dev.babananick.birch.resources.FileResource
import dev.babananick.birch.resources.FontResource
import dev.babananick.birch.resources.StringResource
import dev.babananick.birch.resources.nativeFileReader
import kotlinx.cinterop.ByteVar
import kotlinx.cinterop.readBytes
import kotlinx.cinterop.reinterpret
import platform.Foundation.NSBundle
import platform.Foundation.NSData
import platform.Foundation.NSDictionary
import platform.Foundation.NSURL
import platform.Foundation.dataWithContentsOfFile
import platform.Foundation.dictionaryWithContentsOfFile

/**
 * Compiled runtime base class for generated `<Res>Apple` objects (iOS + macOS).
 * Keeps bundle discovery, localization, asset-name lookup, CoreText font
 * registration, and bundled raw-file reading compiled once in
 * `:birch-resources-core` instead of re-emitting it per module.
 */
public abstract class BirchAppleResourcePack(
    private val resourceBundleName: String,
    public val locales: Set<String>,
    private val imageAssetNames: Map<String, String>,
    private val colorAssetNames: Map<String, String>,
    private val fontFileNames: Map<String, String>,
) {
    /** Resource bundle located via the pure-Kotlin anchor (main → framework → previews). */
    public val bundle: NSBundle by lazy { BirchAppleBundleLocator.locate(resourceBundleName) }

    private var fileBackendRegistered = false

    init {
        registerFileBackend()
    }

    /** Localized template in the OS-preferred language (unformatted). */
    public fun localizedString(resource: StringResource): String =
        bundle.localizedStringForKey(resource.key, resource.key, "Localizable")

    /** Localized template in an explicit BCP-47 language (in-app language switcher). */
    public fun localizedString(resource: StringResource, languageTag: String): String? {
        val path = bundle.pathForResource(
            "Localizable",
            ofType = "strings",
            inDirectory = null,
            forLocalization = languageTag,
        ) ?: return null
        val strings = NSDictionary.dictionaryWithContentsOfFile(path) ?: return null
        return strings[resource.key] as? String
    }

    /** Asset-catalog image name (compiled `Assets.car` / `.imageset`). */
    public fun imageAssetName(image: DrawableResource): String =
        imageAssetNames[image.key] ?: image.key

    /** Asset-catalog color name (compiled `Assets.car` / `.colorset`). */
    public fun colorAssetName(color: ColorResource): String =
        colorAssetNames[color.key] ?: color.key

    /** Registers every bundled font into CoreText (idempotent); returns key → family name. */
    public fun registerFonts(): Map<String, String> =
        BirchAppleFontRegistry.registerBundleFonts(bundle, "fonts", fontFileNames)

    /** Discovered font family name for a bundled font, registering fonts on first use. */
    public fun fontFamily(font: FontResource): String? = registerFonts()[font.key]

    /** Bundled raw-file URL (`files/<subpath>`), or `null` when absent. */
    public fun fileUrl(file: FileResource): NSURL? {
        val dirPart = file.key.substringBeforeLast('/', missingDelimiterValue = "")
        val fileName = file.key.substringAfterLast('/')
        val subdirectory = if (dirPart.isEmpty()) "files" else "files/$dirPart"
        val base = fileName.substringBeforeLast('.', missingDelimiterValue = fileName)
        val extension = if ('.' in fileName) fileName.substringAfterLast('.') else null
        return bundle.URLForResource(base, withExtension = extension, subdirectory = subdirectory)
    }

    /**
     * Idempotently installs the bundle-backed file backend backing
     * `FileResource.readBytes()`. Runs on first access of the generated object;
     * host code that reads file resources before touching any other member
     * should call it explicitly at startup.
     */
    public fun registerFileBackend() {
        if (fileBackendRegistered) return
        fileBackendRegistered = true
        nativeFileReader { resource -> fileBytes(resource) }
    }

    private fun fileBytes(file: FileResource): ByteArray? {
        val url = fileUrl(file) ?: return null
        val path = url.path ?: return null
        val data = NSData.dataWithContentsOfFile(path) ?: return null
        val length = data.length.toInt()
        if (length == 0) return ByteArray(0)
        val source = data.bytes ?: return null
        return source.reinterpret<ByteVar>().readBytes(length)
    }
}
