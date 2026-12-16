@file:OptIn(kotlin.concurrent.atomics.ExperimentalAtomicApi::class)

package dev.babananick.birch.resources

import kotlin.concurrent.atomics.AtomicLong
import kotlin.concurrent.atomics.AtomicReference
import kotlin.concurrent.atomics.incrementAndFetch
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive

/**
 * Process-wide registry backing the Web hybrid localization runtime (R4).
 *
 * Generated Web resource packs register two kinds of entries here:
 * - **Locale chunks**: `locales/<bcp47>.json` payloads for locales that were
 *   too large to inline into the compiled Kotlin/JS/Wasm lookup tables and the
 *   generated ESM facade. [preloadLocale] fetches and installs a chunk; the
 *   Compose helpers in `:birch-resources` observe [revision] and re-resolve
 *   strings once a chunk lands.
 * - **File payloads**: static asset URLs backing `FileResource.readBytes()`.
 *
 * The registry is dependency-light (stdlib + `kotlinx-coroutines-core` for the
 * shared-load gate): network access goes through the per-target
 * [fetchResourceBytes] backend and URL resolution through [resolveResourceUrl].
 * Non-Web targets compile this class fine but have no fetch backend, so
 * [preloadLocale] fails with a clear error there.
 *
 * All state lives in lock-free atomics (copy-on-write maps; installs are rare
 * and small), so synchronous readers — including Compose composition — never
 * suspend and never block.
 */
public object BirchAsyncResources {
    private val revisionCounter = AtomicLong(0L)
    private val listeners = AtomicReference<List<() -> Unit>>(emptyList())
    // Multiple modules may ship a chunk for the same locale, so registrations
    // are collected per tag instead of first-registration-wins. Each entry
    // remembers its module anchor and fallback locale so chunks parsed from
    // different modules stay isolated in the merged catalog.
    private val localeChunkRegistrations = AtomicReference<Map<String, List<ChunkRegistration>>>(emptyMap())
    // Loaded state is keyed by registration identity (module anchor + URL), not
    // by URL alone: two modules may share one physical chunk URL while each
    // needs its keys parsed under its own anchor.
    private val loadedChunkRegistrations = AtomicReference<Map<String, Set<ChunkRegistrationKey>>>(emptyMap())
    private val fileUrls = AtomicReference<Map<String, String>>(emptyMap())
    private val anchoredFileUrls = AtomicReference<Map<String, String>>(emptyMap())
    private val inlinedLocaleTags = AtomicReference<Set<String>>(emptySet())
    private val loadedCatalogs = AtomicReference<Map<String, ResourceCatalog>>(emptyMap())
    private val inFlight = AtomicReference<Map<String, CompletableDeferred<Unit>>>(emptyMap())
    private val assetBaseUrl = AtomicReference<String?>(null)

    /** Monotonic counter bumped every time a locale chunk is installed. */
    public val revision: Long
        get() = revisionCounter.load()

    /**
     * Registers relative asset URLs for async locale chunks (`tag → url`).
     * Called by generated Web packs; safe to call repeatedly and to merge
     * across modules. URLs accumulate per tag so several modules can ship a
     * chunk for the same locale; a duplicate URL for a tag is ignored.
     */
    public fun registerLocaleChunkUrls(urls: Map<String, String>) {
        registerLocaleChunkUrls(moduleAnchor = "", urls = urls, fallbackLocale = null)
    }

    /**
     * Registers module-anchored relative asset URLs for async locale chunks.
     * Chunks are parsed and merged under [moduleAnchor] (with [fallbackLocale]
     * as that module's last-resort locale), so two modules shipping the same
     * locale/key keep independent translations. Blank anchors fall back to the
     * legacy unanchored registration.
     */
    public fun registerLocaleChunkUrls(
        moduleAnchor: String,
        urls: Map<String, String>,
        fallbackLocale: String? = null,
    ) {
        val anchor = moduleAnchor.trim()
        val fallback = fallbackLocale?.trim()?.takeIf { it.isNotEmpty() }
        localeChunkRegistrations.updateCompat { current ->
            val merged = LinkedHashMap(current)
            for ((rawTag, url) in urls) {
                if (rawTag.isBlank() || url.isBlank()) continue
                val tag = normalizeLocaleTag(rawTag) ?: rawTag.trim()
                val existing = merged[tag].orEmpty()
                if (existing.none { it.moduleAnchor == anchor && it.url == url }) {
                    merged[tag] = existing + ChunkRegistration(anchor, url, fallback)
                }
            }
            merged
        }
    }

