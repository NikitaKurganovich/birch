package dev.babananick.birch.resources.gradle

import dev.babananick.birch.resources.PlaceholderType
import dev.babananick.birch.resources.PluralCategory
import dev.babananick.birch.resources.placeholderSignature
import dev.babananick.birch.resources.validatePlaceholderCompatibility
import java.io.IOException
import java.io.UncheckedIOException
import java.nio.charset.StandardCharsets
import java.nio.file.Files
import java.nio.file.Path
import java.util.EnumMap
import java.util.Locale
import org.w3c.dom.Element

/** Pure JVM Stage 1 scanner + Kotlin emitter; Gradle wiring lives in [BirchResourcesPlugin]. */
object BirchResourcesGenerator {
    enum class MediaBackend { Common, Web, Android, Ios, Desktop, Jvm }

    data class ScanResult(
        val strings: MutableMap<String, MutableMap<String, String>> = linkedMapOf(),
        val plurals: MutableMap<String, MutableMap<String, MutableMap<PluralCategory, String>>> = linkedMapOf(),
        val stringArrays: MutableMap<String, MutableMap<String, List<String>>> = linkedMapOf(),
        val colors: MutableMap<String, ColorAsset> = linkedMapOf(),
        val images: MutableMap<String, ImageAsset> = linkedMapOf(),
        val fonts: MutableMap<String, FontAsset> = linkedMapOf(),
        val files: MutableMap<String, FileAsset> = linkedMapOf(),
    ) {
        companion object { fun empty(): ScanResult = ScanResult() }
    }

    @JvmStatic fun scan(resourceRoot: Path?): ScanResult = scan(resourceRoot, "en")

    @JvmStatic fun scan(resourceRoot: Path?, fallbackLocale: String): ScanResult = scan(resourceRoot, fallbackLocale, mutableListOf())

    @JvmStatic fun scan(resourceRoot: Path?, fallbackLocale: String, diagnostics: MutableList<String>): ScanResult {
        val result = ScanResult.empty()
        if (resourceRoot == null || !Files.isDirectory(resourceRoot)) return result

        val valueDirs = mutableListOf<Path>()
        try {
            Files.newDirectoryStream(resourceRoot).use { stream ->
                for (path in stream) {
                    if (!Files.isDirectory(path)) continue
                    val name = path.fileName.toString()
                    if (name == "values" || name.startsWith("values-")) valueDirs.add(path)
                }
            }
        } catch (e: IOException) { throw UncheckedIOException(e) }
        valueDirs.sortBy { it.fileName.toString() }

        for (valueDir in valueDirs) {
            val directoryName = valueDir.fileName.toString()
            val stringsXml = valueDir.resolve("strings.xml")
            if (!Files.isRegularFile(stringsXml)) continue
            val locale = if (directoryName == "values") {
                fallbackLocale
            } else {
                try {
                    localeFromValuesDirectory(directoryName)
                } catch (e: IllegalArgumentException) {
                    // `values-night` and friends carry colors/assets, not locale strings.
                    diagnostics += "Skipping $directoryName/strings.xml: ${e.message}"
                    continue
                }
            }
            val resources = XmlResources.readResourcesRoot(stringsXml)
            readStrings(resources, locale, result)
            readPlurals(resources, locale, result)
            readStringArrays(resources, locale, result)
        }

        result.colors.putAll(BirchResourceAssetScan.scanColors(resourceRoot, diagnostics))
        result.images.putAll(BirchResourceAssetScan.scanImages(resourceRoot, diagnostics))
        result.fonts.putAll(BirchResourceAssetScan.scanFonts(resourceRoot, diagnostics))
        result.files.putAll(BirchResourceAssetScan.scanFiles(resourceRoot, diagnostics))
        return result
    }

    @JvmStatic fun validate(scanResult: ScanResult, fallbackLocale: String): List<String> = validate(scanResult, fallbackLocale, mutableListOf())

    @JvmStatic fun validate(scanResult: ScanResult, fallbackLocale: String, diagnostics: MutableList<String>): List<String> {
        for ((key, translations) in scanResult.strings) {
            val base = translations[fallbackLocale] ?: continue
            diagnostics += validatePlaceholderCompatibility(
                baseTemplate = base,
                localizedTemplate = base,
                key = "$key [$fallbackLocale]",
            )
            for ((localizedLocale, localizedTemplate) in translations) {
                if (localizedLocale == fallbackLocale) continue
                diagnostics += validatePlaceholderCompatibility(
                    baseTemplate = base,
                    localizedTemplate = localizedTemplate,
                    key = "$key [$localizedLocale]",
                )
            }
        }

        for ((key, translations) in scanResult.plurals) {
            val base = translations[fallbackLocale] ?: continue
            val keyPrefix = "$key [$fallbackLocale]"
            if (PluralCategory.Other !in base) diagnostics += "$keyPrefix: missing required 'other' plural"
            val baseOther = base[PluralCategory.Other] ?: base.values.firstOrNull() ?: continue
            diagnostics += validatePlaceholderCompatibility(
                baseTemplate = baseOther,
                localizedTemplate = baseOther,
                key = "$key [$fallbackLocale] plural other",
            )

            for ((category, baseCategoryTemplate) in base) {
                if (category == PluralCategory.Other) continue
                diagnostics += validatePlaceholderCompatibility(
                    baseTemplate = baseOther,
                    localizedTemplate = baseCategoryTemplate,
                    key = "$key [$fallbackLocale] plural ${category.name.lowercase(Locale.ROOT)}",
                )
            }

            for ((localizedLocale, categories) in translations) {
                if (localizedLocale == fallbackLocale) continue
                if (PluralCategory.Other !in categories) diagnostics += "$key [$localizedLocale]: missing required 'other' plural"
                for ((category, localizedTemplate) in categories) {
                    diagnostics += validatePlaceholderCompatibility(
                        baseTemplate = base.getOrDefault(category, baseOther),
                        localizedTemplate = localizedTemplate,
                        key = "$key [$localizedLocale] plural ${category.name.lowercase(Locale.ROOT)}",
                    )
                }
            }
        }
        return diagnostics
    }

    private const val CATALOG_CHUNK_SIZE = 50

    private fun validateGeneratorConfig(packageName: String, objectName: String, visibility: String) {
        val pkgRegex = Regex("^[a-zA-Z_][a-zA-Z0-9_]*(\\.[a-zA-Z_][a-zA-Z0-9_]*)*$")
        val idRegex = Regex("^[a-zA-Z_][a-zA-Z0-9_]*$")
        require(pkgRegex.matches(packageName)) {
            "Invalid Birch resources packageName '$packageName': expected a dot-separated Kotlin package name"
        }
        require(idRegex.matches(objectName)) {
            "Invalid Birch resources objectName '$objectName': expected a valid Kotlin identifier"
        }
        require(visibility == "public" || visibility == "internal") {
            "Invalid Birch resources visibility '$visibility': expected 'public' or 'internal'"
        }
    }

    @JvmStatic fun generateKotlin(scanResult: ScanResult, packageName: String, objectName: String): String =
        generateKotlin(scanResult, packageName, objectName, "public")

