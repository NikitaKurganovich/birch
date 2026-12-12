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
    ): String = buildString {
        append("package ").append(packageName).append("\n\n")
        append("import androidx.compose.runtime.Composable\n")
        if (scanResult.colors.isNotEmpty()) append("import dev.babananick.birch.resources.ColorResource\n")
        if (scanResult.images.isNotEmpty()) append("import dev.babananick.birch.resources.DrawableResource\n")
        if (scanResult.files.isNotEmpty()) append("import dev.babananick.birch.resources.FileResource\n")
        if (scanResult.fonts.isNotEmpty()) append("import dev.babananick.birch.resources.FontResource\n")
        append("import dev.babananick.birch.resources.PluralCategory\n")
        append("import dev.babananick.birch.resources.PluralResource\n")
        append("import dev.babananick.birch.resources.ResourceCatalog\n")
        append("import dev.babananick.birch.resources.StringArrayResource\n")
        append("import dev.babananick.birch.resources.StringResource\n")
        append("import dev.babananick.birch.resources.stringResource\n\n")
        append("// GENERATED by dev.babananick.birch.resources; DO NOT EDIT.\n")
        if (catalogDataObjectName != null) {
            append("/**\n * Per-platform catalog data: web compilations ship only inlined locales;\n")
            append(" * other targets keep every locale (see [generateCatalogData]).\n")
            append(" */\n")
            append("internal expect object ").append(catalogDataObjectName).append(" {\n")
            append("    public val catalog: ResourceCatalog\n")
            append("}\n\n")
        }
        append(visibility).append(" object ").append(objectName).append(" {\n")
        if (catalogDataObjectName != null) {
            append("    ").append(visibility).append(" val catalog: ResourceCatalog get() = ")
                .append(catalogDataObjectName).append(".catalog\n\n")
        } else {
            append("    ").append(visibility).append(" val catalog: ResourceCatalog = ResourceCatalog(\n")
            appendStringsCatalog(scanResult.strings, "        ", "strings")
            appendPluralsCatalog(scanResult.plurals, "        ", "plurals")
            appendStringArraysCatalog(scanResult.stringArrays, "        ", "stringArrays")
            append("        fallbackLocale = ").append(kt(fallbackLocale)).append(",\n")
            append("    )\n\n")
        }
        appendDescriptors("string", "StringResource", scanResult.strings.keys, visibility)
        appendDescriptors("plural", "PluralResource", scanResult.plurals.keys, visibility)
        appendDescriptors("stringArray", "StringArrayResource", scanResult.stringArrays.keys, visibility)
        if (scanResult.colors.isNotEmpty()) appendDescriptors("color", "ColorResource", scanResult.colors.keys, visibility)
        if (scanResult.images.isNotEmpty()) appendDescriptors("image", "DrawableResource", scanResult.images.keys, visibility)
        if (scanResult.fonts.isNotEmpty()) appendDescriptors("font", "FontResource", scanResult.fonts.keys, visibility)
        if (scanResult.files.isNotEmpty()) {
            // moduleAnchor = package: the JVM file backend resolves classpath
            // entries under `birch-resources/<package path>/files/<key>` and
            // same-named files in different modules stay unambiguous.
            appendDescriptors("file", "FileResource", scanResult.files.keys, visibility, packageName)
        }
        appendTypedStringFormatters(scanResult.strings, objectName, visibility, fallbackLocale)
        append("}\n")
    }

    /**
     * Per-source-set `actual` backing [generateKotlin] with
     * [catalogDataObjectName]. [locales] `null` keeps every locale (non-web
     * targets); a non-null set filters the shipped locales (web targets carry
     * only inlined locales, async ones load through `preloadLocale`).
     */
    @JvmStatic fun generateCatalogData(
        scanResult: ScanResult,
        packageName: String,
        objectName: String,
        fallbackLocale: String,
        locales: Set<String>?,
    ): String {
        fun <V> filterTranslations(translations: Map<String, V>): Map<String, V> =
            if (locales == null) translations else translations.filterKeys { it in locales || it == fallbackLocale }

        val strings = scanResult.strings.mapValues { (_, value) -> filterTranslations(value) }
            .filterValues { it.isNotEmpty() }
        val plurals = scanResult.plurals.mapValues { (_, value) -> filterTranslations(value) }
            .filterValues { it.isNotEmpty() }
        val stringArrays = scanResult.stringArrays.mapValues { (_, value) -> filterTranslations(value) }
            .filterValues { it.isNotEmpty() }

        return buildString {
            append("package ").append(packageName).append("\n\n")
            append("import dev.babananick.birch.resources.PluralCategory\n")
            append("import dev.babananick.birch.resources.ResourceCatalog\n\n")
            append("// GENERATED by dev.babananick.birch.resources; DO NOT EDIT.\n")
            append("internal actual object ").append(objectName).append(" {\n")
            append("    public actual val catalog: ResourceCatalog = ResourceCatalog(\n")
            appendStringsCatalog(strings, "        ", "strings")
            appendPluralsCatalog(plurals, "        ", "plurals")
            appendStringArraysCatalog(stringArrays, "        ", "stringArrays")
            append("        fallbackLocale = ").append(kt(fallbackLocale)).append(",\n")
            append("    )\n")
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
            val value = unescapeAndroid(element.textContentOrNull()).trim()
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
                categories[category] = unescapeAndroid(item.textContentOrNull()).trim()
            }
        }
    }

    private fun readStringArrays(resources: Element, locale: String, result: ScanResult) {
        for (element in resources.directChildren("string-array")) {
            val key = element.requiredName()
            val byLocale = result.stringArrays.getOrPut(key) { linkedMapOf() }
            require(locale !in byLocale) { "Duplicate string-array $key for locale $locale" }
            val values = mutableListOf<String>()
            for (item in element.directChildren("item")) values += unescapeAndroid(item.textContentOrNull()).trim()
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

    private fun unescapeAndroid(value: String): String {
        var result = value
            .replace("\\n", "\n")
            .replace("\\t", "\t")
            .replace("\\'", "'")
            .replace("\\\"", "\"")
            .replace("\\@", "@")
            .replace("\\?", "?")
            .replace("\\ ", " ")
            .replace("\\\\", "\\")
        if (result.length >= 2 && result.startsWith("\"") && result.endsWith("\"")) {
            result = result.substring(1, result.length - 1)
        }
        return result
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

    private fun StringBuilder.appendStringsCatalog(values: Map<String, Map<String, String>>, indent: String, argumentName: String) {
        append(indent).append(argumentName).append(" = ")
        if (values.isEmpty()) { append("emptyMap(),\n"); return }
        append("mapOf(\n")
        for ((key, localized) in values) {
            append(indent).append("    ").append(kt(key)).append(" to mapOf(\n")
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
    ) {
        append(indent).append(argumentName).append(" = ")
        if (values.isEmpty()) { append("emptyMap(),\n"); return }
        append("mapOf(\n")
        for ((key, localized) in values) {
            append(indent).append("    ").append(kt(key)).append(" to mapOf(\n")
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

    private fun StringBuilder.appendStringArraysCatalog(values: Map<String, Map<String, List<String>>>, indent: String, argumentName: String) {
        append(indent).append(argumentName).append(" = ")
        if (values.isEmpty()) { append("emptyMap(),\n"); return }
        append("mapOf(\n")
        for ((key, localized) in values) {
            append(indent).append("    ").append(kt(key)).append(" to mapOf(\n")
            for ((locale, items) in localized) {
                append(indent).append("        ").append(kt(locale)).append(" to listOf(")
                append(items.joinToString(", ") { kt(it) })
                append("),\n")
            }
            append(indent).append("    ),\n")
        }
        append(indent).append("),\n")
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
        return out.toString()
    }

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
