package dev.babananick.birch.resources

import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.ProvidableCompositionLocal
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import dev.babananick.birch.core.image.ImageSource
import dev.babananick.birch.core.ui.Color
import dev.babananick.birch.core.ui.FontSource
import kotlin.coroutines.cancellation.CancellationException

/** Light/dark variants for a localized resource; [dark] falls back to [light]. */
@Immutable
public data class LightDarkResource<T>(
    public val light: T,
    public val dark: T? = null,
) {
    public fun forDarkMode(darkMode: Boolean): T = if (darkMode) dark ?: light else light
}

/**
 * Density variants keyed by screen-density scale (`@1x` = `1`, `mdpi` = `1`,
 * `@2x` / `xhdpi` = `2`, `@3x` / `xxhdpi` = `3`, and so on).
 */
public typealias DensityImageVariants = Map<Float, ImageSource>

/** In-memory non-string resources. Generated/native resource packs can provide richer variants later. */
@Immutable
public data class ResourceMediaCatalog(
    /** key → light/dark ARGB color. */
    public val colors: Map<String, LightDarkResource<Color>> = emptyMap(),
    /** key → light/dark image source. */
    public val images: Map<String, LightDarkResource<ImageSource>> = emptyMap(),
    /** key → light/dark density-specific image sources. Takes precedence over [images]. */
    public val densityImages: Map<String, LightDarkResource<DensityImageVariants>> = emptyMap(),
    /** key → typeface. */
    public val fonts: Map<String, FontSource> = emptyMap(),
    /** key → raw encoded/plain file bytes; arrays are treated as read-only. */
    public val files: Map<String, ByteArray> = emptyMap(),
) {
    public fun colorFor(resource: ColorResource): LightDarkResource<Color>? =
        lookupAnchored(colors, resource)

    public fun imageFor(resource: DrawableResource): LightDarkResource<ImageSource>? =
        lookupAnchored(images, resource)

    public fun densityImagesFor(resource: DrawableResource): LightDarkResource<DensityImageVariants>? =
        lookupAnchored(densityImages, resource)

    public fun fontFor(resource: FontResource): FontSource? =
        lookupAnchored(fonts, resource)

    public fun fileFor(resource: FileResource): ByteArray? =
        lookupAnchored(files, resource)

    private fun <T> lookupAnchored(map: Map<String, T>, resource: BirchResource): T? {
        if (resource.moduleAnchor.isNotEmpty()) {
            map[resourceCatalogKey(resource.moduleAnchor, resource.key)]?.let { return it }
        }
        return map[resource.key]
    }

    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (other !is ResourceMediaCatalog) return false
        if (colors != other.colors) return false
        if (images != other.images) return false
        if (densityImages != other.densityImages) return false
        if (fonts != other.fonts) return false
        if (files.size != other.files.size) return false
        for ((key, value) in files) {
            val otherValue = other.files[key] ?: return false
            if (!value.contentEquals(otherValue)) return false
        }
        return true
    }

    override fun hashCode(): Int {
        var result = colors.hashCode()
        result = 31 * result + images.hashCode()
        result = 31 * result + densityImages.hashCode()
        result = 31 * result + fonts.hashCode()
        var filesHash = 0
        for ((key, value) in files) {
            filesHash += key.hashCode() xor value.contentHashCode()
        }
        result = 31 * result + filesHash
        return result
    }

    public companion object { public val Empty: ResourceMediaCatalog = ResourceMediaCatalog() }
}

/** Non-string localized resources; merge with [LocalResourceCatalog] for strings/plurals/arrays. */
public val LocalResourceMediaCatalog: ProvidableCompositionLocal<ResourceMediaCatalog> =
    staticCompositionLocalOf { ResourceMediaCatalog.Empty }

/** Light/dark color resource resolved against [currentDarkMode]. */
@Composable
public fun colorResource(resource: ColorResource): Color {
    val value = LocalResourceMediaCatalog.current.colorFor(resource)
        ?: throw missingMediaResource("color", resource)
    return value.forDarkMode(currentDarkMode())
}

