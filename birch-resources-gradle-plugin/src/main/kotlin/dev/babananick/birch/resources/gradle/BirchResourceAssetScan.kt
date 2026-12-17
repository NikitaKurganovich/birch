package dev.babananick.birch.resources.gradle

import java.io.IOException
import java.io.UncheckedIOException
import java.nio.file.Files
import java.nio.file.Path
import java.util.Locale
import java.util.stream.Collectors
import kotlin.io.path.extension
import kotlin.io.path.name
import kotlin.io.path.relativeTo

/** One color resource with optional dark-mode override (hex strings, normalized). */
data class ColorAsset(
    val key: String,
    /** Normalized `#rrggbb` or `#aarrggbb` light-mode value. */
    val light: String,
    /** Normalized dark-mode override from `values-night/colors.xml`, or `null`. */
    val dark: String? = null,
)

/** One image variant discovered under a `drawable*` directory. */
data class ImageVariant(
    /** Path relative to the `birchResources` root (forward slashes). */
    val relativePath: String,
    /** Density scale (`mdpi` = 1, `xhdpi` = 2, ...); `null` for the universal variant. */
    val density: Float?,
    /** `true` when discovered under a `-night` directory. */
    val dark: Boolean,
    val extension: String,
)

/** All discovered variants for one drawable key. */
data class ImageAsset(
    val key: String,
    val variants: List<ImageVariant>,
)

/** One font file discovered under `font/`. */
data class FontAsset(
    val key: String,
    val relativePath: String,
    val extension: String,
)

/** One raw file discovered under `files/`; [key] preserves the relative subpath. */
data class FileAsset(
    val key: String,
    val relativePath: String,
)

/** Scanner for non-string resources: colors.xml, `drawable` dirs, `font`, `files`. */
internal object BirchResourceAssetScan {

    val imageExtensions = setOf("png", "webp", "jpg", "jpeg", "svg", "gif")
    val fontExtensions = setOf("ttf", "otf", "woff", "woff2")

    private val densityScales = mapOf(
        "mdpi" to 1f,
        "hdpi" to 1.5f,
        "xhdpi" to 2f,
        "xxhdpi" to 3f,
        "xxxhdpi" to 4f,
    )

    fun scanColors(resourceRoot: Path, diagnostics: MutableList<String>): Map<String, ColorAsset> {
        val light = LinkedHashMap<String, String>()
        val dark = LinkedHashMap<String, String>()
        // Theme-specific aliases: a light and a dark `@color/` reference can
        // share a name, so one flat name-keyed map silently dropped one theme.
        val lightReferences = LinkedHashMap<String, String>()
        val darkReferences = LinkedHashMap<String, String>()

        listChildDirectories(resourceRoot).sortedBy { it.name }.forEach { directory ->
            val colorsXml = directory.resolve("colors.xml")
            if (!Files.isRegularFile(colorsXml)) return@forEach
            val name = directory.name
            val isDark = when (name) {
                "values" -> false
                "values-night" -> true
                else -> {
                    diagnostics += "colors.xml is only supported in 'values/' and 'values-night/' (found in '$name/'); " +
                        "colors do not vary by locale."
                    return@forEach
                }
            }
            for (element in XmlResources.readResourcesRoot(colorsXml).directChildren("color")) {
                val key = element.requiredName()
                val alreadyDefined = if (isDark) key in dark || key in darkReferences else key in light || key in lightReferences
                if (alreadyDefined) {
                    diagnostics += "Duplicate <color name=\"$key\"> in $name/colors.xml"
                    continue
                }
                val raw = element.textContentOrNull().trim()
                if (raw.isEmpty()) {
                    diagnostics += "Empty <color name=\"$key\"> in $name/colors.xml"
                    continue
                }
                if (raw.startsWith("@color/")) {
                    val referencedKey = raw.removePrefix("@color/")
                    if (isDark) darkReferences[key] = referencedKey else lightReferences[key] = referencedKey
                } else {
                    val normalized = normalizeColor(raw)
                        ?: run {
                            diagnostics += "Invalid color '$raw' for <color name=\"$key\"> in $name/colors.xml"
                            ""
                        }
                    if (normalized.isNotEmpty()) {
                        if (isDark) dark[key] = normalized else light[key] = normalized
                    }
                }
            }
        }

        // Resolve @color/ references per theme iteratively with cycle detection:
        // light aliases resolve from the light palette, dark aliases from the
        // dark palette (falling back to the light value when no dark override exists).
        resolveColorAliases(light, dark, lightReferences, diagnostics)
        resolveColorAliases(dark, light, darkReferences, diagnostics)

        val keys = (light.keys + dark.keys).toSortedSet()
        return keys.associateWith { key ->
            val lightValue = light[key]
            val darkValue = dark[key]
            if (lightValue == null) {
                // Android resource merging would leave light mode without this color;
                // fall back to the dark value and surface a clear diagnostic.
                diagnostics += "Color '$key' is defined only in values-night; add a base value in values/colors.xml"
            }
            ColorAsset(key = key, light = lightValue ?: darkValue.orEmpty(), dark = darkValue)
        }
    }