    @JvmStatic fun generateKotlin(
        scanResult: ScanResult,
        packageName: String,
        objectName: String,
        visibility: String,
    ): String = generateKotlin(scanResult, packageName, objectName, visibility, "en")

    @JvmStatic fun generateKotlin(
        scanResult: ScanResult,
        packageName: String,
        objectName: String,
        visibility: String,
        fallbackLocale: String,
    ): String = generateKotlin(scanResult, packageName, objectName, visibility, fallbackLocale, catalogDataObjectName = null)

    /**
     * Emits the common `<Res>` object. With [catalogDataObjectName] set, the
     * catalog maps live in a per-source-set `actual` object ([generateCatalogData])
     * behind an `expect object`, so web compilations can ship only the inlined
     * locales while other targets keep the full catalog.
     */
    @JvmStatic fun generateKotlin(
        scanResult: ScanResult,
        packageName: String,
        objectName: String,
        visibility: String,
        fallbackLocale: String,
        catalogDataObjectName: String?,
    ): String {
        validateGeneratorConfig(packageName, objectName, visibility)
        return buildString {
        append("package ").append(packageName).append("\n\n")
        append("import androidx.compose.runtime.Composable\n")
        if (catalogDataObjectName == null && scanResult.colors.isNotEmpty()) {
            append("import dev.babananick.birch.core.ui.Color\n")
        }
        if (scanResult.colors.isNotEmpty()) append("import dev.babananick.birch.resources.ColorResource\n")
        if (scanResult.images.isNotEmpty()) append("import dev.babananick.birch.resources.DrawableResource\n")
        if (scanResult.files.isNotEmpty()) append("import dev.babananick.birch.resources.FileResource\n")
        if (scanResult.fonts.isNotEmpty()) append("import dev.babananick.birch.resources.FontResource\n")
        if (catalogDataObjectName == null && scanResult.colors.isNotEmpty()) {
            append("import dev.babananick.birch.resources.LightDarkResource\n")
        }
        append("import dev.babananick.birch.resources.PluralCategory\n")
        append("import dev.babananick.birch.resources.PluralResource\n")
        append("import dev.babananick.birch.resources.ResourceCatalog\n")
        append("import dev.babananick.birch.resources.ResourceMediaCatalog\n")
        append("import dev.babananick.birch.resources.StringArrayResource\n")
        append("import dev.babananick.birch.resources.StringResource\n")
        if (scanResult.strings.isNotEmpty() || scanResult.plurals.isNotEmpty() || scanResult.stringArrays.isNotEmpty() ||
            (catalogDataObjectName == null && scanResult.colors.isNotEmpty())
        ) {
            append("import dev.babananick.birch.resources.resourceCatalogKey\n")
        }
        append("import dev.babananick.birch.resources.stringResource\n\n")
        append("// GENERATED by dev.babananick.birch.resources; DO NOT EDIT.\n")
        if (catalogDataObjectName != null) {
            append("/**\n * Per-platform catalog data: web compilations ship only inlined locales;\n")
            append(" * other targets keep every locale (see [generateCatalogData]).\n")
            append(" */\n")
            append("internal expect object ").append(catalogDataObjectName).append(" {\n")
            append("    public val catalog: ResourceCatalog\n")
            append("    public val mediaCatalog: ResourceMediaCatalog\n")
            append("}\n\n")
        }
        append(visibility).append(" object ").append(objectName).append(" {\n")
        if (catalogDataObjectName != null) {
            append("    ").append(visibility).append(" val catalog: ResourceCatalog get() = ")
                .append(catalogDataObjectName).append(".catalog\n\n")
            append("    ").append(visibility).append(" val mediaCatalog: ResourceMediaCatalog get() = ")
                .append(catalogDataObjectName).append(".mediaCatalog\n\n")
        } else {
            append("    ").append(visibility).append(" val catalog: ResourceCatalog = ResourceCatalog(\n")
            appendStringsCatalog(scanResult.strings, "        ", "strings", packageName)
            appendPluralsCatalog(scanResult.plurals, "        ", "plurals", packageName)
            appendStringArraysCatalog(scanResult.stringArrays, "        ", "stringArrays", packageName)
            append("        fallbackLocale = ").append(kt(fallbackLocale)).append(",\n")
            if (packageName.isNotBlank()) {
                append("        moduleFallbacks = mapOf(").append(kt(packageName)).append(" to ")
                    .append(kt(fallbackLocale)).append("),\n")
            }
            append("    )\n\n")
            append("    ").append(visibility).append(" val mediaCatalog: ResourceMediaCatalog = ")
            appendCommonMediaCatalog(scanResult, "    ", packageName)
            append("\n\n")
        }
        appendDescriptors("string", "StringResource", scanResult.strings.keys, visibility, packageName)
        appendDescriptors("plural", "PluralResource", scanResult.plurals.keys, visibility, packageName)
        appendDescriptors("stringArray", "StringArrayResource", scanResult.stringArrays.keys, visibility, packageName)
        if (scanResult.colors.isNotEmpty()) appendDescriptors("color", "ColorResource", scanResult.colors.keys, visibility, packageName)
        if (scanResult.images.isNotEmpty()) appendDescriptors("image", "DrawableResource", scanResult.images.keys, visibility, packageName)
        if (scanResult.fonts.isNotEmpty()) appendDescriptors("font", "FontResource", scanResult.fonts.keys, visibility, packageName)
        if (scanResult.files.isNotEmpty()) {
            // moduleAnchor = package: the JVM file backend resolves classpath
            // entries under `birch-resources/<package path>/files/<key>` and
            // same-named files in different modules stay unambiguous.
            appendDescriptors("file", "FileResource", scanResult.files.keys, visibility, packageName)
        }
        appendTypedStringFormatters(scanResult.strings, objectName, visibility, fallbackLocale)
        append("}\n")
        }
    }

