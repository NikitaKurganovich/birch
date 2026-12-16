package dev.babananick.birch.resources.gradle

import dev.babananick.birch.resources.PlaceholderType
import dev.babananick.birch.resources.placeholderSignature
import java.nio.charset.StandardCharsets
import java.nio.file.Files
import java.nio.file.Path
import java.util.Locale

/**
 * Pure JVM Stage 2 Web emitter (`js(IR)` + `wasmJs`, R4). Produces the
 * `birch-resources/` distribution consumed by both Kotlin hosts and native
 * TypeScript/ESM hosts:
 *
 * - `birch-resources.css`: `--res-color-*` light/dark custom properties on
 *   `:root` (dark overrides under `@media (prefers-color-scheme: dark)`) and
 *   document-level `@font-face` declarations. The stylesheet must be linked
 *   from `document <head>` — never inside a Shadow DOM root, where browsers
 *   ignore `@font-face`.
 * - `images/`, `fonts/`, `files/`: static assets copied with clean names.
 * - `locales/<tag>.json`: async locale chunks for locales outside the hybrid
 *   inline policy (fetched by `preloadLocale()` on both the Kotlin and ESM
 *   side).
 * - `birch-resources.mjs` + `birch-resources.d.ts`: typed ESM/TypeScript
 *   facade (`BirchRes.strings.*`, `colors`, `images`, `fonts`, `files`,
 *   `preloadLocale`).
 * - `ResWeb.kt`: web-source-set Kotlin twin exposing the same handles
 *   (URLs, CSS vars, font families) and registering chunk/file URLs into
 *   [dev.babananick.birch.resources.BirchAsyncResources].
 */
internal object BirchWebResourcesEmitter {

    const val DISTRIBUTION_DIRECTORY = "birch-resources"
    const val STYLESHEET_NAME = "birch-resources.css"
    const val ESM_NAME = "birch-resources.mjs"
    const val TYPES_NAME = "birch-resources.d.ts"
    const val WEB_KOTLIN_FILE = "ResWeb.kt"

    data class WebOptions(
        val localizationMode: String,
        val inlineLocales: Set<String>,
        val inlineThresholdKb: Int,
        val emitTypeScriptFacade: Boolean,
    )

    data class HybridSplit(
        val inlinedLocales: Set<String>,
        val asyncLocales: Set<String>,
    )

    /**
     * Applies the hybrid localization policy. The base [fallbackLocale] is
     * always inlined (guaranteeing synchronous first-frame rendering), and
     * locales explicitly listed in [WebOptions.inlineLocales] always inline.
     * In `hybrid` mode a locale also inlines when its serialized payload is
     * at most [WebOptions.inlineThresholdKb] KiB.
     */
    fun hybridSplit(scan: BirchResourcesGenerator.ScanResult, options: WebOptions, fallbackLocale: String): HybridSplit {
        val explicit = options.inlineLocales
        val available = (
            scan.strings.values.flatMap { it.keys } +
                scan.plurals.values.flatMap { it.keys } +
                scan.stringArrays.values.flatMap { it.keys }
            ).toSet()
        return when (options.localizationMode) {
            "inline-all" -> HybridSplit(inlinedLocales = available, asyncLocales = emptySet())
            "async-all" -> HybridSplit(
                inlinedLocales = available.filter { it == fallbackLocale || it in explicit }.toSet(),
                asyncLocales = available.filter { it != fallbackLocale && it !in explicit }.toSet(),
            )
            else -> {
                val thresholdBytes = options.inlineThresholdKb * 1024L
                val inlined = available.filter { locale ->
                    locale == fallbackLocale || locale in explicit ||
                        localePayloadBytes(scan, locale) <= thresholdBytes
                }.toSet()
                HybridSplit(
                    inlinedLocales = inlined,
                    asyncLocales = available.filter { it !in inlined }.toSet(),
                )
            }
        }
    }

    /** Serialized JSON payload size for one locale (UTF-8 bytes). */
    fun localePayloadBytes(scan: BirchResourcesGenerator.ScanResult, locale: String): Long {
        val strings = localeStrings(scan, locale)
        val plurals = localePlurals(scan, locale)
        val stringArrays = localeStringArrays(scan, locale)
        if (strings.isEmpty() && plurals.isEmpty() && stringArrays.isEmpty()) return 0L
        val json = encodeChunkJson(strings, plurals, stringArrays)
        return json.toByteArray(StandardCharsets.UTF_8).size.toLong()
    }

    /**
     * Distribution directory for one module's file/chunk payloads. Mirrors the
     * JVM file backend layout (`birch-resources/<module package path>/...`) so
     * two modules shipping `locales/fr.json` or `files/onboarding.json` never
     * overwrite or shadow each other in a merged Web bundle.
     */
    fun modulePath(packageName: String): String =
        packageName.trim().replace('.', '/').trim('/').ifEmpty { "default" }

    fun writeDistribution(
        scan: BirchResourcesGenerator.ScanResult,
        options: WebOptions,
        fallbackLocale: String,
        resourceRoot: Path,
        outputRoot: Path,
        packageName: String,
    ): HybridSplit {
        val split = hybridSplit(scan, options, fallbackLocale)
        val distribution = outputRoot.resolve(DISTRIBUTION_DIRECTORY)
        val modules = distribution.resolve(modulePath(packageName))
        Files.createDirectories(distribution)

        writeCss(scan, distribution.resolve(STYLESHEET_NAME))
        copyImageAssets(scan, resourceRoot, distribution)
        copyFontAssets(scan, resourceRoot, distribution)
        copyFileAssets(scan, resourceRoot, modules)
        for (locale in split.asyncLocales.sorted()) {
            writeLocaleChunk(scan, locale, modules.resolve("locales").resolve("$locale.json"))
        }
        if (options.emitTypeScriptFacade) {
            writeEsmFacade(scan, split, fallbackLocale, packageName, distribution.resolve(ESM_NAME))
            writeTypeScriptFacade(scan, split, fallbackLocale, distribution.resolve(TYPES_NAME))
        }
        return split
    }

