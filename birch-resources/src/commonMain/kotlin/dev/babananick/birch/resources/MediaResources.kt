package dev.babananick.birch.resources

import androidx.compose.runtime.Composable
import androidx.compose.runtime.ProvidableCompositionLocal
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.remember
import dev.babananick.birch.core.image.ImageSource
import dev.babananick.birch.core.ui.Color
import dev.babananick.birch.core.ui.FontSource

/** Light/dark variants for a localized resource; [dark] falls back to [light]. */
public data class LightDarkResource<T>(
    public val light: T,
    public val dark: T? = null,
) {
    public fun forDarkMode(darkMode: Boolean): T = if (darkMode) dark ?: light else light
}

/** In-memory non-string resources. Generated/native resource packs can provide richer variants later. */
public data class ResourceMediaCatalog(
    /** key → light/dark ARGB color. */
    public val colors: Map<String, LightDarkResource<Color>> = emptyMap(),
    /** key → light/dark image source. */
    public val images: Map<String, LightDarkResource<ImageSource>> = emptyMap(),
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
 * Light/dark image resource. [ImageSource] variants are returned unchanged;
 * density-specific selection and renderer `PlatformHandle` support are separate.
 */
@Composable
public fun imageResource(resource: DrawableResource): ImageSource {
    val value = LocalResourceMediaCatalog.current.images[resource.key]
        ?: throw missingMediaResource("image", resource)
    return value.forDarkMode(currentResourceEnvironment().darkMode)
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
 * Remembered in-memory file bytes. Returns `null` when no payload is shipped.
 * A defensive snapshot is remembered; each call returns a defensive copy.
 * Source arrays are treated as read-only. Suspend disk/resource reads aren't
 * part of this in-memory baseline.
 */
@Composable
public fun fileBytesResource(resource: FileResource): ByteArray? {
    val source = LocalResourceMediaCatalog.current.files[resource.key] ?: return null
    return remember(resource.key, source) { source.copyOf() }.copyOf()
}

private fun missingMediaResource(type: String, resource: BirchResource): IllegalStateException =
    IllegalStateException(
        "Missing localized $type resource '${resource.key}'" +
            resource.moduleAnchor.takeIf { it.isNotEmpty() }?.let { " in module '$it'" }.orEmpty(),
    )