    /**
     * Per-source-set `actual` backing [generateKotlin] with
     * [catalogDataObjectName]. [locales] `null` keeps every locale (non-web
     * targets); a non-null set filters the shipped locales (web targets carry
     * only inlined locales, async ones load through `preloadLocale`).
     */
    @JvmStatic @JvmOverloads fun generateCatalogData(
        scanResult: ScanResult,
        packageName: String,
        objectName: String,
        fallbackLocale: String,
        locales: Set<String>?,
        mediaBackend: MediaBackend = MediaBackend.Common,
        resObjectName: String = "Res",
        androidNamespace: String? = null,
        androidResourcesEnabled: Boolean = false,
    ): String {
        validateGeneratorConfig(packageName, objectName, "internal")
        fun <V> filterTranslations(translations: Map<String, V>): Map<String, V> =
            if (locales == null) translations else translations.filterKeys { it in locales || it == fallbackLocale }

        val strings = scanResult.strings.mapValues { (_, value) -> filterTranslations(value) }
            .filterValues { it.isNotEmpty() }
        val plurals = scanResult.plurals.mapValues { (_, value) -> filterTranslations(value) }
            .filterValues { it.isNotEmpty() }
        val stringArrays = scanResult.stringArrays.mapValues { (_, value) -> filterTranslations(value) }
            .filterValues { it.isNotEmpty() }

        val hasColors = scanResult.colors.isNotEmpty()
        val hasImages = scanResult.images.isNotEmpty()
        val hasDensityImages = scanResult.images.values.any { asset -> asset.variants.any { it.density != null } }
        val hasUniversalImages = scanResult.images.values.any { asset -> asset.variants.all { it.density == null } }
        val hasFonts = scanResult.fonts.isNotEmpty()
        val androidFonts = scanResult.fonts.values.filter { it.extension in setOf("ttf", "otf") }
        val androidResReady = mediaBackend == MediaBackend.Android &&
            androidResourcesEnabled &&
            !androidNamespace.isNullOrBlank()
        val androidHasNightDrawables = androidResReady && scanResult.images.values.any { asset ->
            asset.variants.any { it.dark }
        }
        val usesLightDark = hasColors || when (mediaBackend) {
            MediaBackend.Common -> false
            MediaBackend.Android -> androidResReady && hasImages
            else -> hasImages
        }
        val usesImageSource = when (mediaBackend) {
            MediaBackend.Common -> false
            MediaBackend.Android -> androidResReady && hasImages
            else -> hasImages
        }
        val usesDensityType = hasDensityImages && when (mediaBackend) {
            MediaBackend.Common -> false
            MediaBackend.Android -> androidResReady
            else -> true
        }
        val usesFontSource = when (mediaBackend) {
            MediaBackend.Common -> false
            MediaBackend.Android -> androidResReady && androidFonts.isNotEmpty()
            else -> hasFonts
        }

        return buildString {
            append("package ").append(packageName).append("\n\n")
            if (androidResReady && (hasImages || androidFonts.isNotEmpty())) {
                append("import ").append(androidNamespace).append(".R as AndroidR\n")
            }
            if (usesImageSource) append("import dev.babananick.birch.core.image.ImageSource\n")
            if (hasColors) append("import dev.babananick.birch.core.ui.Color\n")
            if (usesFontSource) append("import dev.babananick.birch.core.ui.FontSource\n")
            if (mediaBackend == MediaBackend.Desktop) {
                append("import dev.babananick.birch.resources.BirchDesktopFileResources\n")
            }
            if (usesDensityType) append("import dev.babananick.birch.resources.DensityImageVariants\n")
            if (usesLightDark) append("import dev.babananick.birch.resources.LightDarkResource\n")
            append("import dev.babananick.birch.resources.PluralCategory\n")
            append("import dev.babananick.birch.resources.ResourceCatalog\n")
            append("import dev.babananick.birch.resources.ResourceMediaCatalog\n")
            if (strings.isNotEmpty() || plurals.isNotEmpty() || stringArrays.isNotEmpty() ||
                hasColors || usesImageSource || usesFontSource
            ) {
                append("import dev.babananick.birch.resources.resourceCatalogKey\n")
            }
            if (androidHasNightDrawables) {
                append("import dev.babananick.birch.core.image.AndroidDrawableHandle\n")
            }
            append("\n// GENERATED by dev.babananick.birch.resources; DO NOT EDIT.\n")
            append("internal actual object ").append(objectName).append(" {\n")
            append("    public actual val catalog: ResourceCatalog = ResourceCatalog(\n")
            if (strings.size > CATALOG_CHUNK_SIZE) {
                append("        strings = buildStrings(),\n")
            } else {
                appendStringsCatalog(strings, "        ", "strings", packageName)
            }
            if (plurals.size > CATALOG_CHUNK_SIZE) {
                append("        plurals = buildPlurals(),\n")
            } else {
                appendPluralsCatalog(plurals, "        ", "plurals", packageName)
            }
            if (stringArrays.size > CATALOG_CHUNK_SIZE) {
                append("        stringArrays = buildStringArrays(),\n")
            } else {
                appendStringArraysCatalog(stringArrays, "        ", "stringArrays", packageName)
            }
            append("        fallbackLocale = ").append(kt(fallbackLocale)).append(",\n")
            if (packageName.isNotBlank()) {
                append("        moduleFallbacks = mapOf(").append(kt(packageName)).append(" to ")
                    .append(kt(fallbackLocale)).append("),\n")
            }
            append("    )\n\n")
            appendMediaCatalogActual(
                scanResult = scanResult,
                mediaBackend = mediaBackend,
                packageName = packageName,
                resObjectName = resObjectName,
                androidResReady = androidResReady,
                hasUniversalImages = hasUniversalImages,
                hasDensityImages = hasDensityImages,
            )
            if (strings.size > CATALOG_CHUNK_SIZE) appendChunkedStringsHelpers(strings, packageName)
            if (plurals.size > CATALOG_CHUNK_SIZE) appendChunkedPluralsHelpers(plurals, packageName)
            if (stringArrays.size > CATALOG_CHUNK_SIZE) appendChunkedStringArraysHelpers(stringArrays, packageName)
            append("}\n")
        }
    }

    @JvmStatic @Throws(IOException::class)
    fun writeKotlin(scanResult: ScanResult, outputDirectory: Path, packageName: String, objectName: String): Path {
        val outputFile = outputDirectory.resolve("$objectName.kt")
        Files.createDirectories(outputDirectory)
        Files.writeString(outputFile, generateKotlin(scanResult, packageName, objectName), StandardCharsets.UTF_8)
        return outputFile
    }

    // ---------- XML ----------

    private fun readStrings(resources: Element, locale: String, result: ScanResult) {
        for (element in resources.directChildren("string")) {
            val key = element.requiredName()
            val value = unescapeAndroid(element.textContentOrNull())
            putString(result.strings.getOrPut(key) { linkedMapOf() }, key, locale, value)
        }
    }

    private fun readPlurals(resources: Element, locale: String, result: ScanResult) {
        for (element in resources.directChildren("plurals")) {
            val key = element.requiredName()
            val categories = result.plurals
                .getOrPut(key) { linkedMapOf() }
                .getOrPut(locale) { EnumMap(PluralCategory::class.java) }
            for (item in element.directChildren("item")) {
                val quantity = item.getAttribute("quantity")
                val category = pluralCategory(quantity, key)
                require(category !in categories) { "Duplicate plural category $quantity for $key in $locale" }
                categories[category] = unescapeAndroid(item.textContentOrNull())
            }
        }
    }

    private fun readStringArrays(resources: Element, locale: String, result: ScanResult) {
        for (element in resources.directChildren("string-array")) {
            val key = element.requiredName()
            val byLocale = result.stringArrays.getOrPut(key) { linkedMapOf() }
            require(locale !in byLocale) { "Duplicate string-array $key for locale $locale" }
            val values = mutableListOf<String>()
            for (item in element.directChildren("item")) values += unescapeAndroid(item.textContentOrNull())
            byLocale[locale] = values.toList()
        }
    }

    private fun pluralCategory(quantity: String, key: String): PluralCategory = when (quantity) {
        "zero" -> PluralCategory.Zero
        "one" -> PluralCategory.One
        "two" -> PluralCategory.Two
        "few" -> PluralCategory.Few
        "many" -> PluralCategory.Many
        "other" -> PluralCategory.Other
        else -> throw IllegalArgumentException("Unknown plural quantity '$quantity' for $key")
    }