    fun writeWebKotlin(
        scan: BirchResourcesGenerator.ScanResult,
        split: HybridSplit,
        packageName: String,
        objectName: String,
        fallbackLocale: String,
        outputDirectory: Path,
        visibility: String = "public",
    ) {
        val source = generateWebKotlin(scan, split, packageName, objectName, fallbackLocale, visibility)
        Files.createDirectories(outputDirectory)
        Files.writeString(outputDirectory.resolve("${objectName}Web.kt"), source, StandardCharsets.UTF_8)
    }

    // ---------- CSS ----------

    fun buildCss(scan: BirchResourcesGenerator.ScanResult): String = buildString {
        // CSS has no `//` comments; strict consumers (cssnano, lightningcss)
        // drop everything after one.
        append("/* GENERATED by dev.babananick.birch.resources; DO NOT EDIT. */\n")
        append("/* Resource color contract: --res-color-<name> custom properties, light + dark. */\n")
        if (scan.colors.isEmpty() && scan.fonts.isEmpty()) {
            append("/* No color or font resources shipped. */\n")
            return@buildString
        }
        if (scan.colors.isNotEmpty()) {
            val seenTokens = mutableMapOf<String, String>()
            for (key in scan.colors.keys.sorted()) {
                val token = BirchResourceAssetScan.cssColorToken(key)
                val previous = seenTokens.put(token, key)
                require(previous == null) {
                    "Duplicate CSS color token '--res-color-$token' for keys '$previous' and '$key'."
                }
            }
            append(":root {\n")
            for (key in scan.colors.keys.sorted()) {
                append("  --res-color-").append(BirchResourceAssetScan.cssColorToken(key)).append(": ")
                    .append(cssColor(scan.colors.getValue(key).light)).append(";\n")
            }
            append("}\n")
            val darkOverrides = scan.colors.values.filter { it.dark != null }
            if (darkOverrides.isNotEmpty()) {
                append("@media (prefers-color-scheme: dark) {\n")
                append("  :root {\n")
                for (color in darkOverrides.sortedBy { it.key }) {
                    append("    --res-color-").append(BirchResourceAssetScan.cssColorToken(color.key)).append(": ")
                        .append(cssColor(color.dark.orEmpty())).append(";\n")
                }
                append("  }\n")
                append("}\n")
            }
        }
        for (font in scan.fonts.values.sortedBy { it.key }) {
            append("@font-face {\n")
            append("  font-family: ").append(cssQuotedFamily(fontCssFamily(font.key))).append(";\n")
            append("  src: url(\"fonts/").append(font.relativePath.substringAfterLast('/')).append("\") ")
                .append("format(\"").append(fontFormat(font.extension)).append("\");\n")
            append("  font-display: swap;\n")
            append("}\n")
        }
    }

    private fun writeCss(scan: BirchResourcesGenerator.ScanResult, output: Path) {
        Files.writeString(output, buildCss(scan), StandardCharsets.UTF_8)
    }

    /**
     * Converts a normalized Android color (`#rrggbb` or `#aarrggbb`) into CSS
     * `#rrggbb` / `#rrggbbaa`. Emitting `#aarrggbb` verbatim made CSS parse the
     * alpha channel as red and drop the real red channel.
     */
    fun cssColor(normalizedHex: String): String {
        val raw = normalizedHex.removePrefix("#")
        if (raw.length != 8) return normalizedHex
        val alpha = raw.substring(0, 2)
        val rgb = raw.substring(2)
        return if (alpha.equals("FF", ignoreCase = true)) "#$rgb" else "#$rgb$alpha"
    }

    /** `@font-face` / CSS `font-family` name for a font resource key. */
    fun fontCssFamily(key: String): String = key

    private fun fontFormat(extension: String): String = when (extension.lowercase(Locale.ROOT)) {
        "ttf" -> "truetype"
        "otf" -> "opentype"
        "woff" -> "woff"
        "woff2" -> "woff2"
        else -> "truetype"
    }

    private fun cssQuotedFamily(name: String): String =
        "\"" + name.replace("\\", "\\\\").replace("\"", "\\\"") + "\""

    // ---------- Assets ----------

    /** Distribution-relative URL for an image variant, e.g. `images/app_logo-dark-xhdpi.svg`. */
    fun imageUrl(variant: ImageVariant): String {
        val base = variant.relativePath.substringAfterLast('/').substringBeforeLast('.')
        val prefix = if (variant.dark) "images/night/" else "images/"
        val suffix = if (variant.density != null) "-${densityToken(variant.density)}" else ""
        return "$prefix$base$suffix.${variant.extension}"
    }

    private fun densityToken(density: Float): String = when (density) {
        1f -> "mdpi"
        1.5f -> "hdpi"
        2f -> "xhdpi"
        3f -> "xxhdpi"
        4f -> "xxxhdpi"
        else -> density.toString().replace('.', '_')
    }

    private fun universalVariant(asset: ImageAsset): ImageVariant =
        asset.variants.firstOrNull { it.density == null && !it.dark }
            ?: asset.variants.filter { !it.dark }.minByOrNull { it.density ?: Float.MAX_VALUE }
            ?: asset.variants.first()