    /**
     * Registers static asset URLs backing `FileResource.readBytes()`
     * (`resource key → url`). First registration wins per key.
     */
    public fun registerFileUrls(urls: Map<String, String>) {
        fileUrls.updateCompat { current ->
            val merged = LinkedHashMap(current)
            for ((key, url) in urls) {
                if (key.isNotBlank() && url.isNotBlank() && key !in merged) merged[key] = url
            }
            merged
        }
    }

    /**
     * Registers module-anchored static asset URLs backing
     * `FileResource.readBytes()` (`resource key → url`). Modules shipping the
     * same key register under distinct anchors instead of shadowing each other.
     */
    public fun registerFileUrls(moduleAnchor: String, urls: Map<String, String>) {
        val anchor = moduleAnchor.trim()
        if (anchor.isEmpty()) {
            registerFileUrls(urls)
            return
        }
        anchoredFileUrls.updateCompat { current ->
            val merged = LinkedHashMap(current)
            for ((key, url) in urls) {
                val composite = anchoredFileKey(anchor, key)
                if (key.isNotBlank() && url.isNotBlank() && composite !in merged) merged[composite] = url
            }
            merged
        }
    }

    private fun anchoredFileKey(moduleAnchor: String, key: String): String {
        val path = moduleAnchor.replace('.', '/').trim('/')
        return "$path\u0000$key"
    }

    private fun canonicalTag(tag: String): String = normalizeLocaleTag(tag) ?: tag.trim()

    /** Marks locales whose payloads are compiled into the Kotlin/JS tables. */
    public fun markInlinedLocales(tags: Collection<String>) {
        inlinedLocaleTags.updateCompat { current ->
            current + tags.filter { it.isNotBlank() }.map { canonicalTag(it) }
        }
    }

    /**
     * Overrides the base URL relative asset URLs resolve against. Defaults to
     * the platform default (`document.baseURI` on Web, `null` elsewhere).
     */
    public fun setAssetBaseUrl(base: String?) {
        assetBaseUrl.store(base)
    }

    /** Registered chunk URL for [tag] (the first one registered), or `null`. */
    public fun localeChunkUrl(tag: String): String? =
        localeChunkRegistrations.load()[canonicalTag(tag)]?.firstOrNull()?.url

    /** Every registered chunk URL for [tag] across modules (empty when unknown). */
    public fun localeChunkUrls(tag: String): List<String> =
        localeChunkRegistrations.load()[canonicalTag(tag)].orEmpty().map { it.url }

    /** Registered asset URL for a `FileResource` [key], or `null`. */
    public fun fileUrl(key: String): String? = fileUrls.load()[key]

    /** Anchored asset URL for [key] in [moduleAnchor], falling back to the unanchored registration. */
    public fun fileUrl(key: String, moduleAnchor: String): String? {
        val anchor = moduleAnchor.trim()
        if (anchor.isNotEmpty()) {
            anchoredFileUrls.load()[anchoredFileKey(anchor, key)]?.let { return it }
        }
        return fileUrl(key)
    }

    /** Locales with registered async chunks (may or may not be loaded yet). */
    public fun registeredLocaleTags(): Set<String> = localeChunkRegistrations.load().keys.toSet()

    /** Locales whose payloads are compiled into the binary (no chunk needed). */
    public fun inlinedLocales(): Set<String> = inlinedLocaleTags.load()

    /** Locales whose chunks have been fetched and installed. */
    public fun loadedLocaleTags(): Set<String> = loadedCatalogs.load().keys.toSet()

    public fun isLoaded(tag: String): Boolean = canonicalTag(tag) in loadedCatalogs.load()

    /** The installed catalog for [tag], or `null` when not loaded. */
    public fun loadedCatalog(tag: String): ResourceCatalog? = loadedCatalogs.load()[canonicalTag(tag)]

    /** Snapshot of every installed chunk catalog (keyed by locale tag). */
    public fun loadedCatalogs(): Map<String, ResourceCatalog> = loadedCatalogs.load()