    internal fun unescapeAndroid(value: String): String {
        val trimmed = value.trim()
        val content = if (trimmed.length >= 2 && trimmed.startsWith("\"") && trimmed.endsWith("\"")) {
            trimmed.substring(1, trimmed.length - 1)
        } else {
            trimmed
        }
        val out = StringBuilder(content.length)
        var i = 0
        while (i < content.length) {
            val ch = content[i]
            if (ch == '\\' && i + 1 < content.length) {
                when (val next = content[i + 1]) {
                    'n' -> { out.append('\n'); i += 2 }
                    't' -> { out.append('\t'); i += 2 }
                    '\'' -> { out.append('\''); i += 2 }
                    '"' -> { out.append('"'); i += 2 }
                    '\\' -> { out.append('\\'); i += 2 }
                    '@' -> { out.append('@'); i += 2 }
                    '?' -> { out.append('?'); i += 2 }
                    ' ' -> { out.append(' '); i += 2 }
                    'u' -> {
                        if (i + 6 <= content.length) {
                            val hex = content.substring(i + 2, i + 6)
                            val code = hex.toIntOrNull(16)
                            if (code != null) {
                                out.append(code.toChar())
                                i += 6
                                continue
                            }
                        }
                        out.append('\\').append('u')
                        i += 2
                    }
                    else -> { out.append('\\').append(next); i += 2 }
                }
            } else {
                out.append(ch)
                i++
            }
        }
        return out.toString()
    }

    private fun putString(target: MutableMap<String, String>, key: String, locale: String, value: String) {
        require(locale !in target) { "Duplicate string $key for locale $locale" }
        target[locale] = value
    }

    // ---------- Locale qualifiers ----------

    @JvmStatic fun localeFromValuesDirectory(directoryName: String): String {
        val suffix = directoryName.removePrefix("values-")
        require(suffix.isNotEmpty()) { unsupportedQualifier(directoryName).message ?: "" }
        if (suffix == directoryName || suffix.isEmpty()) throw unsupportedQualifier(directoryName)
        if (suffix.startsWith("b+") || suffix.startsWith("B+")) return bcp47FromAndroidB(suffix.drop(2), directoryName)
        require(!suffix.contains("+")) { unsupportedQualifier(directoryName).message ?: "" }

        val parts = suffix.split("-")
        require(parts.isNotEmpty() && parts[0].isNotEmpty()) { unsupportedQualifier(directoryName).message ?: "" }
        rejectUnsupportedLeadingQualifier(parts[0], directoryName)
        val rawLang = parts[0].lowercase(Locale.ROOT)
        if (!Regex("^[a-z]{2,3}$").matches(rawLang)) throw unsupportedQualifier(directoryName)
        val normalizedLang = when (rawLang) {
            "in" -> "id"
            "iw" -> "he"
            "ji" -> "yi"
            else -> rawLang
        }
        val tag = StringBuilder(normalizedLang)
        var scriptSeen = false
        var regionSeen = false
        for (part in parts.drop(1)) {
            when {
                !scriptSeen && !regionSeen && part.length == 4 && part.all { it.isLetter() } -> {
                    tag.append('-').append(part.first().uppercaseChar()).append(part.drop(1).lowercase(Locale.ROOT))
                    scriptSeen = true
                }
                !regionSeen && part.length == 2 && part.all { it.isLetter() } -> {
                    tag.append('-').append(part.uppercase(Locale.ROOT))
                    regionSeen = true
                }
                !regionSeen && part.length == 3 && part.all { it.isDigit() } -> {
                    tag.append('-').append(part)
                    regionSeen = true
                }
                !regionSeen && part.length == 3 && part[0] == 'r' && part.drop(1).all { it.isLetter() } -> {
                    tag.append('-').append(part.drop(1).uppercase(Locale.ROOT))
                    regionSeen = true
                }
                else -> throw unsupportedQualifier(directoryName)
            }
        }
        return tag.toString()
    }

    private fun rejectUnsupportedLeadingQualifier(part: String, directoryName: String) {
        val normalized = part.lowercase(Locale.ROOT)
        if (normalized in setOf(
                "night", "notnight", "land", "port", "mdpi", "hdpi", "xhdpi", "xxhdpi", "xxxhdpi",
                "nodpi", "tvdpi", "anydpi", "small", "normal", "large", "xlarge",
            ) || normalized.matches(Regex("(sw|w|h)\\d+(dp|px)")) || normalized.startsWith("sw") && normalized.endsWith("dp")) {
            throw unsupportedQualifier(directoryName)
        }
    }

    private fun bcp47FromAndroidB(rest: String, directoryName: String): String {
        val parts = rest.split("+")
        require(parts.isNotEmpty() && parts[0].isNotEmpty()) { unsupportedQualifier(directoryName).message ?: "" }
        val tag = StringBuilder(parts[0].lowercase(Locale.ROOT))
        var scriptSeen = false
        var regionSeen = false
        for (part in parts.drop(1)) {
            when {
                !scriptSeen && !regionSeen && part.length == 4 && part.all { it.isLetter() } -> {
                    tag.append('-').append(part.first().uppercaseChar()).append(part.drop(1).lowercase(Locale.ROOT))
                    scriptSeen = true
                }
                !regionSeen && part.length == 2 && part.all { it.isLetter() } -> {
                    tag.append('-').append(part.uppercase(Locale.ROOT)); regionSeen = true
                }
                !regionSeen && part.length == 3 && part.all { it.isDigit() } -> { tag.append('-').append(part); regionSeen = true }
                else -> throw unsupportedQualifier(directoryName)
            }
        }
        return tag.toString()
    }

    private fun unsupportedQualifier(directoryName: String): IllegalArgumentException =
        IllegalArgumentException("Unsupported Android/resource qualifier on directory '$directoryName' (v1 supports locale only)")

    // ---------- Kotlin emission ----------

    private fun catalogKeyExpr(key: String, moduleAnchor: String?): String =
        if (moduleAnchor.isNullOrBlank()) kt(key)
        else "resourceCatalogKey(${kt(moduleAnchor)}, ${kt(key)})"

    private fun StringBuilder.appendStringsCatalog(
        values: Map<String, Map<String, String>>,
        indent: String,
        argumentName: String,
        moduleAnchor: String? = null,
    ) {
        append(indent).append(argumentName).append(" = ")
        if (values.isEmpty()) { append("emptyMap(),\n"); return }
        append("mapOf(\n")
        for ((key, localized) in values) {
            append(indent).append("    ").append(catalogKeyExpr(key, moduleAnchor)).append(" to mapOf(\n")
            for ((locale, template) in localized) {
                append(indent).append("        ").append(kt(locale)).append(" to ").append(kt(template)).append(",\n")
            }
            append(indent).append("    ),\n")
        }
        append(indent).append("),\n")
    }