    private fun darkVariant(asset: ImageAsset): ImageVariant? =
        asset.variants.firstOrNull { it.density == null && it.dark }
            ?: asset.variants.filter { it.dark }.minByOrNull { it.density ?: Float.MAX_VALUE }

    private fun copyImageAssets(scan: BirchResourcesGenerator.ScanResult, resourceRoot: Path, distribution: Path) {
        if (scan.images.isEmpty()) return
        for (asset in scan.images.values) {
            for (variant in asset.variants) {
                val target = distribution.resolve(imageUrl(variant))
                Files.createDirectories(target.parent)
                Files.copy(resourceRoot.resolve(variant.relativePath), target)
            }
        }
    }

    private fun copyFontAssets(scan: BirchResourcesGenerator.ScanResult, resourceRoot: Path, distribution: Path) {
        if (scan.fonts.isEmpty()) return
        val fonts = distribution.resolve("fonts")
        Files.createDirectories(fonts)
        for (font in scan.fonts.values) {
            Files.copy(resourceRoot.resolve(font.relativePath), fonts.resolve(font.relativePath.substringAfterLast('/')))
        }
    }

    private fun copyFileAssets(scan: BirchResourcesGenerator.ScanResult, resourceRoot: Path, moduleRoot: Path) {
        if (scan.files.isEmpty()) return
        for (file in scan.files.values) {
            val target = moduleRoot.resolve("files").resolve(file.key)
            Files.createDirectories(target.parent)
            Files.copy(resourceRoot.resolve(file.relativePath), target)
        }
    }

    // ---------- Locale chunks ----------

    fun buildLocaleChunkJson(scan: BirchResourcesGenerator.ScanResult, locale: String): String =
        encodeChunkJson(localeStrings(scan, locale), localePlurals(scan, locale), localeStringArrays(scan, locale))

    private fun localeStrings(scan: BirchResourcesGenerator.ScanResult, locale: String): Map<String, String> =
        scan.strings.mapNotNull { (key, translations) -> translations[locale]?.let { key to it } }.toMap()

    private fun localePlurals(scan: BirchResourcesGenerator.ScanResult, locale: String): Map<String, Map<String, String>> =
        scan.plurals.mapNotNull { (key, translations) ->
            translations[locale]?.let { categories ->
                key to categories.mapKeys { (category, _) -> category.name.lowercase(Locale.ROOT) }
            }
        }.toMap()

    private fun localeStringArrays(scan: BirchResourcesGenerator.ScanResult, locale: String): Map<String, List<String>> =
        scan.stringArrays.mapNotNull { (key, translations) -> translations[locale]?.let { key to it } }.toMap()

    private fun writeLocaleChunk(scan: BirchResourcesGenerator.ScanResult, locale: String, output: Path) {
        Files.createDirectories(output.parent)
        Files.writeString(output, buildLocaleChunkJson(scan, locale) + "\n", StandardCharsets.UTF_8)
    }

    private fun encodeChunkJson(
        strings: Map<String, String>,
        plurals: Map<String, Map<String, String>>,
        stringArrays: Map<String, List<String>>,
    ): String = buildString {
        append('{')
        var sectionStarted = false
        if (strings.isNotEmpty()) {
            append("\"strings\":{")
            append(strings.entries.joinToString(",") { (key, template) ->
                "${jsonString(key)}:${jsonString(template)}"
            })
            append('}')
            sectionStarted = true
        }
        if (plurals.isNotEmpty()) {
            if (sectionStarted) append(',')
            append("\"plurals\":{")
            append(plurals.entries.joinToString(",") { (key, categories) ->
                val body = categories.entries.joinToString(",") { (category, template) ->
                    "${jsonString(category)}:${jsonString(template)}"
                }
                "${jsonString(key)}:{$body}"
            })
            append('}')
            sectionStarted = true
        }
        if (stringArrays.isNotEmpty()) {
            if (sectionStarted) append(',')
            append("\"stringArrays\":{")
            append(stringArrays.entries.joinToString(",") { (key, items) ->
                "${jsonString(key)}:[${items.joinToString(",") { jsonString(it) }}]"
            })
            append('}')
        }
        append('}')
    }

    internal fun jsonString(value: String): String = buildString {
        append('"')
        for (c in value) when (c) {
            '"' -> append("\\\"")
            '\\' -> append("\\\\")
            '\n' -> append("\\n")
            '\r' -> append("\\r")
            '\t' -> append("\\t")
            '\b' -> append("\\b")
            '\u000C' -> append("\\f")
            else -> if (c.code < 0x20) append("\\u%04x".format(c.code)) else append(c)
        }
        append('"')
    }

    // ---------- ESM + TypeScript facade ----------

    fun writeEsmFacade(
        scan: BirchResourcesGenerator.ScanResult,
        split: HybridSplit,
        fallbackLocale: String,
        packageName: String,
        output: Path,
    ) {
        Files.writeString(output, buildEsmFacade(scan, split, fallbackLocale, packageName), StandardCharsets.UTF_8)
    }