    fun scanImages(resourceRoot: Path, diagnostics: MutableList<String>): Map<String, ImageAsset> {
        val variantsByKey = LinkedHashMap<String, MutableList<ImageVariant>>()
        for (directory in listChildDirectories(resourceRoot).sortedBy { it.name }) {
            if (directory.name != "drawable" && !directory.name.startsWith("drawable-")) continue
            var dark = false
            var density: Float? = null
            for (qualifier in directory.name.removePrefix("drawable").removePrefix("-").split("-").filter { it.isNotEmpty() }) {
                when {
                    qualifier == "night" -> dark = true
                    qualifier == "notnight" -> {}
                    densityScales.containsKey(qualifier) -> {
                        if (density != null) {
                            diagnostics += "Drawable directory '${directory.name}' declares multiple density qualifiers"
                        }
                        density = densityScales[qualifier]
                    }
                    else -> diagnostics += unsupportedDrawableQualifier(directory.name)
                }
            }
            listChildFiles(directory).sortedBy { it.name }.forEach { file ->
                val extension = file.extension.lowercase(Locale.ROOT)
                if (extension !in imageExtensions) {
                    diagnostics += "Unsupported image extension '${file.name}' in '${directory.name}' " +
                        "(supported: ${imageExtensions.sorted().joinToString(", ")})"
                    return@forEach
                }
                val key = file.name.substringBeforeLast('.')
                variantsByKey.getOrPut(key) { mutableListOf() } += ImageVariant(
                    relativePath = pathWithSlashes(file, resourceRoot),
                    density = density,
                    dark = dark,
                    extension = extension,
                )
            }
        }
        val duplicates = variantsByKey
            .mapValues { (_, variants) -> variants.groupBy { it.dark to it.density }.filterValues { it.size > 1 } }
            .filterValues { it.isNotEmpty() }
        for ((key, collisions) in duplicates) {
            diagnostics += "Duplicate image variant for '$key': " +
                collisions.values.flatten().joinToString(", ") { it.relativePath }
        }
        return variantsByKey.mapValues { (key, variants) -> ImageAsset(key, variants.sortedBy { it.relativePath }) }
    }

    fun scanFonts(resourceRoot: Path, diagnostics: MutableList<String>): Map<String, FontAsset> {
        val fontDir = resourceRoot.resolve("font")
        if (!Files.isDirectory(fontDir)) return emptyMap()
        val fonts = LinkedHashMap<String, FontAsset>()
        for (file in listChildFiles(fontDir).sortedBy { it.name }) {
            val extension = file.extension.lowercase(Locale.ROOT)
            if (extension !in fontExtensions) {
                diagnostics += "Unsupported font file '${file.name}' in 'font/' (supported: ${fontExtensions.sorted().joinToString(", ")})"
                continue
            }
            val key = file.name.substringBeforeLast('.')
            if (key in fonts) {
                diagnostics += "Duplicate font resource '$key' ('${file.name}')"
                continue
            }
            fonts[key] = FontAsset(
                key = key,
                relativePath = pathWithSlashes(file, resourceRoot),
                extension = extension,
            )
        }
        return fonts
    }

