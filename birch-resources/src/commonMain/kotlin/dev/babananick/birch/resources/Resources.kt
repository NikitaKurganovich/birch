package dev.babananick.birch.resources

import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.ProvidableCompositionLocal
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.getValue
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
    compositionLocalOf { ResourceCatalog.Empty }

/** What [stringResource], [pluralStringResource] and [stringArrayResource] do when nothing matches. */
public enum class ResourceMissingPolicy {
    /** Throw during composition (default; surfaces gaps loudly in development and tests). */
    Strict,

    /**
     * Render the resource key and log once per missing key. Use in release
     * builds (via `CompositionLocalProvider`) so a missing translation cannot
     * take down the whole screen.
     */
    Lenient,
}

/** Overrides the missing-resource behavior for the composition (default [ResourceMissingPolicy.Strict]). */
public val LocalResourceMissingPolicy: ProvidableCompositionLocal<ResourceMissingPolicy> =
    compositionLocalOf { ResourceMissingPolicy.Strict }

private val loggedMissingResources = mutableSetOf<String>()

/** Returns the fallback rendering for a missing [resource] under [policy], logging once per key. */
private fun missingResourceFallback(
    policy: ResourceMissingPolicy,
    type: String,
    resource: BirchResource,
): String = when (policy) {
    ResourceMissingPolicy.Strict -> throw missingResourceException(type, resource)
    ResourceMissingPolicy.Lenient -> {
        if (resource.key !in loggedMissingResources) {
            loggedMissingResources += resource.key
            println(
                "Birch resources: missing localized $type resource '${resource.key}'" +
                    resource.moduleAnchor.takeIf { it.isNotEmpty() }?.let { " in module '$it'" }.orEmpty(),
            )
        }
        resource.key
    }
}

private fun missingResourceException(type: String, resource: BirchResource): IllegalStateException =
    IllegalStateException(
        "Missing localized $type resource '${resource.key}'" +
            resource.moduleAnchor.takeIf { it.isNotEmpty() }?.let { " in module '$it'" }.orEmpty(),
    )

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
 * [LocalResourceCatalog] merged with every locale chunk [BirchAsyncResources]
 * has installed so far. Reads track the async revision, so a composition that
 * resolves strings re-composes automatically once a pending
 * [BirchAsyncResources.preloadLocale] chunk lands.
 *
 * Inlined (compile-time) locales always come from [LocalResourceCatalog];
 * async chunk locales are disjoint from them by construction, so merging is a
 * lossless overlay.
 */
@Composable
public fun rememberMergedResourceCatalog(): ResourceCatalog {
    val asyncRevision by rememberAsyncRevision()
    val provided = LocalResourceCatalog.current
    return remember(provided, asyncRevision) { mergeAsyncCatalogs(provided) }
}

/**
 * Snapshot [State] of the async-locale revision. Reads subscribe the current
 * composition to locale-chunk installs; the listener is removed on disposal.
 */
@Composable
private fun rememberAsyncRevision(): androidx.compose.runtime.State<Long> {
    val state = remember { mutableStateOf(BirchAsyncResources.revision) }
    DisposableEffect(Unit) {
        val listener = { state.value = BirchAsyncResources.revision }
        val removeListener = BirchAsyncResources.addListener(listener)
        listener() // catch installs between the initial read and subscription
        onDispose(removeListener)
    }
    return state
}

private fun mergeAsyncCatalogs(provided: ResourceCatalog): ResourceCatalog {
    val loaded = BirchAsyncResources.loadedCatalogs()
    if (loaded.isEmpty()) return provided
    val strings = LinkedHashMap(provided.strings)
    val plurals = LinkedHashMap(provided.plurals)
    val stringArrays = LinkedHashMap(provided.stringArrays)
    val moduleFallbacks = LinkedHashMap(provided.moduleFallbacks)
    for (chunk in loaded.values) {
        for ((key, translations) in chunk.strings) {
            strings[key] = (strings[key] ?: emptyMap()) + translations
        }
        for ((key, translations) in chunk.plurals) {
            plurals[key] = (plurals[key] ?: emptyMap()) + translations
        }
        for ((key, items) in chunk.stringArrays) {
            stringArrays[key] = (stringArrays[key] ?: emptyMap()) + items
        }
        for ((anchor, fallback) in chunk.moduleFallbacks) {
            if (anchor !in moduleFallbacks) moduleFallbacks[anchor] = fallback
        }
    }
    // The inlined catalog owns the default fallback locale: async chunks ship
    // exactly one locale each and must not redefine the base translations.
    // Per-module fallbacks restored above keep independently generated modules
    // resolving against their own base locale.
    return ResourceCatalog(
        strings = strings,
        plurals = plurals,
        stringArrays = stringArrays,
        fallbackLocale = provided.fallbackLocale,
        moduleFallbacks = moduleFallbacks,
    )
}

/**
 * Open-target localized string. [resource] key is looked up in
 * [rememberMergedResourceCatalog] (inlined catalog + installed async locale
 * chunks); selected template formatting uses canonical Birch placeholders.
 * Throws [IllegalStateException] when no matching resource is shipped, or
 * [IllegalArgumentException] for placeholder errors.
 *
 * Deliberately **not** `@BirchComposable`; works in pure Birch, BirchView,
 * ComposeView interop, previews, and tests. Call sites can also use generated
 * typed formatters later; this baseline accepts runtime `args`.
 */
@Composable
public fun stringResource(resource: StringResource, vararg args: Any?): String {
    val environment = currentResourceEnvironment()
    val catalog = rememberMergedResourceCatalog()
    val policy = LocalResourceMissingPolicy.current
    val translations = catalog.stringTranslations(resource)
        ?: return missingResourceFallback(policy, "string", resource)
    return resolveString(
        translations,
        environment,
        args.toList(),
        fallbackLocale = catalog.fallbackLocaleFor(resource.moduleAnchor),
    ) ?: return missingResourceFallback(policy, "string", resource)
}

/** Open-target localized plural. [quantity] isn't implicitly added to [args]. */
@Composable
public fun pluralStringResource(
    resource: PluralResource,
    quantity: Int,
    vararg args: Any?,
): String {
    val environment = currentResourceEnvironment()
    val catalog = rememberMergedResourceCatalog()
    val policy = LocalResourceMissingPolicy.current
    val translations = catalog.pluralTranslations(resource)
        ?: return missingResourceFallback(policy, "plural", resource)
    return resolvePlural(
        translations = translations,
        quantity = quantity,
        environment = environment,
        args = args.toList(),
        fallbackLocale = catalog.fallbackLocaleFor(resource.moduleAnchor),
    ) ?: return missingResourceFallback(policy, "plural", resource)
}

/** Open-target localized string array. */
@Composable
public fun stringArrayResource(resource: StringArrayResource): List<String> {
    val environment = currentResourceEnvironment()
    val catalog = rememberMergedResourceCatalog()
    val policy = LocalResourceMissingPolicy.current
    val translations = catalog.stringArrayTranslations(resource)
        ?: return listOf(missingResourceFallback(policy, "string-array", resource))
    return resolveStringArray(
        translations,
        environment,
        fallbackLocale = catalog.fallbackLocaleFor(resource.moduleAnchor),
    ) ?: listOf(missingResourceFallback(policy, "string-array", resource))
}