    fun buildEsmFacade(
        scan: BirchResourcesGenerator.ScanResult,
        split: HybridSplit,
        fallbackLocale: String,
        packageName: String,
    ): String = buildString {
        val module = modulePath(packageName)
        append("// GENERATED by dev.babananick.birch.resources; DO NOT EDIT.\n")
        append("// Typed ESM facade over the birch-resources distribution (see birch-resources.d.ts).\n")
        append("\nconst FALLBACK_LOCALE = ").append(jsonString(fallbackLocale)).append(";\n")
        append("\nconst INLINED = ")
        append(inlinedTableJson(scan, split, fallbackLocale))
        append(";\n")
        append("\nconst ASYNC_CHUNK_URLS = {")
        append(split.asyncLocales.sorted().joinToString(",") { locale ->
            "${jsonString(locale)}:${jsonString("$module/locales/$locale.json")}"
        })
        append("};\n")
        append(esmRuntimePrelude)
        append("\nconst BirchRes = {\n")

        append("  strings: {\n")
        checkUniqueEsmIdentifiers("strings", scan.strings.keys)
        for (key in scan.strings.keys.sorted()) {
            val base = baseTemplate(scan, key, fallbackLocale)
            val signature = typedSignature(base)
            append("    ").append(tsFunctionName(key)).append("(").append(signature.parameters).append(") {\n")
            append("      return birchFormat(templateFor(\"strings\", ").append(jsonString(key))
            append(", ").append(jsonString(base)).append("), [")
            append(signature.arguments.joinToString(", "))
            append("]);\n")
            append("    },\n")
        }
        append("  },\n")

        append("  stringArrays: {\n")
        checkUniqueEsmIdentifiers("stringArrays", scan.stringArrays.keys)
        for (key in scan.stringArrays.keys.sorted()) {
            val fallbackArray = scan.stringArrays.getValue(key)[fallbackLocale]
                ?: scan.stringArrays.getValue(key).entries.firstOrNull()?.value
                ?: emptyList()
            val fallbackJson = fallbackArray.joinToString(",", "[", "]") { jsonString(it) }
            append("    ").append(tsFunctionName(key)).append("() {\n")
            append("      return stringArrayFor(").append(jsonString(key)).append(", ").append(fallbackJson).append(");\n")
            append("    },\n")
        }
        append("  },\n")

        append("  colors: {\n")
        checkUniqueEsmIdentifiers("colors", scan.colors.keys)
        for (key in scan.colors.keys.sorted()) {
            append("    ").append(tsFunctionName(key)).append(": ")
                .append(jsonString("var(--res-color-${BirchResourceAssetScan.cssColorToken(key)})")).append(",\n")
        }
        append("  },\n")

        append("  images: {\n")
        checkUniqueEsmIdentifiers("images", scan.images.keys)
        for (key in scan.images.keys.sorted()) {
            append("    ").append(tsFunctionName(key)).append(": ")
                .append(esmImageEntry(scan.images.getValue(key))).append(",\n")
        }
        append("  },\n")

        append("  fonts: {\n")
        checkUniqueEsmIdentifiers("fonts", scan.fonts.keys)
        for (key in scan.fonts.keys.sorted()) {
            val font = scan.fonts.getValue(key)
            val url = "fonts/" + font.relativePath.substringAfterLast('/')
            append("    ").append(tsFunctionName(key)).append(": { family: ").append(jsonString(fontCssFamily(key)))
                .append(", url: assetUrl(").append(jsonString(url)).append(") },\n")
        }
        append("  },\n")

        append("  files: {\n")
        for (key in scan.files.keys.sorted()) {
            append("    ").append(jsonString(key)).append(": assetUrl(").append(jsonString("$module/files/$key")).append("),\n")
        }
        append("  },\n")

        append("  locales: {\n")
        append("    inlined: [").append(split.inlinedLocales.sorted().joinToString(",") { jsonString(it) }).append("],\n")
        append("    async: [").append(split.asyncLocales.sorted().joinToString(",") { jsonString(it) }).append("],\n")
        append("  },\n")

        append("  preloadLocale,\n")
        append("  loadedLocales,\n")
        append("};\n")
        append("\nexport { BirchRes };\n")
        append("export default BirchRes;\n")
    }

    private fun inlinedTableJson(
        scan: BirchResourcesGenerator.ScanResult,
        split: HybridSplit,
        fallbackLocale: String,
    ): String {
        val locales = (split.inlinedLocales + fallbackLocale).toSortedSet()
        return locales.joinToString(",", "{", "}") { locale ->
            val strings = localeStrings(scan, locale)
            val stringArrays = localeStringArrays(scan, locale)
            "${jsonString(locale)}:{\"strings\":{" +
                strings.entries.joinToString(",") { (key, template) -> "${jsonString(key)}:${jsonString(template)}" } +
                "},\"stringArrays\":{" +
                stringArrays.entries.joinToString(",") { (key, items) ->
                    "${jsonString(key)}:${items.joinToString(",", "[", "]") { jsonString(it) }}"
                } +
                "}}"
        }
    }

    private fun baseTemplate(
        scan: BirchResourcesGenerator.ScanResult,
        key: String,
        fallbackLocale: String,
    ): String {
        val entries = scan.strings.getValue(key)
        return entries[fallbackLocale] ?: entries.entries.firstOrNull()?.value ?: ""
    }

    private fun checkUniqueEsmIdentifiers(category: String, keys: Iterable<String>) {
        val seen = mutableMapOf<String, String>()
        for (key in keys) {
            val id = tsFunctionName(key)
            val previous = seen.put(id, key)
            require(previous == null) {
                "Duplicate ESM $category identifier '$id' for keys '$previous' and '$key'."
            }
        }
    }

    private fun esmImageEntry(asset: ImageAsset): String {
        val universal = universalVariant(asset)
        val dark = darkVariant(asset)
        val lightCandidates = densityCandidates(asset, darkMode = false)
        val darkCandidates = densityCandidates(asset, darkMode = true)
        return buildString {
            append("makeImageEntry({ url: ").append(jsonString(imageUrl(universal)))
            append(", darkUrl: ").append(if (dark != null) jsonString(imageUrl(dark)) else "null")
            append(", light: ").append(esmDensityCandidates(lightCandidates))
            append(", dark: ").append(esmDensityCandidates(darkCandidates))
            append(" })")
        }
    }