/**
 * Light/dark image resource. Density-specific variants are selected against
 * [currentDensityScale] when shipped; otherwise the single
 * [ImageSource] is returned unchanged. Renderer `PlatformHandle` support is
 * independently optional.
 */
@Composable
public fun imageResource(resource: DrawableResource): ImageSource {
    val catalog = LocalResourceMediaCatalog.current
    catalog.densityImagesFor(resource)?.let { variants ->
        val darkMode = currentDarkMode()
        val densityScale = currentDensityScale()
        return selectDensityImage(variants.forDarkMode(darkMode), densityScale)
            ?: throw missingMediaResource("image", resource)
    }
    val value = catalog.imageFor(resource)
        ?: throw missingMediaResource("image", resource)
    return value.forDarkMode(currentDarkMode())
}

private fun selectDensityImage(variants: DensityImageVariants, densityScale: Float): ImageSource? {
    if (variants.isEmpty()) return null
    val requested = if (densityScale.isFinite() && densityScale > 0f) densityScale else 1f
    var bestAtOrAboveScale = Float.POSITIVE_INFINITY
    var bestAtOrAbove: ImageSource? = null
    var bestBelowScale = Float.NEGATIVE_INFINITY
    var bestBelow: ImageSource? = null
    for ((scale, source) in variants) {
        if (!scale.isFinite() || scale <= 0f) continue
        if (scale >= requested) {
            if (scale < bestAtOrAboveScale) {
                bestAtOrAboveScale = scale
                bestAtOrAbove = source
            }
        } else if (scale > bestBelowScale) {
            bestBelowScale = scale
            bestBelow = source
        }
    }
    return bestAtOrAbove ?: bestBelow
}

/**
 * Font resource. Returns [FontSource]; renderer support is independently
 * optional in this baseline. Birch's existing `FontFamily` remains supported.
 */
@Composable
public fun fontResource(resource: FontResource): FontSource =
    LocalResourceMediaCatalog.current.fontFor(resource)
        ?: throw missingMediaResource("font", resource)

/**
 * Remembered file bytes. In-memory payloads from [LocalResourceMediaCatalog]
 * win; otherwise [FileResource.readBytes] is read asynchronously and `null` is
 * returned when no payload is shipped or the read fails. Returns a remembered
 * defensive copy so callers stay isolated from catalog backing arrays while
 * keeping reference stability across unrelated recompositions; callers should
 * treat the returned array as read-only.
 */
private data class FileBytesState(
    val key: String,
    val moduleAnchor: String,
    val bytes: ByteArray?,
)

@Composable
public fun fileBytesResource(resource: FileResource): ByteArray? {
    val inMemory = LocalResourceMediaCatalog.current.fileFor(resource)
    if (inMemory != null) {
        return remember(resource.key, resource.moduleAnchor, inMemory) { inMemory.copyOf() }
    }
    val asyncState by produceState<FileBytesState?>(
        initialValue = null,
        resource.key,
        resource.moduleAnchor,
    ) {
        // Reset before loading: produceState keeps the previous value across key
        // changes, which briefly exposed the old resource's bytes under the new key.
        value = null
        val bytes = try {
            resource.readBytes()
        } catch (cancellation: CancellationException) {
            throw cancellation
        } catch (_: Throwable) {
            null
        }
        value = FileBytesState(resource.key, resource.moduleAnchor, bytes)
    }
    // produceState's retained state is only updated after the new producer runs;
    // gate it on the identity it was produced for so the first composition after
    // a key/anchor change cannot expose the previous resource's bytes.
    return asyncState
        ?.takeIf { it.key == resource.key && it.moduleAnchor == resource.moduleAnchor }
        ?.bytes
}

private fun missingMediaResource(type: String, resource: BirchResource): IllegalStateException =
    IllegalStateException(
        "Missing localized $type resource '${resource.key}'" +
            resource.moduleAnchor.takeIf { it.isNotEmpty() }?.let { " in module '$it'" }.orEmpty(),
    )