    private fun StringBuilder.appendPluralsCatalog(
        values: Map<String, Map<String, Map<PluralCategory, String>>>,
        indent: String,
        argumentName: String,
        moduleAnchor: String? = null,
    ) {
        append(indent).append(argumentName).append(" = ")
        if (values.isEmpty()) { append("emptyMap(),\n"); return }
        append("mapOf(\n")
        for ((key, localized) in values) {
            append(indent).append("    ").append(catalogKeyExpr(key, moduleAnchor)).append(" to mapOf(\n")
            for ((locale, categories) in localized) {
                append(indent).append("        ").append(kt(locale)).append(" to mapOf(\n")
                for ((category, template) in categories) {
                    append(indent).append("            PluralCategory.").append(category.name).append(" to ").append(kt(template)).append(",\n")
                }
                append(indent).append("        ),\n")
            }
            append(indent).append("    ),\n")
        }
        append(indent).append("),\n")
    }

    private fun StringBuilder.appendStringArraysCatalog(
        values: Map<String, Map<String, List<String>>>,
        indent: String,
        argumentName: String,
        moduleAnchor: String? = null,
    ) {
        append(indent).append(argumentName).append(" = ")
        if (values.isEmpty()) { append("emptyMap(),\n"); return }
        append("mapOf(\n")
        for ((key, localized) in values) {
            append(indent).append("    ").append(catalogKeyExpr(key, moduleAnchor)).append(" to mapOf(\n")
            for ((locale, items) in localized) {
                append(indent).append("        ").append(kt(locale)).append(" to listOf(")
                append(items.joinToString(", ") { kt(it) })
                append("),\n")
            }
            append(indent).append("    ),\n")
        }
        append(indent).append("),\n")
    }

    private fun StringBuilder.appendChunkedStringsHelpers(
        values: Map<String, Map<String, String>>,
        moduleAnchor: String?,
    ) {
        val chunks = values.entries.chunked(CATALOG_CHUNK_SIZE)
        append("\n    private fun buildStrings(): Map<String, Map<String, String>> = buildMap {\n")
        for (i in chunks.indices) append("        putAll(buildStringsPart").append(i).append("())\n")
        append("    }\n")
        for ((i, chunk) in chunks.withIndex()) {
            append("\n    private fun buildStringsPart").append(i).append("(): Map<String, Map<String, String>> = mapOf(\n")
            for ((key, localized) in chunk) {
                append("        ").append(catalogKeyExpr(key, moduleAnchor)).append(" to mapOf(\n")
                for ((locale, template) in localized) {
                    append("            ").append(kt(locale)).append(" to ").append(kt(template)).append(",\n")
                }
                append("        ),\n")
            }
            append("    )\n")
        }
    }

    private fun StringBuilder.appendChunkedPluralsHelpers(
        values: Map<String, Map<String, Map<PluralCategory, String>>>,
        moduleAnchor: String?,
    ) {
        val chunks = values.entries.chunked(CATALOG_CHUNK_SIZE)
        append("\n    private fun buildPlurals(): Map<String, Map<String, Map<PluralCategory, String>>> = buildMap {\n")
        for (i in chunks.indices) append("        putAll(buildPluralsPart").append(i).append("())\n")
        append("    }\n")
        for ((i, chunk) in chunks.withIndex()) {
            append("\n    private fun buildPluralsPart").append(i).append("(): Map<String, Map<String, Map<PluralCategory, String>>> = mapOf(\n")
            for ((key, localized) in chunk) {
                append("        ").append(catalogKeyExpr(key, moduleAnchor)).append(" to mapOf(\n")
                for ((locale, categories) in localized) {
                    append("            ").append(kt(locale)).append(" to mapOf(\n")
                    for ((category, template) in categories) {
                        append("                PluralCategory.").append(category.name).append(" to ").append(kt(template)).append(",\n")
                    }
                    append("            ),\n")
                }
                append("        ),\n")
            }
            append("    )\n")
        }
    }

    private fun StringBuilder.appendChunkedStringArraysHelpers(
        values: Map<String, Map<String, List<String>>>,
        moduleAnchor: String?,
    ) {
        val chunks = values.entries.chunked(CATALOG_CHUNK_SIZE)
        append("\n    private fun buildStringArrays(): Map<String, Map<String, List<String>>> = buildMap {\n")
        for (i in chunks.indices) append("        putAll(buildStringArraysPart").append(i).append("())\n")
        append("    }\n")
        for ((i, chunk) in chunks.withIndex()) {
            append("\n    private fun buildStringArraysPart").append(i).append("(): Map<String, Map<String, List<String>>> = mapOf(\n")
            for ((key, localized) in chunk) {
                append("        ").append(catalogKeyExpr(key, moduleAnchor)).append(" to mapOf(\n")
                for ((locale, items) in localized) {
                    append("            ").append(kt(locale)).append(" to listOf(")
                    append(items.joinToString(", ") { kt(it) })
                    append("),\n")
                }
                append("        ),\n")
            }
            append("    )\n")
        }
    }

    private fun StringBuilder.appendTypedStringFormatters(
        values: Map<String, Map<String, String>>,
        objectName: String,
        visibility: String,
        fallbackLocale: String,
    ) {
        if (values.isEmpty()) return
        append("    ").append(visibility).append(" object strings {\n")
        val usedNames = mutableListOf<String>()
        for (key in values.keys.sorted()) {
            val translations = values.getValue(key)
            val baseTemplate = translations[fallbackLocale] ?: translations.values.firstOrNull() ?: ""
            val requirements = placeholderSignature(baseTemplate)
            val argumentCount = requirements.keys.maxOrNull() ?: 0
            val argumentDeclarations = mutableListOf<String>()
            val callArguments = mutableListOf<String>()
            for (index in 1..argumentCount) {
                val argumentName = "arg$index"
                val typeName = requirements[index]?.let { kotlinArgumentType(it) } ?: "Any?"
                argumentDeclarations += "$argumentName: $typeName"
                callArguments += argumentName
            }

            val functionName = kotlinFunctionName(key)
            require(functionName !in usedNames) { "Kotlin formatter collision for resource key $key -> $functionName" }
            usedNames += functionName

            append("        @Composable\n")
            append("        ").append(visibility).append(" fun ").append(functionName)
                .append(argumentDeclarations.joinToString(", ", "(", ")")).append(": String {\n")
            append("            return stringResource(").append(objectName).append(".string.").append(kotlinIdentifier(key))
            if (callArguments.isNotEmpty()) append(", ").append(callArguments.joinToString(", "))
            append(")\n")
            append("        }\n\n")
        }
        append("    }\n\n")
    }

    private fun kotlinArgumentType(type: PlaceholderType): String = when (type) {
        PlaceholderType.String -> "String"
        PlaceholderType.Integer -> "Long"
        PlaceholderType.Float -> "Double"
    }

    private fun kotlinFunctionName(key: String): String {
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
        // A resource named `when`/`object`/... must not emit `fun when()`, which
        // is a Kotlin parse error; backticks keep the facade callable as `when()`.
        return if (out.toString() in KOTLIN_HARD_KEYWORDS) "`$out`" else out.toString()
    }

