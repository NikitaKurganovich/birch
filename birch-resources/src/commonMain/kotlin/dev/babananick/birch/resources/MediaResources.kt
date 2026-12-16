package dev.babananick.birch.resources

import androidx.compose.runtime.Composable
import androidx.compose.runtime.ProvidableCompositionLocal
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import dev.babananick.birch.core.image.ImageSource
import dev.babananick.birch.core.ui.Color
import dev.babananick.birch.core.ui.FontSource
import kotlin.coroutines.cancellation.CancellationException

/** Light/dark variants for a localized resource; [dark] falls back to [light]. */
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
    public companion object { public val Empty: ResourceMediaCatalog = ResourceMediaCatalog() }
}

/** Non-string localized resources; merge with [LocalResourceCatalog] for strings/plurals/arrays. */
public val LocalResourceMediaCatalog: ProvidableCompositionLocal<ResourceMediaCatalog> =
    compositionLocalOf { ResourceMediaCatalog.Empty }

/** Light/dark color resource resolved against [currentResourceEnvironment]. */
@Composable
public fun colorResource(resource: ColorResource): Color {
    val value = LocalResourceMediaCatalog.current.colors[resource.key]
        ?: throw missingMediaResource("color", resource)
    return value.forDarkMode(currentResourceEnvironment().darkMode)
}

/**
 * Light/dark image resource. Density-specific variants are selected against
 * [ResourceEnvironment.densityScale] when shipped; otherwise the single
 * [ImageSource] is returned unchanged. Renderer `PlatformHandle` support is
 * independently optional.
 */
@Composable
public fun imageResource(resource: DrawableResource): ImageSource {
    val environment = currentResourceEnvironment()
    val catalog = LocalResourceMediaCatalog.current
    catalog.densityImages[resource.key]?.let { variants ->
        return selectDensityImage(variants.forDarkMode(environment.darkMode), environment.densityScale)
            ?: throw missingMediaResource("image", resource)
    }
    val value = catalog.images[resource.key]
        ?: throw missingMediaResource("image", resource)
    return value.forDarkMode(environment.darkMode)
}

private fun selectDensityImage(variants: DensityImageVariants, densityScale: Float): ImageSource? {
    if (variants.isEmpty()) return null
    val requested = densityScale.takeIf { it.isFinite() && it > 0f } ?: 1f
    val atOrAbove = variants.keys.filter { it >= requested }.minOrNull()
    val selected = atOrAbove ?: variants.keys.max()
    return variants[selected]
}

/**
 * Font resource. Returns [FontSource]; renderer support is independently
 * optional in this baseline. Birch's existing `FontFamily` remains supported.
 */
@Composable
public fun fontResource(resource: FontResource): FontSource =
    LocalResourceMediaCatalog.current.fonts[resource.key]
        ?: throw missingMediaResource("font", resource)

/**
 * Remembered file bytes. In-memory payloads from [LocalResourceMediaCatalog]
 * win; otherwise [FileResource.readBytes] is read asynchronously and `null` is
 * returned when no payload is shipped or the read fails. Each call returns a
 * defensive copy, and source arrays are treated as read-only.
 */
private data class FileBytesState(
    val key: String,
    val moduleAnchor: String,
    val inMemory: ByteArray?,
    val bytes: ByteArray?,
)

@Composable
public fun fileBytesResource(resource: FileResource): ByteArray? {
    val inMemory = LocalResourceMediaCatalog.current.files[resource.key]
    val asyncState by produceState<FileBytesState?>(
        initialValue = null,
        resource.key,
        resource.moduleAnchor,
        inMemory,
    ) {
        // Reset before loading: produceState keeps the previous value across key
        // changes, which briefly exposed the old resource's bytes under the new key.
        value = null
        val bytes = if (inMemory != null) {
            null
        } else {
            try {
                resource.readBytes()
            } catch (cancellation: CancellationException) {
                throw cancellation
            } catch (_: Exception) {
                null
            }
        }
        value = FileBytesState(resource.key, resource.moduleAnchor, inMemory, bytes)
    }
    // produceState's retained state is only updated after the new producer runs;
    // gate it on the identity it was produced for so the first composition after
    // a key/anchor/in-memory change cannot expose the previous resource's bytes.
    val asyncBytes = asyncState
        ?.takeIf { it.key == resource.key && it.moduleAnchor == resource.moduleAnchor && it.inMemory === inMemory }
        ?.bytes
    val rememberedInMemory = remember(resource.key, inMemory) { inMemory?.copyOf() }
    return (if (inMemory != null) rememberedInMemory else asyncBytes)?.copyOf()
}

private fun missingMediaResource(type: String, resource: BirchResource): IllegalStateException =
    IllegalStateException(
        "Missing localized $type resource '${resource.key}'" +
            resource.moduleAnchor.takeIf { it.isNotEmpty() }?.let { " in module '$it'" }.orEmpty(),
    )