    private fun densityCandidates(asset: ImageAsset, darkMode: Boolean): List<ImageVariant> = asset.variants
        .filter { it.density != null && it.dark == darkMode }
        .sortedBy { it.density ?: 0f }

    private fun esmDensityCandidates(variants: List<ImageVariant>): String = variants.joinToString(",", "[", "]") {
        "[${jsonString(imageUrl(it))},${formatDensity(it.density ?: 1f)}]"
    }

    /**
     * Valid CSS `srcset`: comma-separated `url descriptor` candidates. Only
     * light-mode density variants belong here; dark variants are selected via
     * `darkUrl` (and the dark density set), and quoting/space-separating
     * candidates made browsers ignore the whole attribute.
     */
    fun lightDensitySrcSet(asset: ImageAsset): String? = densitySrcSet(asset, darkMode = false)

    /** Valid CSS `srcset` for dark-mode density variants, or `null` when none shipped. */
    fun darkDensitySrcSet(asset: ImageAsset): String? = densitySrcSet(asset, darkMode = true)

    private fun densitySrcSet(asset: ImageAsset, darkMode: Boolean): String? =
        densityCandidates(asset, darkMode)
            .joinToString(", ") { "${imageUrl(it)} ${formatDensity(it.density ?: 1f)}x" }
            .takeIf { it.isNotEmpty() }

    private fun formatDensity(density: Float): String =
        if (density == density.toInt().toFloat()) density.toInt().toString() else density.toString()

    private val esmRuntimePrelude = """
        |
        |const CHUNKS = new Map();
        |const PENDING = new Map();
        |
        |function assetUrl(path) {
        |  try {
        |    if (typeof import.meta !== "undefined" && import.meta.url) {
        |      return new URL(path, import.meta.url).href;
        |    }
        |  } catch (_) {}
        |  return path;
        |}
        |
        |function buildSrcSet(candidates) {
        |  if (!candidates || candidates.length === 0) return null;
        |  return candidates.map((candidate) => assetUrl(candidate[0]) + " " + candidate[1] + "x").join(", ");
        |}
        |
        |function makeImageEntry(spec) {
        |  const url = assetUrl(spec.url);
        |  const darkUrl = spec.darkUrl ? assetUrl(spec.darkUrl) : null;
        |  const srcSet = buildSrcSet(spec.light);
        |  const darkSrcSet = buildSrcSet(spec.dark);
        |  return {
        |    url,
        |    darkUrl,
        |    srcSet,
        |    darkSrcSet,
        |    forDarkMode(dark) { return dark && darkUrl ? darkUrl : url; },
        |    forDarkModeSrcSet(dark) { return dark && darkUrl ? darkSrcSet : srcSet; },
        |  };
        |}
        |
        |async function preloadLocale(tag) {
        |  if (Object.prototype.hasOwnProperty.call(INLINED, tag) || CHUNKS.has(tag)) return;
        |  const url = ASYNC_CHUNK_URLS[tag];
        |  if (!url) throw new Error("No async locale chunk is registered for '" + tag + "'.");
        |  let pending = PENDING.get(tag);
        |  if (!pending) {
        |    pending = fetch(new URL(url, import.meta.url)).then((response) => {
        |      if (!response.ok) throw new Error("HTTP " + response.status + " while loading locale chunk '" + tag + "'");
        |      return response.json();
        |    });
        |    PENDING.set(tag, pending);
        |  }
        |  try {
        |    const chunk = await pending;
        |    CHUNKS.set(tag, chunk);
        |  } finally {
        |    if (PENDING.get(tag) === pending) PENDING.delete(tag);
        |  }
        |}
        |
        |function loadedLocales() {
        |  return Object.keys(INLINED).concat(Array.from(CHUNKS.keys()));
        |}
        |
        |function preferredTags() {
        |  const langs = (typeof navigator !== "undefined" && navigator.languages && navigator.languages.length)
        |    ? Array.from(navigator.languages)
        |    : (typeof navigator !== "undefined" && navigator.language ? [navigator.language] : []);
        |  return langs.concat(FALLBACK_LOCALE);
        |}
        |
        |function normalizeTag(tag) {
        |  const parts = String(tag || "").trim().replace(/_/g, "-").split("-").filter(Boolean);
        |  let inExtension = false;
        |  return parts.map((part, idx) => {
        |    if (idx === 0) return part.toLowerCase();
        |    if (part.length === 1) { inExtension = true; return part.toLowerCase(); }
        |    if (inExtension) return part.toLowerCase();
        |    if (part.length === 4) return part.charAt(0).toUpperCase() + part.slice(1).toLowerCase();
        |    if (part.length === 2 || part.length === 3) return part.toUpperCase();
        |    return part.toLowerCase();
        |  }).join("-");
        |}
        |
        |function localeFallbackChain(tag) {
        |  const norm = normalizeTag(tag);
        |  if (!norm) return [];
        |  const parts = norm.split("-");
        |  const chain = [];
        |  for (let i = parts.length; i >= 1; i--) {
        |    chain.push(parts.slice(0, i).join("-"));
        |  }
        |  return chain;
        |}
        |
        |function findLocaleEntry(table, candidate) {
        |  if (!table) return undefined;
        |  if (Object.prototype.hasOwnProperty.call(table, candidate)) return table[candidate];
        |  const lower = candidate.toLowerCase();
        |  for (const key of Object.keys(table)) {
        |    if (key.toLowerCase() === lower) return table[key];
        |  }
        |  return undefined;
        |}
        |
        |function findChunk(candidate) {
        |  if (CHUNKS.has(candidate)) return CHUNKS.get(candidate);
        |  const lower = candidate.toLowerCase();
        |  for (const [key, val] of CHUNKS.entries()) {
        |    if (key.toLowerCase() === lower) return val;
        |  }
        |  return undefined;
        |}
        |
        |function templateFor(kind, key, baseTemplate) {
        |  for (const preferred of preferredTags()) {
        |    for (const candidate of localeFallbackChain(preferred)) {
        |      const chunk = findChunk(candidate);
        |      const fromChunk = chunk && chunk[kind] && chunk[kind][key];
        |      if (typeof fromChunk === "string") return fromChunk;
        |      const inlinedEntry = findLocaleEntry(INLINED, candidate);
        |      const inlined = inlinedEntry && inlinedEntry[kind] && inlinedEntry[kind][key];
        |      if (typeof inlined === "string") return inlined;
        |    }
        |  }
        |  return baseTemplate;
        |}
        |
        |function stringArrayFor(key, baseArray) {
        |  for (const preferred of preferredTags()) {
        |    for (const candidate of localeFallbackChain(preferred)) {
        |      const chunk = findChunk(candidate);
        |      const fromChunk = chunk && chunk.stringArrays && chunk.stringArrays[key];
        |      if (Array.isArray(fromChunk)) return fromChunk;
        |      const inlinedEntry = findLocaleEntry(INLINED, candidate);
        |      const inlined = inlinedEntry && inlinedEntry.stringArrays && inlinedEntry.stringArrays[key];
        |      if (Array.isArray(inlined)) return inlined;
        |    }
        |  }
        |  return baseArray;
        |}
        |
        |function birchFormat(template, args) {
        |  let implicit = 0;
        |  return String(template).replace(
        |    /%(\d+)\$(?:\.(\d+))?([sdf])|%(?:\.(\d+))?([sdf])|%%/g,
        |    (match, posIndex, posPrecision, posConv, impPrecision, impConv) => {
        |      if (match === "%%") return "%";
        |      const index = posIndex !== undefined ? parseInt(posIndex, 10) - 1 : implicit++;
        |      const conversion = posConv || impConv;
        |      const precision = posPrecision !== undefined ? posPrecision : impPrecision;
        |      const value = args[index];
        |      if (conversion === "s") return String(value);
        |      if (conversion === "d") return String(Math.trunc(Number(value)));
        |      if (precision !== undefined) return Number(value).toFixed(parseInt(precision, 10));
        |      if (conversion === "f") return Number(value).toFixed(6);
        |      return String(Number(value));
        |    }
        |  );
        |}
        |
    """.trimMargin()