    private val KOTLIN_HARD_KEYWORDS = setOf(
        "as", "break", "class", "continue", "do", "else", "false", "for", "fun", "if", "in",
        "interface", "is", "null", "object", "package", "return", "super", "this", "throw",
        "true", "try", "typealias", "typeof", "val", "var", "when", "while",
    )

    private fun StringBuilder.appendDescriptors(
        objectName: String,
        typeName: String,
        keys: Set<String>,
        visibility: String,
        moduleAnchor: String? = null,
    ) {
        append("    ").append(visibility).append(" object ").append(objectName).append(" {\n")
        val usedIdentifiers = mutableListOf<String>()
        for (key in keys.sorted()) {
            val identifier = kotlinIdentifier(key)
            require(identifier !in usedIdentifiers) { "Kotlin identifier collision for resource key $key -> $identifier" }
            usedIdentifiers += identifier
            append("        ").append(visibility).append(" val ").append(identifier).append(": ").append(typeName)
                .append(" = ").append(typeName).append("(").append(kt(key))
            if (!moduleAnchor.isNullOrEmpty()) append(", moduleAnchor = ").append(kt(moduleAnchor))
            append(")\n")
        }
        append("    }\n\n")
    }

    private fun kotlinIdentifier(key: String): String {
        var candidate = key.map { if (it.isLetterOrDigit() && it.code < 128 || it == '_') it else '_' }.joinToString("")
        if (candidate.isEmpty()) candidate = "_"
        if (candidate.first().isDigit()) candidate = "_$candidate"
        return "`$candidate`"
    }

    private fun StringBuilder.appendCommonMediaCatalog(scanResult: ScanResult, indent: String, moduleAnchor: String?) {
        if (scanResult.colors.isEmpty()) {
            append("ResourceMediaCatalog()")
            return
        }
        append("ResourceMediaCatalog(\n")
        appendColorsMap(scanResult.colors, "$indent    ", moduleAnchor)
        append(indent).append(")")
    }

    private fun StringBuilder.appendColorsMap(
        colors: Map<String, ColorAsset>,
        indent: String,
        moduleAnchor: String?,
    ) {
        if (colors.isEmpty()) return
        append(indent).append("colors = mapOf(\n")
        for (key in colors.keys.sorted()) {
            val color = colors.getValue(key)
            append(indent).append("    ").append(catalogKeyExpr(key, moduleAnchor)).append(" to LightDarkResource(light = ")
                .append(colorLiteral(color.light))
            if (color.dark != null) {
                append(", dark = ").append(colorLiteral(color.dark))
            }
            append("),\n")
        }
        append(indent).append("),\n")
    }

    private fun colorLiteral(normalizedHex: String): String {
        val raw = normalizedHex.removePrefix("#").uppercase(Locale.ROOT)
        val argb = if (raw.length == 6) "FF$raw" else raw
        return "Color(0x${argb}u)"
    }

    private data class UniversalImageEntry(
        val key: String,
        val light: ImageVariant,
        val dark: ImageVariant?,
    )

    private data class DensityImageEntry(
        val key: String,
        val light: Map<Float, ImageVariant>,
        val dark: Map<Float, ImageVariant>,
    )

    private data class PartitionedImages(
        val universal: List<UniversalImageEntry>,
        val density: List<DensityImageEntry>,
    )

    private fun partitionImageAssets(scanResult: ScanResult): PartitionedImages {
        val universal = mutableListOf<UniversalImageEntry>()
        val density = mutableListOf<DensityImageEntry>()
        for (key in scanResult.images.keys.sorted()) {
            val asset = scanResult.images.getValue(key)
            if (asset.variants.any { it.density != null }) {
                val lightVariants = asset.variants.filter { !it.dark }.ifEmpty { asset.variants }
                val darkVariants = asset.variants.filter { it.dark }
                density += DensityImageEntry(
                    key = key,
                    light = buildDensityMap(lightVariants),
                    dark = if (darkVariants.isEmpty()) emptyMap() else buildDensityMap(darkVariants),
                )
            } else {
                val light = asset.variants.firstOrNull { !it.dark } ?: asset.variants.first()
                val dark = asset.variants.firstOrNull { it.dark }?.takeIf { it != light }
                universal += UniversalImageEntry(key = key, light = light, dark = dark)
            }
        }
        return PartitionedImages(universal = universal, density = density)
    }

    private fun buildDensityMap(variants: List<ImageVariant>): Map<Float, ImageVariant> {
        val map = linkedMapOf<Float, ImageVariant>()
        for (variant in variants.sortedBy { it.density ?: Float.MAX_VALUE }) {
            val scale = variant.density ?: 1f
            if (scale !in map) map[scale] = variant
        }
        return map
    }

    private fun StringBuilder.appendMediaCatalogActual(
        scanResult: ScanResult,
        mediaBackend: MediaBackend,
        packageName: String,
        resObjectName: String,
        androidResReady: Boolean,
        hasUniversalImages: Boolean,
        hasDensityImages: Boolean,
    ) {
        if (mediaBackend == MediaBackend.Common) {
            append("    public actual val mediaCatalog: ResourceMediaCatalog = ")
            appendCommonMediaCatalog(scanResult, "    ", packageName)
            append("\n")
            return
        }

        val partitioned = partitionImageAssets(scanResult)
        val hasColors = scanResult.colors.isNotEmpty()
        val hasUniversal = partitioned.universal.isNotEmpty()
        val hasDensity = partitioned.density.isNotEmpty()
        val androidFonts = scanResult.fonts.values.filter { it.extension in setOf("ttf", "otf") }.sortedBy { it.key }
        val hasFonts = if (mediaBackend == MediaBackend.Android) androidFonts.isNotEmpty() else scanResult.fonts.isNotEmpty()
        val hasAnyAndroidMedia = androidResReady && (hasUniversal || hasDensity || hasFonts)

        if (mediaBackend == MediaBackend.Android && !hasAnyAndroidMedia) {
            append("    public actual val mediaCatalog: ResourceMediaCatalog = ")
            appendCommonMediaCatalog(scanResult, "    ", packageName)
            append("\n")
            return
        }

        append("    public actual val mediaCatalog: ResourceMediaCatalog by lazy {\n")
        if (mediaBackend == MediaBackend.Web) {
            append("        ").append(resObjectName).append("Web.registerRuntimeResources()\n")
        } else if (mediaBackend == MediaBackend.Desktop) {
            append("        BirchDesktopFileResources.ensureFileBackendRegistered()\n")
        }
        append("        ResourceMediaCatalog(\n")
        if (hasColors) appendColorsMap(scanResult.colors, "            ", packageName)

        when (mediaBackend) {
            MediaBackend.Web -> appendWebMediaEntries(partitioned, scanResult.fonts, packageName)
            MediaBackend.Desktop -> appendDesktopMediaEntries(partitioned, scanResult.fonts, packageName)
            MediaBackend.Android -> appendAndroidMediaEntries(partitioned, androidFonts, packageName)
            MediaBackend.Ios -> appendIosMediaEntries(partitioned, scanResult.fonts, resObjectName, packageName)
            MediaBackend.Jvm -> appendJvmMediaEntries(partitioned, scanResult.fonts, packageName)
            MediaBackend.Common -> {}
        }

        append("        )\n")
        append("    }\n")

        if (mediaBackend == MediaBackend.Jvm && (hasUniversalImages || hasDensityImages || hasFonts)) {
            append("\n    private fun loadClasspathBytes(path: String): ByteArray? =\n")
            append("        ").append(resObjectName).append("::class.java.classLoader?.getResourceAsStream(path)?.use { it.readBytes() }\n")
        }
    }

