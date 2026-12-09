package dev.babananick.birch.resources

import androidx.compose.runtime.Composable
import androidx.compose.runtime.ProvidableCompositionLocal
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.staticCompositionLocalOf
import dev.babananick.birch.core.style.DeviceTheme
import dev.babananick.birch.core.style.LocalDeviceLocale
import dev.babananick.birch.core.style.LocalDeviceTheme

/**
 * Explicitly overrides [ResourceEnvironment]. When `null`, resource helpers
 * derive locale + dark mode from Birch's [LocalDeviceLocale] / [LocalDeviceTheme],
 * and density from [LocalResourceDensityScale]. Any non-null value wins as a
 * whole; provide a complete [ResourceEnvironment].
 *
 * ```kotlin
 * CompositionLocalProvider(LocalResourceEnvironment provides ResourceEnvironment(listOf("fr-CA"))) { ... }
 * ```
 */
public val LocalResourceEnvironment: ProvidableCompositionLocal<ResourceEnvironment?> =
    compositionLocalOf { null }

/** Host screen-density scale (`@1x` = `1`, `@2x` = `2`, `@3x` = `3`). */
public val LocalResourceDensityScale: ProvidableCompositionLocal<Float> =
    compositionLocalOf { 1f }

/** In-memory localized resources consumed by [stringResource], [pluralStringResource], [stringArrayResource]. */
public val LocalResourceCatalog: ProvidableCompositionLocal<ResourceCatalog> =
    staticCompositionLocalOf { ResourceCatalog.Empty }

/** Effective [ResourceEnvironment]: explicit override or Birch device locals. */
@Composable
public fun currentResourceEnvironment(): ResourceEnvironment {
    LocalResourceEnvironment.current?.let { return it }
    val deviceTags = LocalDeviceLocale.current.preferredTags
    return ResourceEnvironment(
        localeTags = deviceTags.ifEmpty { listOf("en") },
        darkMode = LocalDeviceTheme.current == DeviceTheme.Dark,
        densityScale = LocalResourceDensityScale.current,
    )
}

/**
 * Open-target localized string. [resource] key is looked up in
 * [LocalResourceCatalog]; selected template formatting uses canonical Birch
 * placeholders. Throws [IllegalStateException] when no matching resource is
 * shipped, or [IllegalArgumentException] for placeholder errors.
 *
 * Deliberately **not** `@BirchComposable`; works in pure Birch, BirchView,
 * ComposeView interop, previews, and tests. Call sites can also use generated
 * typed formatters later; this baseline accepts runtime `args`.
 */
@Composable
public fun stringResource(resource: StringResource, vararg args: Any?): String {
    val environment = currentResourceEnvironment()
    val translations = LocalResourceCatalog.current.strings[resource.key] ?: throw missingResource("string", resource)
    return resolveString(translations, environment, args.toList(), fallbackLocale = DEFAULT_FALLBACK_LOCALE)
        ?: throw missingResource("string", resource)
}

/** Open-target localized plural. [quantity] isn't implicitly added to [args]. */
@Composable
public fun pluralStringResource(
    resource: PluralResource,
    quantity: Int,
    vararg args: Any?,
): String {
    val environment = currentResourceEnvironment()
    val translations = LocalResourceCatalog.current.plurals[resource.key] ?: throw missingResource("plural", resource)
    return resolvePlural(
        translations = translations,
        quantity = quantity,
        environment = environment,
        args = args.toList(),
        fallbackLocale = DEFAULT_FALLBACK_LOCALE,
    ) ?: throw missingResource("plural", resource)
}

/** Open-target localized string array. */
@Composable
public fun stringArrayResource(resource: StringArrayResource): List<String> {
    val environment = currentResourceEnvironment()
    val translations = LocalResourceCatalog.current.stringArrays[resource.key]
        ?: throw missingResource("string-array", resource)
    return resolveStringArray(translations, environment, fallbackLocale = DEFAULT_FALLBACK_LOCALE)
        ?: throw missingResource("string-array", resource)
}

private fun missingResource(type: String, resource: BirchResource): IllegalStateException =
    IllegalStateException(
        "Missing localized $type resource '${resource.key}'" +
            resource.moduleAnchor.takeIf { it.isNotEmpty() }?.let { " in module '$it'" }.orEmpty(),
    )

private const val DEFAULT_FALLBACK_LOCALE: String = "en"