    fun writeTypeScriptFacade(
        scan: BirchResourcesGenerator.ScanResult,
        split: HybridSplit,
        fallbackLocale: String,
        output: Path,
    ) {
        Files.writeString(output, buildTypeScriptFacade(scan, split, fallbackLocale), StandardCharsets.UTF_8)
    }

    fun buildTypeScriptFacade(
        scan: BirchResourcesGenerator.ScanResult,
        split: HybridSplit,
        fallbackLocale: String,
    ): String = buildString {
        append("// GENERATED by dev.babananick.birch.resources; DO NOT EDIT.\n")
        append("// Type declarations for the birch-resources ESM facade (birch-resources.mjs).\n")
        append("\nexport interface BirchResStrings {\n")
        for (key in scan.strings.keys.sorted()) {
            val signature = typedSignature(baseTemplate(scan, key, fallbackLocale))
            append("  ").append(tsFunctionName(key)).append("(").append(signature.tsParameters).append("): string;\n")
        }
        append("}\n")

        append("\nexport interface BirchResStringArrays {\n")
        for (key in scan.stringArrays.keys.sorted()) {
            append("  ").append(tsFunctionName(key)).append("(): readonly string[];\n")
        }
        append("}\n")

        append("\nexport interface BirchResImageEntry {\n")
        append("  readonly url: string;\n")
        append("  readonly darkUrl: string | null;\n")
        append("  readonly srcSet: string | null;\n")
        append("  readonly darkSrcSet: string | null;\n")
        append("  forDarkMode(dark: boolean): string;\n")
        append("  forDarkModeSrcSet(dark: boolean): string | null;\n")
        append("}\n")

        append("\nexport interface BirchResImages {\n")
        for (key in scan.images.keys.sorted()) {
            append("  readonly ").append(tsFunctionName(key)).append(": BirchResImageEntry;\n")
        }
        append("}\n")

        append("\nexport interface BirchResFonts {\n")
        for (key in scan.fonts.keys.sorted()) {
            append("  readonly ").append(tsFunctionName(key)).append(": { readonly family: string; readonly url: string };\n")
        }
        append("}\n")

        append("\nexport interface BirchResColors {\n")
        for (key in scan.colors.keys.sorted()) {
            append("  readonly ").append(tsFunctionName(key)).append(": string;\n")
        }
        append("}\n")

        append("\nexport interface BirchResFiles {\n  readonly [key: string]: string;\n}\n")

        append("\nexport interface BirchResLocales {\n")
        append("  readonly inlined: readonly string[];\n")
        append("  readonly async: readonly string[];\n")
        append("}\n")

        append("\nexport interface BirchRes {\n")
        append("  readonly strings: BirchResStrings;\n")
        append("  readonly stringArrays: BirchResStringArrays;\n")
        append("  readonly colors: BirchResColors;\n")
        append("  readonly images: BirchResImages;\n")
        append("  readonly fonts: BirchResFonts;\n")
        append("  readonly files: BirchResFiles;\n")
        append("  readonly locales: BirchResLocales;\n")
        append("  preloadLocale(tag: string): Promise<void>;\n")
        append("  loadedLocales(): readonly string[];\n")
        append("}\n")

        append("\nexport declare const BirchRes: BirchRes;\n")
        append("export default BirchRes;\n")
    }