    /**
     * Fetches and installs the locale chunk for [tag]. Idempotent: inlined and
     * already-loaded locales return immediately, and concurrent callers share
     * one in-flight fetch (joiners observe the same success or failure).
     * Throws [IllegalArgumentException] when no chunk is registered for [tag];
     * fetch and parse errors propagate as-is.
     */
    public suspend fun preloadLocale(tag: String) {
        require(tag.isNotBlank()) { "Locale tag must not be blank" }
        val normalizedTag = normalizeLocaleTag(tag) ?: tag.trim()
        while (true) {
            when (val claim = claimLocaleLoad(normalizedTag)) {
                LocaleLoad.NothingToDo -> return
                is LocaleLoad.JoinExisting -> {
                    try {
                        claim.deferred.await()
                    } catch (e: CancellationException) {
                        // Propagate when *this* caller is cancelled; retry when the
                        // shared load was abandoned by its claiming coroutine, so
                        // joiners never inherit an unrelated cancellation.
                        currentCoroutineContext().ensureActive()
                    }
                    // Recheck registrations added while the shared fetch was in flight.
                }
                is LocaleLoad.Claimed -> {
                    try {
                        var merged: ResourceCatalog? = null
                        for (registration in claim.registrations) {
                            val resolvedUrl = resolveResourceUrl(registration.url)
                            val bytes = fetchOverrideRef.load()?.invoke(resolvedUrl) ?: fetchResourceBytes(resolvedUrl)
                            val catalog = parseLocaleChunk(
                                tag = normalizedTag,
                                json = bytes.decodeToString(),
                                moduleAnchor = registration.moduleAnchor,
                                fallbackLocale = registration.fallbackLocale,
                            )
                            merged = merged?.let { mergeCatalog(it, catalog) } ?: catalog
                        }
                        markChunkRegistrationsLoaded(normalizedTag, claim.registrations)
                        installLoadedCatalog(normalizedTag, merged ?: ResourceCatalog.Empty)
                        // A resumed joiner may immediately claim a newly registered chunk.
                        clearClaim(normalizedTag, claim.deferred)
                        claim.deferred.complete(Unit)
                    } catch (cause: Throwable) {
                        // Remove our claim before waking joiners so they can
                        // immediately start a replacement load.
                        clearClaim(normalizedTag, claim.deferred)
                        if (cause is CancellationException) {
                            // The claiming coroutine was cancelled: cancel (not
                            // fail) the shared deferred so joiners retry instead
                            // of treating the abandonment as a load failure.
                            claim.deferred.cancel(cause)
                        } else {
                            claim.deferred.completeExceptionally(cause)
                        }
                        throw cause
                    }
                }
            }
        }
    }

    private fun clearClaim(tag: String, deferred: CompletableDeferred<Unit>) {
        inFlight.updateCompat { current ->
            if (current[tag] === deferred) current - tag else current
        }
    }

    private data class ChunkRegistration(
        val moduleAnchor: String,
        val url: String,
        val fallbackLocale: String?,
    ) {
        val key = ChunkRegistrationKey(moduleAnchor, url)
    }

    /** Identity of one loaded registration; a shared URL under another anchor is distinct. */
    private data class ChunkRegistrationKey(
        val moduleAnchor: String,
        val url: String,
    )

    private sealed interface LocaleLoad {
        data object NothingToDo : LocaleLoad
        data class JoinExisting(val deferred: CompletableDeferred<Unit>) : LocaleLoad
        data class Claimed(
            val deferred: CompletableDeferred<Unit>,
            val registrations: List<ChunkRegistration>,
        ) : LocaleLoad
    }

    private fun claimLocaleLoad(tag: String): LocaleLoad {
        val registered = localeChunkRegistrations.load()[tag].orEmpty()
        if (registered.isEmpty()) {
            if (tag !in inlinedLocaleTags.load() && tag !in loadedCatalogs.load()) {
                throw IllegalArgumentException(
                    "No async locale chunk is registered for '$tag'. Registered: ${localeChunkRegistrations.load().keys}; " +
                        "inlined: ${inlinedLocaleTags.load()}. Locale chunks are emitted by the Web resource exporter.",
                )
            }
            return LocaleLoad.NothingToDo
        }
        while (true) {
            val current = inFlight.load()
            current[tag]?.let { return LocaleLoad.JoinExisting(it) }
            val loaded = loadedChunkRegistrations.load()[tag].orEmpty()
            val pending = registered.filter { it.key !in loaded }
            if (pending.isEmpty()) return LocaleLoad.NothingToDo
            val deferred = CompletableDeferred<Unit>()
            if (inFlight.compareAndSet(current, current + (tag to deferred))) {
                return LocaleLoad.Claimed(deferred, pending)
            }
        }
    }