    fun scanFiles(resourceRoot: Path, diagnostics: MutableList<String>): Map<String, FileAsset> {
        val filesRoot = resourceRoot.resolve("files")
        if (!Files.isDirectory(filesRoot)) return emptyMap()
        val files = LinkedHashMap<String, FileAsset>()
        Files.walk(filesRoot).use { stream ->
            for (path in stream.filter { Files.isRegularFile(it) }.sorted().collect(Collectors.toList())) {
                val key = pathWithSlashes(path, filesRoot)
                if (key in files) {
                    diagnostics += "Duplicate file resource '$key'"
                    continue
                }
                files[key] = FileAsset(key = key, relativePath = pathWithSlashes(path, resourceRoot))
            }
        }
        return files
    }

    /** Normalizes `#rgb`, `#argb`, `#rrggbb`, `#aarrggbb` into `#rrggbb` / `#aarrggbb`. */
    fun normalizeColor(value: String): String? {
        if (!value.startsWith("#")) return null
        val hex = value.removePrefix("#")
        val expanded = when (hex.length) {
            3 -> hex.map { "$it$it" }.joinToString("")
            // `#argb` doubles every digit: `#8f00` → alpha `88`, rgb `ff00`.
            4 -> hex.map { "$it$it" }.joinToString("")
            6, 8 -> hex
            else -> return null
        }
        if (!expanded.all { it.isDigit() || it.lowercaseChar() in 'a'..'f' }) return null
        val normalized = if (expanded.length == 6) "ff$expanded" else expanded
        val alpha = normalized.substring(0, 2)
        val rgb = normalized.substring(2).uppercase(Locale.ROOT)
        return if (alpha.equals("ff", ignoreCase = true)) "#$rgb" else "#${alpha.uppercase(Locale.ROOT)}$rgb"
    }

    /** CSS custom-property token for a color key: `brand_accent` → `brand-accent`. */
    fun cssColorToken(key: String): String =
        key.lowercase(Locale.ROOT).replace(Regex("[^a-z0-9]+"), "-").trim('-')

    private fun listChildDirectories(root: Path): List<Path> =
        try {
            Files.newDirectoryStream(root).use { stream -> stream.filter { Files.isDirectory(it) }.toList() }
        } catch (e: IOException) {
            throw UncheckedIOException(e)
        }

    private fun listChildFiles(root: Path): List<Path> =
        try {
            Files.newDirectoryStream(root).use { stream -> stream.filter { Files.isRegularFile(it) }.toList() }
        } catch (e: IOException) {
            throw UncheckedIOException(e)
        }

    private fun resolveColorAliases(
        resolved: MutableMap<String, String>,
        fallback: Map<String, String>,
        references: Map<String, String>,
        diagnostics: MutableList<String>,
    ) {
        val visiting = HashSet<String>()
        val failed = HashSet<String>()

        fun resolve(key: String): String? {
            resolved[key]?.let { return it }
            if (key in failed) return null
            if (!visiting.add(key)) {
                diagnostics += "Cyclic @color/ reference involving '$key'"
                failed += key
                return null
            }
            val referencedKey = references[key]
            val value = if (referencedKey == null) {
                fallback[key]
            } else if (referencedKey in references) {
                resolve(referencedKey)
            } else {
                resolved[referencedKey] ?: fallback[referencedKey]
            }
            visiting.remove(key)
            if (value != null) {
                resolved[key] = value
                return value
            }
            if (referencedKey != null && referencedKey !in failed) {
                diagnostics += "Unresolved @color/$referencedKey for <color name=\"$key\">"
            }
            failed += key
            return null
        }

        for (key in references.keys) {
            resolve(key)
        }
    }

    private fun unsupportedDrawableQualifier(directoryName: String): String =
        "Unsupported drawable qualifier in '$directoryName' (v1 supports -night/-notnight and density qualifiers only)"
}

/** Relative path with forward slashes, independent of host OS. */
internal fun pathWithSlashes(path: Path, root: Path): String =
    path.relativeTo(root).toString().replace('\\', '/')
