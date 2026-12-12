package dev.babananick.birch.resources

/**
 * Resource descriptors. Every resource carries a stable [key] and a
 * [moduleAnchor] identifying which module/pack provided it; generated code
 * (Gradle plugin, later phases) fills per-target platform handles on top.
 */
public sealed interface BirchResource {
    /** Stable resource name (e.g. `welcome_message`), unique per [moduleAnchor]. */
    public val key: String

    /** Module / resource-pack anchor; empty for app-local resources. */
    public val moduleAnchor: String
}

/** Localizable string [key]; placeholders in the payload follow `%1$s` / `%1$d` / `%1$.2f` style. */
public data class StringResource(
    override val key: String,
    override val moduleAnchor: String = "",
) : BirchResource

/** Localizable plural [key]; quantity selects a [PluralCategory]; payload templates share [StringResource] placeholders. */
public data class PluralResource(
    override val key: String,
    override val moduleAnchor: String = "",
) : BirchResource

/** Localizable string-array [key]. */
public data class StringArrayResource(
    override val key: String,
    override val moduleAnchor: String = "",
) : BirchResource

/** Color [key] with light/dark variants resolved against [ResourceEnvironment.darkMode]. */
public data class ColorResource(
    override val key: String,
    override val moduleAnchor: String = "",
) : BirchResource

/** Image/drawable [key] with light/dark + density variants resolved against [ResourceEnvironment]. */
public data class DrawableResource(
    override val key: String,
    override val moduleAnchor: String = "",
) : BirchResource

/** Font [key]. */
public data class FontResource(
    override val key: String,
    override val moduleAnchor: String = "",
) : BirchResource

/** Raw file [key] with a preserved relative subpath. */
public data class FileResource(
    override val key: String,
    override val moduleAnchor: String = "",
) : BirchResource

/**
 * Everything resource resolution needs beyond the key: BCP-47 [localeTags]
 * in OS priority order, [darkMode], and [densityScale] (screen density /
 * `@1x` = 1.0, `@2x` = 2.0, `@3x` = 3.0). Overridable per composition in
 * `:birch-resources`; previews/tests construct one directly.
 */
public data class ResourceEnvironment(
    public val localeTags: List<String> = listOf("en"),
    public val darkMode: Boolean = false,
    public val densityScale: Float = 1f,
)

/**
 * In-memory localized resources keyed by stable resource name. Values are
 * per-locale payloads; generated resource packs can populate this shape or
 * back the higher-level APIs with their own native handles. [moduleAnchor]
 * on descriptors selects among generated packs in generated integrations;
 * this in-memory catalog is keyed by resource key.
 */
public data class ResourceCatalog(
    /** key → locale tag → template. */
    public val strings: Map<String, Map<String, String>> = emptyMap(),
    /** key → locale tag → plural-category → template. */
    public val plurals: Map<String, Map<String, Map<PluralCategory, String>>> = emptyMap(),
    /** key → locale tag → array items. */
    public val stringArrays: Map<String, Map<String, List<String>>> = emptyMap(),
    /**
     * BCP-47 tag of the base (fallback) translations shipped in this catalog,
     * used as the last-resort locale when no translation matches. Generated
     * packs emit `birchResources.fallbackLocale` here; hand-built catalogs
     * default to `"en"`.
     */
    public val fallbackLocale: String = "en",
) {
    public companion object { public val Empty: ResourceCatalog = ResourceCatalog() }
}