    private data class TypedSignature(
        val parameters: String,
        val tsParameters: String,
        val arguments: List<String>,
    )

    private fun typedSignature(baseTemplate: String): TypedSignature {
        val requirements = try {
            placeholderSignature(baseTemplate)
        } catch (_: IllegalArgumentException) {
            emptyMap()
        }
        val argumentCount = requirements.keys.maxOrNull() ?: 0
        val parameters = mutableListOf<String>()
        val tsParameters = mutableListOf<String>()
        val arguments = mutableListOf<String>()
        for (index in 1..argumentCount) {
            val type = requirements[index]
            parameters += "arg$index"
            arguments += "arg$index"
            tsParameters += when (type) {
                PlaceholderType.String -> "arg$index: string"
                PlaceholderType.Integer -> "arg$index: number"
                PlaceholderType.Float -> "arg$index: number"
                null -> "arg$index: string | number"
            }
        }
        return TypedSignature(parameters.joinToString(", "), tsParameters.joinToString(", "), arguments)
    }

    /** lowerCamelCase facade name for a resource key (`welcome_message` → `welcomeMessage`). */
    fun tsFunctionName(key: String): String {
        val parts = key.split(Regex("[^A-Za-z0-9]+")).filter { it.isNotEmpty() }
        val out = StringBuilder()
        for (part in parts) {
            if (out.isEmpty()) {
                out.append(part.first().lowercaseChar())
                if (part.length > 1) out.append(part.drop(1))
            } else {
                out.append(part.first().uppercaseChar())
                if (part.length > 1) out.append(part.drop(1))
            }
        }
        if (out.isEmpty()) out.append("_")
        if (out.first().isDigit()) out.insert(0, '_')
        return out.toString()
    }

    // ---------- Kotlin web source set ----------