    private fun StringBuilder.appendWebMediaEntries(
        partitioned: PartitionedImages,
        fonts: Map<String, FontAsset>,
        moduleAnchor: String?,
    ) {
        if (partitioned.universal.isNotEmpty()) {
            append("            images = mapOf(\n")
            for (entry in partitioned.universal) {
                val lightUrl = "birch-resources/${BirchWebResourcesEmitter.imageUrl(entry.light)}"
                append("                ").append(catalogKeyExpr(entry.key, moduleAnchor)).append(" to LightDarkResource(light = ImageSource.PlatformHandle(")
                    .append(kt(lightUrl)).append(")")
                if (entry.dark != null) {
                    val darkUrl = "birch-resources/${BirchWebResourcesEmitter.imageUrl(entry.dark)}"
                    append(", dark = ImageSource.PlatformHandle(").append(kt(darkUrl)).append(")")
                }
                append("),\n")
            }
            append("            ),\n")
        }
        if (partitioned.density.isNotEmpty()) {
            append("            densityImages = mapOf(\n")
            for (entry in partitioned.density) {
                append("                ").append(catalogKeyExpr(entry.key, moduleAnchor)).append(" to LightDarkResource(\n")
                append("                    light = mapOf(")
                append(entry.light.entries.joinToString(", ") { (scale, v) ->
                    "${scale}f to ImageSource.PlatformHandle(${kt("birch-resources/${BirchWebResourcesEmitter.imageUrl(v)}")})"
                })
                append("),\n")
                if (entry.dark.isNotEmpty()) {
                    append("                    dark = mapOf(")
                    append(entry.dark.entries.joinToString(", ") { (scale, v) ->
                        "${scale}f to ImageSource.PlatformHandle(${kt("birch-resources/${BirchWebResourcesEmitter.imageUrl(v)}")})"
                    })
                    append("),\n")
                }
                append("                ),\n")
            }
            append("            ),\n")
        }
        if (fonts.isNotEmpty()) {
            append("            fonts = mapOf(\n")
            for (key in fonts.keys.sorted()) {
                val family = BirchWebResourcesEmitter.fontCssFamily(key)
                append("                ").append(catalogKeyExpr(key, moduleAnchor)).append(" to FontSource.Named(").append(kt(family)).append("),\n")
            }
            append("            ),\n")
        }
    }

    private fun StringBuilder.appendDesktopMediaEntries(
        partitioned: PartitionedImages,
        fonts: Map<String, FontAsset>,
        moduleAnchor: String?,
    ) {
        fun desktopHandleExpr(relPath: String): String =
            "ImageSource.PlatformHandle(BirchDesktopFileResources.resolveAssetPath(${kt(relPath)}) ?: ${kt("birch-resources/$relPath")})"

        if (partitioned.universal.isNotEmpty()) {
            append("            images = mapOf(\n")
            for (entry in partitioned.universal) {
                val lightRel = BirchDesktopResourcesEmitter.imageRelativePath(entry.key, entry.light)
                append("                ").append(catalogKeyExpr(entry.key, moduleAnchor)).append(" to LightDarkResource(light = ")
                    .append(desktopHandleExpr(lightRel))
                if (entry.dark != null) {
                    val darkRel = BirchDesktopResourcesEmitter.imageRelativePath(entry.key, entry.dark)
                    append(", dark = ").append(desktopHandleExpr(darkRel))
                }
                append("),\n")
            }
            append("            ),\n")
        }
        if (partitioned.density.isNotEmpty()) {
            append("            densityImages = mapOf(\n")
            for (entry in partitioned.density) {
                append("                ").append(catalogKeyExpr(entry.key, moduleAnchor)).append(" to LightDarkResource(\n")
                append("                    light = mapOf(")
                append(entry.light.entries.joinToString(", ") { (scale, v) ->
                    val rel = BirchDesktopResourcesEmitter.imageRelativePath(entry.key, v)
                    "${scale}f to ${desktopHandleExpr(rel)}"
                })
                append("),\n")
                if (entry.dark.isNotEmpty()) {
                    append("                    dark = mapOf(")
                    append(entry.dark.entries.joinToString(", ") { (scale, v) ->
                        val rel = BirchDesktopResourcesEmitter.imageRelativePath(entry.key, v)
                        "${scale}f to ${desktopHandleExpr(rel)}"
                    })
                    append("),\n")
                }
                append("                ),\n")
            }
            append("            ),\n")
        }
        if (fonts.isNotEmpty()) {
            append("            fonts = mapOf(\n")
            for (key in fonts.keys.sorted()) {
                val font = fonts.getValue(key)
                val rel = "fonts/${font.relativePath.substringAfterLast('/')}"
                append("                ").append(catalogKeyExpr(key, moduleAnchor))
                    .append(" to FontSource.FilePath(BirchDesktopFileResources.resolveAssetPath(${kt(rel)}) ?: ${kt("birch-resources/$rel")}),\n")
            }
            append("            ),\n")
        }
    }

    private fun StringBuilder.appendAndroidMediaEntries(
        partitioned: PartitionedImages,
        androidFonts: List<FontAsset>,
        moduleAnchor: String?,
    ) {
        fun androidHandle(key: String, hasNight: Boolean, dark: Boolean): String {
            val rName = "AndroidR.drawable.${key.replace('.', '_')}"
            return if (!hasNight) {
                "ImageSource.PlatformHandle($rName)"
            } else {
                "ImageSource.PlatformHandle(AndroidDrawableHandle($rName, darkMode = $dark))"
            }
        }

        if (partitioned.universal.isNotEmpty()) {
            append("            images = mapOf(\n")
            for (entry in partitioned.universal) {
                val hasNight = entry.dark != null
                append("                ").append(catalogKeyExpr(entry.key, moduleAnchor)).append(" to LightDarkResource(light = ")
                    .append(androidHandle(entry.key, hasNight, dark = false))
                if (hasNight) {
                    append(", dark = ").append(androidHandle(entry.key, hasNight = true, dark = true))
                }
                append("),\n")
            }
            append("            ),\n")
        }
        if (partitioned.density.isNotEmpty()) {
            append("            densityImages = mapOf(\n")
            for (entry in partitioned.density) {
                val hasNight = entry.dark.isNotEmpty()
                append("                ").append(catalogKeyExpr(entry.key, moduleAnchor)).append(" to LightDarkResource(\n")
                append("                    light = mapOf(")
                append(entry.light.keys.joinToString(", ") { scale ->
                    "${scale}f to ${androidHandle(entry.key, hasNight, dark = false)}"
                })
                append("),\n")
                if (hasNight) {
                    append("                    dark = mapOf(")
                    append(entry.dark.keys.joinToString(", ") { scale ->
                        "${scale}f to ${androidHandle(entry.key, hasNight = true, dark = true)}"
                    })
                    append("),\n")
                }
                append("                ),\n")
            }
            append("            ),\n")
        }
        if (androidFonts.isNotEmpty()) {
            append("            fonts = mapOf(\n")
            for (font in androidFonts) {
                append("                ").append(catalogKeyExpr(font.key, moduleAnchor))
                    .append(" to FontSource.PlatformHandle(AndroidR.font.").append(font.key.replace('.', '_')).append("),\n")
            }
            append("            ),\n")
        }
    }