    private fun markChunkRegistrationsLoaded(tag: String, registrations: List<ChunkRegistration>) {
        loadedChunkRegistrations.updateCompat { current ->
            val keys = registrations.map { it.key }
            current + (tag to (current[tag].orEmpty() + keys))
        }
    }

    /** Merges same-locale chunk fragments from several modules. */
    private fun mergeCatalog(base: ResourceCatalog, extra: ResourceCatalog): ResourceCatalog {
        val strings = LinkedHashMap(base.strings)
        for ((key, translations) in extra.strings) {
            strings[key] = (strings[key] ?: emptyMap()) + translations
        }
        val plurals = LinkedHashMap(base.plurals)
        for ((key, translations) in extra.plurals) {
            plurals[key] = (plurals[key] ?: emptyMap()) + translations
        }
        val stringArrays = LinkedHashMap(base.stringArrays)
        for ((key, items) in extra.stringArrays) {
            stringArrays[key] = (stringArrays[key] ?: emptyMap()) + items
        }
        val moduleFallbacks = LinkedHashMap(base.moduleFallbacks)
        for ((anchor, fallback) in extra.moduleFallbacks) {
            if (anchor !in moduleFallbacks) moduleFallbacks[anchor] = fallback
        }
        return ResourceCatalog(
            strings = strings,
            plurals = plurals,
            stringArrays = stringArrays,
            fallbackLocale = base.fallbackLocale,
            moduleFallbacks = moduleFallbacks,
        )
    }

    /**
     * Installs [catalog] for [tag] without network access. Multiple modules can
     * contribute fragments for the same locale, so an existing catalog is
     * merged rather than ignored. Bumps [revision] and notifies listeners when
     * the merge actually adds entries.
     */
    public fun installLoadedCatalog(tag: String, catalog: ResourceCatalog) {
        val changed = isTagNewlyInstalled(tag, catalog)
        if (changed) notifyRevisionChanged()
    }

    private fun isTagNewlyInstalled(tag: String, catalog: ResourceCatalog): Boolean {
        var changed = false
        loadedCatalogs.updateCompat { current ->
            val existing = current[tag]
            if (existing == null) {
                changed = true
                current + (tag to catalog)
            } else {
                val merged = mergeCatalog(existing, catalog)
                if (merged != existing) {
                    changed = true
                    current + (tag to merged)
                } else {
                    current
                }
            }
        }
        return changed
    }

    /**
     * Registers [listener] invoked after every revision change. Returns a
     * removal handle; call it to unsubscribe (Compose readers do this on
     * disposal).
     */
    public fun addListener(listener: () -> Unit): () -> Unit {
        if (listeners.load().none { it === listener }) {
            listeners.updateCompat { current ->
                if (current.any { it === listener }) current else current + listener
            }
        }
        return {
            if (listeners.load().any { it === listener }) {
                listeners.updateCompat { current -> current.filter { it !== listener } }
            }
        }
    }

    /** Test hook: clears every registration and listener; resets [revision]. */
    public fun reset() {
        localeChunkRegistrations.store(emptyMap())
        loadedChunkRegistrations.store(emptyMap())
        fileUrls.store(emptyMap())
        anchoredFileUrls.store(emptyMap())
        inlinedLocaleTags.store(emptySet())
        loadedCatalogs.store(emptyMap())
        inFlight.store(emptyMap())
        assetBaseUrl.store(null)
        fetchOverrideRef.store(null)
        revisionCounter.store(0L)
        listeners.store(emptyList())
    }

    /** Internal accessor for the per-target URL resolver (see [resolveResourceUrl]). */
    internal fun currentAssetBaseUrl(): String? = assetBaseUrl.load()

    private val fetchOverrideRef = AtomicReference<(suspend (String) -> ByteArray)?>(null)

    /** Test hook: overrides the fetch backend (URL → bytes) for deterministic tests. */
    internal var fetchOverride: (suspend (String) -> ByteArray)?
        get() = fetchOverrideRef.load()
        set(value) {
            fetchOverrideRef.store(value)
        }

    private fun notifyRevisionChanged() {
        revisionCounter.incrementAndFetch()
        // Notify outside any lock so listeners may call back into the registry.
        for (listener in listeners.load()) {
            try {
                listener()
            } catch (e: CancellationException) {
                throw e
            } catch (_: Throwable) {
                // A broken listener must not break resource loading.
            }
        }
    }

