@file:OptIn(kotlin.concurrent.atomics.ExperimentalAtomicApi::class)

package dev.babananick.birch.resources

import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.ProvidableCompositionLocal
import androidx.compose.runtime.State
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import dev.babananick.birch.core.style.DeviceTheme
import dev.babananick.birch.core.style.LocalDeviceLocale
import dev.babananick.birch.core.style.LocalDeviceTheme
import kotlin.concurrent.atomics.AtomicBoolean
import kotlin.concurrent.atomics.AtomicInt
import kotlin.concurrent.atomics.AtomicLong
import kotlin.concurrent.atomics.AtomicReference
import kotlin.concurrent.atomics.incrementAndFetch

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

private const val MAX_LOGGED_MISSING_RESOURCES = 512

private val loggedMissingResources = AtomicReference<Set<String>>(emptySet())

internal fun resetMissingResourceLog() {
    loggedMissingResources.store(emptySet())
}

/** Returns the fallback rendering for a missing [resource] under [policy], logging once per key. */
private fun missingResourceFallback(
    policy: ResourceMissingPolicy,
    type: String,
    resource: BirchResource,
): String = when (policy) {
    ResourceMissingPolicy.Strict -> throw missingResourceException(type, resource)
    ResourceMissingPolicy.Lenient -> {
        val logKey = "$type:${resource.moduleAnchor}:${resource.key}"
        var shouldLog = false
        while (true) {
            val current = loggedMissingResources.load()
            if (logKey in current) break
            if (current.size >= MAX_LOGGED_MISSING_RESOURCES) {
                break
            }
            if (loggedMissingResources.compareAndSet(current, current + logKey)) {
                shouldLog = true
                break
            }
        }
        if (shouldLog) {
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

@Composable
private fun currentLocaleTags(): List<String> {
    LocalResourceEnvironment.current?.let { return it.localeTags }
    return LocalDeviceLocale.current.preferredTags.ifEmpty { listOf("en") }
}

@Composable
internal fun currentDarkMode(): Boolean {
    LocalResourceEnvironment.current?.let { return it.darkMode }
    return LocalDeviceTheme.current == DeviceTheme.Dark
}

@Composable
internal fun currentDensityScale(): Float {
    LocalResourceEnvironment.current?.let { return it.densityScale }
    return LocalResourceDensityScale.current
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

private object AsyncRevisionBridge {
    private val generation = AtomicLong(0L)
    private val lastObservedRevision = AtomicLong(BirchAsyncResources.revision)
    val state = mutableLongStateOf(0L)
    private val subscriberCount = AtomicInt(0)
    private val removeListener = AtomicReference<(() -> Unit)?>(null)
    private val listener: () -> Unit = {
        lastObservedRevision.store(BirchAsyncResources.revision)
        state.longValue = generation.incrementAndFetch()
    }

    fun subscribe(): () -> Unit {
        subscriberCount.incrementAndFetch()
        val remover = BirchAsyncResources.addListener(listener)
        removeListener.store(remover)
        val currentRevision = BirchAsyncResources.revision
        val previousRevision = lastObservedRevision.exchange(currentRevision)
        if (currentRevision != 0L && currentRevision != previousRevision) {
            state.longValue = generation.incrementAndFetch()
        }
        if (subscriberCount.load() == 0) {
            removeListener.exchange(null)?.invoke()
        }
        val disposed = AtomicBoolean(false)
        return {
            if (disposed.compareAndSet(false, true)) {
                if (subscriberCount.addAndFetch(-1) == 0) {
                    removeListener.exchange(null)?.invoke()
                }
            }
        }
    }
}

/**
 * Snapshot [State] of the async-locale revision. Reads subscribe the current
 * composition to locale-chunk installs; a single process-wide listener is
 * shared across all active subscribers and removed when the last subscriber disposes.
 */
@Composable
private fun rememberAsyncRevision(): State<Long> {
    DisposableEffect(Unit) {
        val unsubscribe = AsyncRevisionBridge.subscribe()
        onDispose(unsubscribe)
    }
    return AsyncRevisionBridge.state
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

private inline fun <V> lookupMergedTranslations(
    provided: ResourceCatalog,
    loaded: Map<String, ResourceCatalog>,
    moduleAnchor: String,
    crossinline extract: (ResourceCatalog) -> Map<String, V>?,
): Pair<Map<String, V>?, String> {
    val base = extract(provided)
    if (loaded.isEmpty()) {
        return base to provided.fallbackLocaleFor(moduleAnchor)
    }
    var merged: LinkedHashMap<String, V>? = null
    var moduleFallback: String? = provided.moduleFallbacks[moduleAnchor]
    for (chunk in loaded.values) {
        val chunkMap = extract(chunk)
        if (chunkMap != null) {
            val target = merged ?: LinkedHashMap<String, V>(base?.size ?: chunkMap.size).also {
                if (base != null) it.putAll(base)
                merged = it
            }
            target.putAll(chunkMap)
        }
        if (moduleFallback == null) {
            moduleFallback = chunk.moduleFallbacks[moduleAnchor]
        }
    }
    val translations = merged ?: base
    val fallbackLocale = moduleFallback ?: provided.fallbackLocale
    return translations to fallbackLocale
}

/**
 * Open-target localized string. [resource] key is looked up in
 * [LocalResourceCatalog] plus any installed async locale chunks; selected
 * template formatting uses canonical Birch placeholders.
 * Throws [IllegalStateException] when no matching resource is shipped, or
 * [IllegalArgumentException] for placeholder errors.
 *
 * Deliberately **not** `@BirchComposable`; works in pure Birch, BirchView,
 * ComposeView interop, previews, and tests. Call sites can also use generated
 * typed formatters later; this baseline accepts runtime `args`.
 */
@Composable
public fun stringResource(resource: StringResource, vararg args: Any?): String {
    val environment = ResourceEnvironment(localeTags = currentLocaleTags())
    rememberAsyncRevision().value
    val provided = LocalResourceCatalog.current
    val policy = LocalResourceMissingPolicy.current
    val (translations, fallbackLocale) = lookupMergedTranslations(
        provided = provided,
        loaded = BirchAsyncResources.loadedCatalogs(),
        moduleAnchor = resource.moduleAnchor,
    ) { it.stringTranslations(resource) }
    if (translations == null) {
        return missingResourceFallback(policy, "string", resource)
    }
    return resolveString(
        translations,
        environment,
        args.toList(),
        fallbackLocale = fallbackLocale,
    ) ?: return missingResourceFallback(policy, "string", resource)
}

/** Open-target localized plural. [quantity] isn't implicitly added to [args]. */
@Composable
public fun pluralStringResource(
    resource: PluralResource,
    quantity: Int,
    vararg args: Any?,
): String {
    val environment = ResourceEnvironment(localeTags = currentLocaleTags())
    rememberAsyncRevision().value
    val provided = LocalResourceCatalog.current
    val policy = LocalResourceMissingPolicy.current
    val (translations, fallbackLocale) = lookupMergedTranslations(
        provided = provided,
        loaded = BirchAsyncResources.loadedCatalogs(),
        moduleAnchor = resource.moduleAnchor,
    ) { it.pluralTranslations(resource) }
    if (translations == null) {
        return missingResourceFallback(policy, "plural", resource)
    }
    return resolvePlural(
        translations = translations,
        quantity = quantity,
        environment = environment,
        args = args.toList(),
        fallbackLocale = fallbackLocale,
    ) ?: return missingResourceFallback(policy, "plural", resource)
}

/** Open-target localized string array. */
@Composable
public fun stringArrayResource(resource: StringArrayResource): List<String> {
    val environment = ResourceEnvironment(localeTags = currentLocaleTags())
    rememberAsyncRevision().value
    val provided = LocalResourceCatalog.current
    val policy = LocalResourceMissingPolicy.current
    val (translations, fallbackLocale) = lookupMergedTranslations(
        provided = provided,
        loaded = BirchAsyncResources.loadedCatalogs(),
        moduleAnchor = resource.moduleAnchor,
    ) { it.stringArrayTranslations(resource) }
    if (translations == null) {
        return listOf(missingResourceFallback(policy, "string-array", resource))
    }
    return resolveStringArray(
        translations,
        environment,
        fallbackLocale = fallbackLocale,
    ) ?: listOf(missingResourceFallback(policy, "string-array", resource))
}