    private fun StringBuilder.appendIosMediaEntries(
        partitioned: PartitionedImages,
        fonts: Map<String, FontAsset>,
        resObjectName: String,
        moduleAnchor: String?,
    ) {
        if (partitioned.universal.isNotEmpty()) {
            append("            images = buildMap {\n")
            for (entry in partitioned.universal) {
                val id = kotlinIdentifier(entry.key)
                append("                ").append(resObjectName).append(".image.").append(id)
                    .append(".toUIImage(darkMode = false)?.let { light ->\n")
                if (entry.dark != null) {
                    append("                    val dark = ").append(resObjectName).append(".image.").append(id)
                        .append(".toUIImage(darkMode = true)?.let { ImageSource.PlatformHandle(it) }\n")
                    append("                    put(").append(catalogKeyExpr(entry.key, moduleAnchor))
                        .append(", LightDarkResource(light = ImageSource.PlatformHandle(light), dark = dark))\n")
                } else {
                    append("                    put(").append(catalogKeyExpr(entry.key, moduleAnchor))
                        .append(", LightDarkResource(light = ImageSource.PlatformHandle(light)))\n")
                }
                append("                }\n")
            }
            append("            },\n")
        }
        if (partitioned.density.isNotEmpty()) {
            append("            densityImages = buildMap {\n")
            for (entry in partitioned.density) {
                val id = kotlinIdentifier(entry.key)
                append("                ").append(resObjectName).append(".image.").append(id)
                    .append(".toUIImage(darkMode = false)?.let { light ->\n")
                append("                    val lightHandle = ImageSource.PlatformHandle(light)\n")
                append("                    val lightVariants: DensityImageVariants = mapOf(")
                append(entry.light.keys.joinToString(", ") { "${it}f to lightHandle" })
                append(")\n")
                if (entry.dark.isNotEmpty()) {
                    append("                    val darkHandle = ").append(resObjectName).append(".image.").append(id)
                        .append(".toUIImage(darkMode = true)?.let { ImageSource.PlatformHandle(it) }\n")
                    append("                    val darkVariants: DensityImageVariants? = darkHandle?.let { d -> mapOf(")
                    append(entry.dark.keys.joinToString(", ") { "${it}f to d" })
                    append(") }\n")
                    append("                    put(").append(catalogKeyExpr(entry.key, moduleAnchor))
                        .append(", LightDarkResource(light = lightVariants, dark = darkVariants))\n")
                } else {
                    append("                    put(").append(catalogKeyExpr(entry.key, moduleAnchor))
                        .append(", LightDarkResource(light = lightVariants))\n")
                }
                append("                }\n")
            }
            append("            },\n")
        }
        if (fonts.isNotEmpty()) {
            append("            fonts = buildMap {\n")
            for (key in fonts.keys.sorted()) {
                val id = kotlinIdentifier(key)
                append("                ").append(resObjectName).append("Apple.fontFamily(")
                    .append(resObjectName).append(".font.").append(id)
                    .append(")?.let { put(").append(catalogKeyExpr(key, moduleAnchor)).append(", FontSource.Named(it)) }\n")
            }
            append("            },\n")
        }
    }

    private fun StringBuilder.appendJvmMediaEntries(
        partitioned: PartitionedImages,
        fonts: Map<String, FontAsset>,
        packageName: String,
    ) {
        val pkgPath = packageName.replace('.', '/')
        if (partitioned.universal.isNotEmpty()) {
            append("            images = buildMap {\n")
            for (entry in partitioned.universal) {
                val lightCp = "birch-resources/$pkgPath/${entry.light.relativePath}"
                append("                loadClasspathBytes(").append(kt(lightCp)).append(")?.let { light ->\n")
                if (entry.dark != null) {
                    val darkCp = "birch-resources/$pkgPath/${entry.dark.relativePath}"
                    append("                    val dark = loadClasspathBytes(").append(kt(darkCp))
                        .append(")?.let { ImageSource.Bytes(it) }\n")
                    append("                    put(").append(catalogKeyExpr(entry.key, packageName))
                        .append(", LightDarkResource(light = ImageSource.Bytes(light), dark = dark))\n")
                } else {
                    append("                    put(").append(catalogKeyExpr(entry.key, packageName))
                        .append(", LightDarkResource(light = ImageSource.Bytes(light)))\n")
                }
                append("                }\n")
            }
            append("            },\n")
        }
        if (partitioned.density.isNotEmpty()) {
            append("            densityImages = buildMap {\n")
            for (entry in partitioned.density) {
                append("                val lightVariants: DensityImageVariants = buildMap {\n")
                for ((scale, v) in entry.light) {
                    val cp = "birch-resources/$pkgPath/${v.relativePath}"
                    append("                    loadClasspathBytes(").append(kt(cp))
                        .append(")?.let { put(${scale}f, ImageSource.Bytes(it)) }\n")
                }
                append("                }\n")
                if (entry.dark.isNotEmpty()) {
                    append("                val darkVariants: DensityImageVariants? = buildMap {\n")
                    for ((scale, v) in entry.dark) {
                        val cp = "birch-resources/$pkgPath/${v.relativePath}"
                        append("                    loadClasspathBytes(").append(kt(cp))
                            .append(")?.let { put(${scale}f, ImageSource.Bytes(it)) }\n")
                    }
                    append("                }.takeIf { it.isNotEmpty() }\n")
                    append("                if (lightVariants.isNotEmpty()) {\n")
                    append("                    put(").append(catalogKeyExpr(entry.key, packageName))
                        .append(", LightDarkResource(light = lightVariants, dark = darkVariants))\n")
                    append("                }\n")
                } else {
                    append("                if (lightVariants.isNotEmpty()) {\n")
                    append("                    put(").append(catalogKeyExpr(entry.key, packageName))
                        .append(", LightDarkResource(light = lightVariants))\n")
                    append("                }\n")
                }
            }
            append("            },\n")
        }
        if (fonts.isNotEmpty()) {
            append("            fonts = buildMap {\n")
            for (key in fonts.keys.sorted()) {
                val font = fonts.getValue(key)
                val cp = "birch-resources/$pkgPath/${font.relativePath}"
                append("                loadClasspathBytes(").append(kt(cp))
                    .append(")?.let { put(").append(catalogKeyExpr(key, packageName))
                    .append(", FontSource.Bytes(it, familyHint = ").append(kt(key)).append(")) }\n")
            }
            append("            },\n")
        }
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
            '\b' -> append("\\b")
            else -> append(c)
        }
        append('"')
    }
}