    fun generateWebKotlin(
        scan: BirchResourcesGenerator.ScanResult,
        split: HybridSplit,
        packageName: String,
        objectName: String,
        fallbackLocale: String = "en",
        visibility: String = "public",
    ): String = buildString {
        require(visibility == "public" || visibility == "internal") {
            "Unsupported visibility '$visibility'; expected 'public' or 'internal'."
        }
        val module = modulePath(packageName)
        append("package ").append(packageName).append("\n\n")
        append("import dev.babananick.birch.core.ui.FontSource\n")
        append("import dev.babananick.birch.resources.BirchAsyncResources\n")
        append("import dev.babananick.birch.resources.ColorResource\n")
        append("import dev.babananick.birch.resources.DrawableResource\n")
        append("import dev.babananick.birch.resources.FileResource\n")
        append("import dev.babananick.birch.resources.FontResource\n\n")
        append("// GENERATED by dev.babananick.birch.resources; DO NOT EDIT.\n")
        append("/**\n")
        append(" * Web handles for the `$DISTRIBUTION_DIRECTORY` distribution emitted next to the\n")
        append(" * JS/Wasm bundle. Native TS/ESM hosts consume the same files through\n")
        append(" * `birch-resources.mjs` + `birch-resources.d.ts`.\n")
        append(" */\n")
        append(visibility).append(" object ").append(objectName).append("Web {\n")

        append("    /** Locales compiled into the Kotlin/JS lookup tables (synchronous first frame). */\n")
        append("    public val inlinedLocales: Set<String> = setOf(")
        append(split.inlinedLocales.sorted().joinToString(", ") { kt(it) })
        append(")\n\n")

        append("    /** Locales shipped as `locales/<tag>.json` chunks loaded via [preloadLocale]. */\n")
        append("    public val asyncLocales: Set<String> = setOf(")
        append(split.asyncLocales.sorted().joinToString(", ") { kt(it) })
        append(")\n\n")

        append("    /** Distribution stylesheet URL relative to the bundle root (link it from document `<head>`). */\n")
        append("    public const val stylesheetUrl: String = \"$DISTRIBUTION_DIRECTORY/$STYLESHEET_NAME\"\n\n")

        append("    /**\n")
        append("     * Registers locale-chunk and file-asset URLs into [BirchAsyncResources].\n")
        append("     * Idempotent; call once during web bootstrap before first resolution.\n")
        append("     */\n")
        append("    public fun registerRuntimeResources() {\n")
        append("        BirchAsyncResources.markInlinedLocales(inlinedLocales)\n")
        append("        BirchAsyncResources.registerLocaleChunkUrls(")
            .append(kt(packageName)).append(", asyncLocaleChunkUrls, ").append(kt(fallbackLocale)).append(")\n")
        append("        BirchAsyncResources.registerFileUrls(\"").append(escapeKotlinString(packageName)).append("\", fileAssetUrls)\n")
        append("    }\n\n")

        append("    /** CSS custom property (`var(--res-color-<name>)`) for a color resource. */\n")
        append("    public fun cssVar(color: ColorResource): String =\n")
        append("        \"var(--res-color-\" + cssColorToken(color.key) + \")\"\n\n")

        append("    /** Light-mode asset URL for an image resource. */\n")
        append("    public fun url(image: DrawableResource): String = imageEntries.getValue(image.key).url\n\n")

        append("    /** Dark-mode asset URL, or `null` when no `-night` variant shipped. */\n")
        append("    public fun darkUrl(image: DrawableResource): String? = imageEntries.getValue(image.key).darkUrl\n\n")

        append("    /** Light-mode `srcSet` for density variants (`... 1x, ... 2x`), or `null`. */\n")
        append("    public fun srcSet(image: DrawableResource): String? = imageEntries.getValue(image.key).srcSet\n\n")
        append("    /** Dark-mode `srcSet` for density variants, or `null` when no dark densities shipped. */\n")
        append("    public fun darkSrcSet(image: DrawableResource): String? = imageEntries.getValue(image.key).darkSrcSet\n\n")
        append("    /** Theme-selectable `srcSet`: dark set in dark mode when a dark asset exists, else the light set. */\n")
        append("    public fun srcSet(image: DrawableResource, darkMode: Boolean): String? {\n")
        append("        val entry = imageEntries.getValue(image.key)\n")
        append("        return if (darkMode && entry.darkUrl != null) entry.darkSrcSet else entry.srcSet\n")
        append("    }\n\n")

        append("    /** `@font-face` family name matching the emitted stylesheet. */\n")
        append("    public fun fontFamily(font: FontResource): String = fontEntries.getValue(font.key).family\n\n")

        append("    /** Font asset URL. */\n")
        append("    public fun url(font: FontResource): String = fontEntries.getValue(font.key).url\n\n")

        append("    /** [FontSource] rendering this font through the document-level `@font-face`. */\n")
        append("    public fun fontSource(font: FontResource): FontSource = FontSource.Named(fontFamily(font))\n\n")

        append("    /** Raw file asset URL. */\n")
        append("    public fun url(file: FileResource): String = fileAssetUrls.getValue(file.key)\n\n")

        append("    /** Fetches and installs the async locale chunk for [tag] (no-op when inlined/loaded). */\n")
        append("    public suspend fun preloadLocale(tag: String): Unit = BirchAsyncResources.preloadLocale(tag)\n\n")

        append("    private data class WebImageEntry(val url: String, val darkUrl: String?, val srcSet: String?, val darkSrcSet: String?)\n\n")
        append("    private data class WebFontEntry(val family: String, val url: String)\n\n")

        append("    private val asyncLocaleChunkUrls: Map<String, String> = mapOf(")
        append(split.asyncLocales.sorted().joinToString(", ") { locale ->
            kt(locale) + " to " + kt("$DISTRIBUTION_DIRECTORY/$module/locales/$locale.json")
        })
        append(")\n\n")

        append("    private val fileAssetUrls: Map<String, String> = mapOf(")
        append(scan.files.keys.sorted().joinToString(", ") { key ->
            kt(key) + " to " + kt("$DISTRIBUTION_DIRECTORY/$module/files/$key")
        })
        append(")\n\n")

        append("    private val imageEntries: Map<String, WebImageEntry> = mapOf(")
        append(scan.images.keys.sorted().joinToString(", ") { key ->
            val asset = scan.images.getValue(key)
            val universal = universalVariant(asset)
            val dark = darkVariant(asset)
            val srcSet = lightDensitySrcSet(asset)
            val darkSrcSet = darkDensitySrcSet(asset)
            buildString {
                append(kt(key))
                append(" to WebImageEntry(")
                append(kt("$DISTRIBUTION_DIRECTORY/${imageUrl(universal)}"))
                append(", ")
                append(dark?.let { kt("$DISTRIBUTION_DIRECTORY/${imageUrl(it)}") } ?: "null")
                append(", ")
                append(srcSet?.let { kt(rootSrcSet(it)) } ?: "null")
                append(", ")
                append(darkSrcSet?.let { kt(rootSrcSet(it)) } ?: "null")
                append(")")
            }
        })
        append(")\n\n")

        append("    private val fontEntries: Map<String, WebFontEntry> = mapOf(")
        append(scan.fonts.keys.sorted().joinToString(", ") { key ->
            val font = scan.fonts.getValue(key)
            buildString {
                append(kt(key))
                append(" to WebFontEntry(")
                append(kt(fontCssFamily(key)))
                append(", ")
                append(kt("$DISTRIBUTION_DIRECTORY/fonts/${font.relativePath.substringAfterLast('/')}"))
                append(")")
            }
        })
        append(")\n\n")

        append("    private fun cssColorToken(key: String): String =\n")
        append("        key.lowercase().replace(Regex(\"[^a-z0-9]+\"), \"-\").trim('-')\n")
        append("}\n")
    }

    private fun escapeKotlinString(value: String): String =
        value.replace("\\", "\\\\").replace("\"", "\\\"").replace("$", "\\$")

    /** Prefixes every candidate URL in a distribution-relative `srcset` with the distribution root. */
    fun rootSrcSet(srcSet: String): String = srcSet.split(", ").joinToString(", ") { candidate ->
        val space = candidate.indexOf(' ')
        if (space < 0) "$DISTRIBUTION_DIRECTORY/$candidate" else
            "$DISTRIBUTION_DIRECTORY/${candidate.substring(0, space)}${candidate.substring(space)}"
    }

    private fun kt(value: String): String = buildString {
        append('"')
        for (c in value) when (c) {
            '\\' -> append("\\\\")
            '"' -> append("\\\"")
            '$' -> append("\\$")
            '\n' -> append("\\n")
            '\r' -> append("\\r")
            '\t' -> append("\\t")
            else -> append(c)
        }
        append('"')
    }
}