    /**
     * Parses one emitted locale chunk into a [ResourceCatalog] fragment for
     * [tag]. Chunk shape mirrors the emitter:
     * `{"strings":{key:template},"plurals":{key:{category:template}},"stringArrays":{key:[items]}}`.
     */
    private fun parseLocaleChunk(
        tag: String,
        json: String,
        moduleAnchor: String = "",
        fallbackLocale: String? = null,
    ): ResourceCatalog {
        val root = try {
            parseJson(json)
        } catch (e: IllegalArgumentException) {
            throw IllegalArgumentException("Locale chunk for '$tag' is not valid JSON: ${e.message}", e)
        }
        val members = root.asObjectOrNull()
            ?: throw IllegalArgumentException("Locale chunk for '$tag' must be a JSON object")

        val strings = LinkedHashMap<String, Map<String, String>>()
        members["strings"]?.let { stringsSection ->
            val stringsObj = stringsSection.asObjectOrNull()
                ?: throw IllegalArgumentException("Locale chunk '$tag' strings must be a JSON object")
            for ((key, value) in stringsObj) {
                val template = value.asStringOrNull()
                    ?: throw IllegalArgumentException("Locale chunk '$tag' strings.$key must be a string")
                strings[resourceCatalogKey(moduleAnchor, key)] = mapOf(tag to template)
            }
        }

        val plurals = LinkedHashMap<String, Map<String, Map<PluralCategory, String>>>()
        members["plurals"]?.let { pluralsSection ->
            val pluralsObj = pluralsSection.asObjectOrNull()
                ?: throw IllegalArgumentException("Locale chunk '$tag' plurals must be a JSON object")
            for ((key, value) in pluralsObj) {
                val categoryObj = value.asObjectOrNull()
                    ?: throw IllegalArgumentException("Locale chunk '$tag' plurals.$key must be a JSON object")
                val categories = LinkedHashMap<PluralCategory, String>()
                for ((categoryName, templateValue) in categoryObj) {
                    val category = pluralCategoryFromName(categoryName)
                        ?: throw IllegalArgumentException("Locale chunk '$tag' plurals.$key has unknown category '$categoryName'")
                    val template = templateValue.asStringOrNull()
                        ?: throw IllegalArgumentException("Locale chunk '$tag' plurals.$key.$categoryName must be a string")
                    categories[category] = template
                }
                plurals[resourceCatalogKey(moduleAnchor, key)] = mapOf(tag to categories)
            }
        }

        val stringArrays = LinkedHashMap<String, Map<String, List<String>>>()
        members["stringArrays"]?.let { arraysSection ->
            val arraysObj = arraysSection.asObjectOrNull()
                ?: throw IllegalArgumentException("Locale chunk '$tag' stringArrays must be a JSON object")
            for ((key, value) in arraysObj) {
                val itemsArr = value.asArrayOrNull()
                    ?: throw IllegalArgumentException("Locale chunk '$tag' stringArrays.$key must be a JSON array")
                val items = itemsArr.map { item ->
                item.asStringOrNull()
                    ?: throw IllegalArgumentException("Locale chunk '$tag' stringArrays.$key must contain only strings")
            }
                stringArrays[resourceCatalogKey(moduleAnchor, key)] = mapOf(tag to items)
            }
        }

        val anchor = moduleAnchor.trim()
        val moduleFallbacks = if (anchor.isNotEmpty() && !fallbackLocale.isNullOrBlank()) {
            mapOf(anchor to fallbackLocale)
        } else {
            emptyMap()
        }
        return ResourceCatalog(
            strings = strings,
            plurals = plurals,
            stringArrays = stringArrays,
            fallbackLocale = fallbackLocale?.takeIf { it.isNotBlank() } ?: "en",
            moduleFallbacks = moduleFallbacks,
        )
    }

    private fun pluralCategoryFromName(name: String): PluralCategory? = when (name.lowercase()) {
        "zero" -> PluralCategory.Zero
        "one" -> PluralCategory.One
        "two" -> PluralCategory.Two
        "few" -> PluralCategory.Few
        "many" -> PluralCategory.Many
        "other" -> PluralCategory.Other
        else -> null
    }
}

/**
 * Fetch backend for the async runtime. Web targets use `fetch`; other targets
 * have no Web origin to fetch from and throw [UnsupportedOperationException].
 */
internal expect suspend fun fetchResourceBytes(url: String): ByteArray

/**
 * Resolves a registered (possibly relative) asset URL against the platform
 * asset base — `document.baseURI` on Web unless [BirchAsyncResources.setAssetBaseUrl]
 * overrode it; unchanged on other targets.
 */
internal expect fun resolveResourceUrl(url: String): String
