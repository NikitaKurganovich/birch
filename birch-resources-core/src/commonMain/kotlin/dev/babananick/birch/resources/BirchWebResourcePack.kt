package dev.babananick.birch.resources

private val WEB_CSS_COLOR_TOKEN_REGEX = Regex("[^a-z0-9]+")

/** Generated image metadata entry for a Web resource pack. */
public data class BirchWebImageEntry(
    public val url: String,
    public val darkUrl: String?,
    public val srcSet: String?,
    public val darkSrcSet: String?,
)

/** Generated font metadata entry for a Web resource pack. */
public data class BirchWebFontEntry(
    public val family: String,
    public val url: String,
)

/**
 * Compiled runtime base class for generated `<Res>Web` objects. Keeps handle
 * lookup and async-runtime registration compiled once in `:birch-resources-core`
 * instead of re-emitting it into every module's generated Kotlin source.
 */
public abstract class BirchWebResourcePack(
    private val moduleAnchor: String,
    private val fallbackLocale: String,
    public val inlinedLocales: Set<String>,
    public val asyncLocales: Set<String>,
    private val asyncLocaleChunkUrls: Map<String, String>,
    private val fileAssetUrls: Map<String, String>,
    private val imageEntries: Map<String, BirchWebImageEntry>,
    private val fontEntries: Map<String, BirchWebFontEntry>,
) {
    /**
     * Registers locale-chunk and file-asset URLs into [BirchAsyncResources].
     * Idempotent; call once during web bootstrap before first resolution.
     */
    public fun registerRuntimeResources() {
        BirchAsyncResources.markInlinedLocales(inlinedLocales)
        BirchAsyncResources.registerLocaleChunkUrls(moduleAnchor, asyncLocaleChunkUrls, fallbackLocale)
        BirchAsyncResources.registerFileUrls(moduleAnchor, fileAssetUrls)
    }

    /** CSS custom property (`var(--res-color-<name>)`) for a color resource. */
    public fun cssVar(color: ColorResource): String =
        "var(--res-color-" + color.key.lowercase().replace(WEB_CSS_COLOR_TOKEN_REGEX, "-").trim('-') + ")"

    /** Light-mode asset URL for an image resource. */
    public fun url(image: DrawableResource): String = imageEntries.getValue(image.key).url

    /** Dark-mode asset URL, or `null` when no `-night` variant shipped. */
    public fun darkUrl(image: DrawableResource): String? = imageEntries.getValue(image.key).darkUrl

    /** Light-mode `srcSet` for density variants (`... 1x, ... 2x`), or `null`. */
    public fun srcSet(image: DrawableResource): String? = imageEntries.getValue(image.key).srcSet

    /** Dark-mode `srcSet` for density variants, or `null` when no dark densities shipped. */
    public fun darkSrcSet(image: DrawableResource): String? = imageEntries.getValue(image.key).darkSrcSet

    /** Theme-selectable `srcSet`: dark set in dark mode when a dark asset exists, else the light set. */
    public fun srcSet(image: DrawableResource, darkMode: Boolean): String? {
        val entry = imageEntries.getValue(image.key)
        return if (darkMode && entry.darkUrl != null) entry.darkSrcSet else entry.srcSet
    }

    /** `@font-face` family name matching the emitted stylesheet. */
    public fun fontFamily(font: FontResource): String = fontEntries.getValue(font.key).family

    /** Font asset URL. */
    public fun url(font: FontResource): String = fontEntries.getValue(font.key).url

    /** Raw file asset URL. */
    public fun url(file: FileResource): String = fileAssetUrls.getValue(file.key)

    /** Fetches and installs the async locale chunk for [tag] (no-op when inlined/loaded). */
    public suspend fun preloadLocale(tag: String): Unit = BirchAsyncResources.preloadLocale(tag)
}
