package dev.babananick.birch.resources.gradle

import com.android.ide.common.vectordrawable.Svg2Vector
import dev.babananick.birch.resources.PlaceholderPart
import dev.babananick.birch.resources.PlaceholderType
import dev.babananick.birch.resources.parsePlaceholders
import java.io.IOException
import java.nio.charset.StandardCharsets
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.StandardCopyOption
import java.util.Locale
import java.util.stream.Collectors
import kotlin.io.path.isDirectory
import kotlin.io.path.isRegularFile
import kotlin.io.path.name
import org.gradle.api.DefaultTask
import org.gradle.api.GradleException
import org.gradle.api.file.DirectoryProperty
import org.gradle.api.provider.Property
import org.gradle.api.tasks.CacheableTask
import org.gradle.api.tasks.IgnoreEmptyDirectories
import org.gradle.api.tasks.Input
import org.gradle.api.tasks.InputFiles
import org.gradle.api.tasks.Optional
import org.gradle.api.tasks.OutputDirectory
import org.gradle.api.tasks.PathSensitive
import org.gradle.api.tasks.PathSensitivity
import org.gradle.api.tasks.TaskAction

/** Android `res/` output: localized values, drawable vectors/rasters, and bundled fonts. */
@CacheableTask
abstract class GenerateBirchResourcesAndroidResTask : DefaultTask() {
    @get:InputFiles @get:Optional @get:PathSensitive(PathSensitivity.RELATIVE)
    abstract val inputDir: DirectoryProperty

    @get:OutputDirectory abstract val outputDir: DirectoryProperty
    @get:Input abstract val fallbackLocale: Property<String>

    @TaskAction @Throws(IOException::class)
    fun generate() {
        val input = if (inputDir.isPresent) inputDir.asFile.get().toPath() else null
        val output = outputDir.asFile.get().toPath()
        if (output.isDirectory()) {
            val stale = Files.walk(output).use { stream ->
                stream.sorted(Comparator.reverseOrder()).collect(java.util.stream.Collectors.toList())
            }
            for (path in stale) if (path != output) Files.deleteIfExists(path)
        }
        Files.createDirectories(output)
        if (input == null || !input.isDirectory()) return

        // Surface asset-scan + placeholder diagnostics like the other generators;
        // silently dropping them shipped broken res/ output.
        val diagnostics = mutableListOf<String>()
        val scan = BirchResourcesGenerator.scan(input, fallbackLocale.get(), diagnostics)
        diagnostics += BirchResourcesGenerator.validate(scan, fallbackLocale.get())
        if (diagnostics.isNotEmpty()) throw GradleException("Birch resource validation failed:\n - " + diagnostics.joinToString("\n - "))
        writeValues(scan, output, fallbackLocale.get())
        writeColors(scan, output)
        copyDrawables(input, output)
        copyFonts(input, output)
    }

    /**
     * `values/colors.xml` / `values-night/colors.xml` from the scan — aapt2
     * consumes these like any other value resource; without them scanned
     * colors never reach Android consumers.
     */
    private fun writeColors(scan: BirchResourcesGenerator.ScanResult, outputRoot: Path) {
        if (scan.colors.isEmpty()) return
        val light = scan.colors.values.filter { it.light.isNotEmpty() }
        if (light.isNotEmpty()) {
            val valuesDir = outputRoot.resolve("values")
            Files.createDirectories(valuesDir)
            Files.writeString(
                valuesDir.resolve("colors.xml"),
                colorsXml(light.associate { it.key to it.light }),
                StandardCharsets.UTF_8,
            )
        }
        val dark = scan.colors.values.mapNotNull { color -> color.dark?.let { color.key to it } }.toMap()
        if (dark.isNotEmpty()) {
            val nightDir = outputRoot.resolve("values-night")
            Files.createDirectories(nightDir)
            Files.writeString(
                nightDir.resolve("colors.xml"),
                colorsXml(dark),
                StandardCharsets.UTF_8,
            )
        }
    }

    private fun colorsXml(colors: Map<String, String>): String = buildString {
        append("<?xml version=\"1.0\" encoding=\"utf-8\"?>\n<resources>\n")
        for ((key, value) in colors) {
            append("    <color name=\"").append(xmlEscape(key)).append("\">").append(value).append("</color>\n")
        }
        append("</resources>\n")
    }

    private fun writeValues(scan: BirchResourcesGenerator.ScanResult, outputRoot: Path, fallbackLocale: String) {
        val locales = mutableListOf<String>()
        for (translations in scan.strings.values) locales += translations.keys
        for (translations in scan.plurals.values) locales += translations.keys
        for (translations in scan.stringArrays.values) locales += translations.keys
        locales.sort()
        val outputLocales = mutableListOf(fallbackLocale)
        for (locale in locales) if (locale !in outputLocales) outputLocales += locale

        for (locale in outputLocales) {
            val base = locale == fallbackLocale
            val directoryName = if (base) "values" else valuesDirectoryName(locale)
            val xml = StringBuilder("<?xml version=\"1.0\" encoding=\"utf-8\"?>\n<resources>\n")

            for ((key, translations) in scan.strings) {
                val value = translations[locale] ?: continue
                appendString(xml, key, value)
            }
            for ((key, translations) in scan.plurals) {
                val categories = translations[locale] ?: continue
                if (categories.isEmpty()) continue
                xml.append("    <plurals name=\"").append(xmlEscape(key)).append("\">\n")
                for ((category, template) in categories) {
                    val quantity = category.name.lowercase(Locale.ROOT)
                    xml.append("        <item quantity=\"").append(quantity).append("\">")
                        .append(androidXmlEscape(androidFormatted(template))).append("</item>\n")
                }
                xml.append("    </plurals>\n")
            }
            for ((key, translations) in scan.stringArrays) {
                val items = translations[locale] ?: continue
                xml.append("    <string-array name=\"").append(xmlEscape(key)).append("\">\n")
                for (item in items) xml.append("        <item>").append(androidXmlEscape(item)).append("</item>\n")
                xml.append("    </string-array>\n")
            }
            xml.append("</resources>\n")
            val hasResources = scan.strings.values.any { locale in it } ||
                scan.plurals.values.any { locale in it } || scan.stringArrays.values.any { locale in it }
            if (!hasResources) continue
            val valuesDir = outputRoot.resolve(directoryName)
            Files.createDirectories(valuesDir)
            Files.writeString(valuesDir.resolve("strings.xml"), xml.toString(), StandardCharsets.UTF_8)
        }
    }

    private fun appendString(xml: StringBuilder, key: String, value: String) {
        xml.append("    <string name=\"").append(xmlEscape(key)).append("\">")
            .append(androidXmlEscape(androidFormatted(value))).append("</string>\n")
    }

    /**
     * Rewrites `%s %d` (implicit) templates into aapt2's required positional
     * form (`%1$s %2$d`). AAPT2 rejects multiple implicit substitutions, so a
     * template that validated in Birch previously failed the Android build.
     */
    private fun androidFormatted(value: String): String = try {
        parsePlaceholders(value).joinToString("") { part ->
            when (part) {
                is PlaceholderPart.Literal -> part.text
                is PlaceholderPart.Percent -> "%%"
                is PlaceholderPart.Argument -> buildString {
                    append('%').append(part.argumentIndex).append('$')
                    part.precision?.let { append('.').append(it) }
                    append(
                        when (part.type) {
                            PlaceholderType.String -> 's'
                            PlaceholderType.Integer -> 'd'
                            PlaceholderType.Float -> 'f'
                        },
                    )
                }
            }
        }
    } catch (_: IllegalArgumentException) {
        value
    }

    /**
     * Escapes for aapt's resource-string syntax *and* XML. Entities alone are
     * not enough: aapt decodes `&quot;`/`&apos;` to bare quotes and then drops
     * unescaped `"` (stripping whitespace semantics), so quotes, apostrophes,
     * backslashes, and a leading `@`/`?` need backslash escapes. Backslash
     * escaping runs first so the `\n`/`\t` escapes introduced afterwards are
     * not double-escaped.
     */
    private fun androidXmlEscape(value: String): String {
        val backslashEscaped = buildString(value.length) {
            var index = 0
            if (value.startsWith("@") || value.startsWith("?")) {
                append('\\')
                append(value[0])
                index = 1
            }
            for (c in value.substring(index)) when (c) {
                '\\' -> append("\\\\")
                '\'' -> append("\\'")
                '"' -> append("\\\"")
                else -> append(c)
            }
        }
        return backslashEscaped
            .replace("\n", "\\n")
            .replace("\t", "\\t")
            .replace("&", "&amp;")
            .replace("<", "&lt;")
            .replace(">", "&gt;")
    }

    companion object {
        private val ANDROID_RESOURCE_FILE_NAME: Regex = Regex("^[a-z0-9_]+\\.[a-z0-9]+$")

        @JvmStatic fun valuesDirectoryName(locale: String): String {
            val parts = locale.split("-")
            if (parts.size == 1) return "values-" + parts[0].lowercase(Locale.ROOT)
            val language = parts[0].lowercase(Locale.ROOT)
            if (parts.size == 2) {
                val rest = parts[1]
                if (rest.length == 4 && rest.all { it.isLetter() }) {
                    return "values-b+$language+" + rest.first().uppercaseChar() + rest.drop(1).lowercase(Locale.ROOT)
                }
                if (rest.length == 2 && rest.all { it.isLetter() }) return "values-$language-r${rest.uppercase(Locale.ROOT)}"
                if (rest.length == 3 && rest.all { it.isDigit() }) return "values-b+$language+$rest"
                return "values-b+$language+$rest"
            }
            val tag = StringBuilder("values-b+$language")
            for (part in parts.drop(1)) tag.append('+').append(part)
            return tag.toString()
        }
    }

    private fun copyDrawables(input: Path, outputRoot: Path) {
        val drawableDirs = Files.list(input).use { stream ->
            stream.filter { it.isDirectory() }
                .filter { it.name == "drawable" || it.name.startsWith("drawable-") }
                .sorted(Comparator.comparing { it.name }).collect(Collectors.toList())
        }
        for (drawableDir in drawableDirs) {
            val directoryName = normalizeDrawableDirectoryName(drawableDir.name)
            val outputDir = outputRoot.resolve(directoryName)
            val files = Files.list(drawableDir).use { stream ->
                stream.filter { it.isRegularFile() }.sorted(Comparator.comparing { it.name }).collect(Collectors.toList())
            }
            for (source in files) {
                val fileName = source.name
                validateAndroidResourceFileName(fileName, source)
                val lowerName = fileName.lowercase(Locale.ROOT)
                if (lowerName.endsWith(".svg")) {
                    val target = outputDir.resolve(fileName.dropLast(4) + ".xml")
                    Files.createDirectories(outputDir)
                    if (Files.exists(target)) throw IOException("Drawable output collision for $source -> $target")
                    convertSvg(source, target)
                } else {
                    val target = outputDir.resolve(fileName)
                    Files.createDirectories(outputDir)
                    Files.copy(source, target)
                }
            }
        }
    }

    /**
     * aapt2 rejects resource file names outside `[a-z0-9_.]` (e.g.
     * `Inter-Bold.ttf`); fail at generation time with an actionable message
     * instead of a cryptic aapt error later.
     */
    private fun validateAndroidResourceFileName(fileName: String, source: Path) {
        if (!ANDROID_RESOURCE_FILE_NAME.matches(fileName)) {
            throw IOException(
                "Android resource file name '$fileName' ($source) is invalid: aapt2 requires [a-z0-9_.] " +
                    "(lowercase letters, digits, underscore, dot). Rename the file in birchResources.",
            )
        }
    }

    private fun convertSvg(source: Path, target: Path) {
        try {
            Files.newOutputStream(target).use { output ->
                val diagnostic = Svg2Vector.parseSvgToXml(source, output)
                if (diagnostic.isNotEmpty()) logger.warn("Svg2Vector diagnostic for {}: {}", source, diagnostic)
            }
            val size = Files.size(target)
            if (size == 0L || !Files.readString(target, StandardCharsets.UTF_8).contains("<vector")) {
                Files.deleteIfExists(target)
                throw IOException("Svg2Vector produced empty or invalid vector XML for $source")
            }
        } catch (e: Exception) {
            Files.deleteIfExists(target)
            throw IOException("Could not convert SVG drawable $source: ${e.message}", e)
        }
    }

    private fun copyFonts(input: Path, outputRoot: Path) {
        val fontDir = input.resolve("font")
        if (!fontDir.isDirectory()) return
        val outputDir = outputRoot.resolve("font")
        val files = Files.list(fontDir).use { stream ->
            stream.filter { it.isRegularFile() }.sorted(Comparator.comparing { it.name }).collect(Collectors.toList())
        }
        for (source in files) {
            val lower = source.name.lowercase(Locale.ROOT)
            if (!lower.endsWith(".ttf") && !lower.endsWith(".otf")) continue
            validateAndroidResourceFileName(source.name, source)
            Files.createDirectories(outputDir)
            Files.copy(source, outputDir.resolve(source.name), StandardCopyOption.REPLACE_EXISTING)
        }
    }

    /** Normalizes drawable qualifier order so aapt2 sees night/notnight before density (e.g. drawable-xhdpi-night -> drawable-night-xhdpi). */
    private fun normalizeDrawableDirectoryName(directoryName: String): String {
        if (directoryName == "drawable" || !directoryName.startsWith("drawable-")) return directoryName
        val parts = directoryName.removePrefix("drawable-").split('-').filter { it.isNotEmpty() }
        val night = parts.filter { it == "night" || it == "notnight" }
        if (night.isEmpty()) return directoryName
        val others = parts.filter { it != "night" && it != "notnight" }
        return "drawable-" + (night + others).joinToString("-")
    }

    private fun xmlEscape(value: String): String = value
        .replace("&", "&amp;")
        .replace("<", "&lt;")
        .replace(">", "&gt;")
        .replace("\"", "&quot;")
        .replace("'", "&apos;")
}

/**
 * Android `assets/` output for raw file resources: stages every
 * `birchResources/files/<subpath>` into `assets/birchResources/files/<subpath>`
 * — the layout `FileResource.readBytes()` resolves on Android. `res/` cannot
 * carry raw files, so without this task every file resource read throws.
 */
@CacheableTask
abstract class GenerateBirchResourcesAndroidAssetsTask : DefaultTask() {
    @get:InputFiles @get:Optional @get:IgnoreEmptyDirectories @get:PathSensitive(PathSensitivity.RELATIVE)
    abstract val inputDir: DirectoryProperty

    @get:Input @get:Optional abstract val packageName: Property<String>

    @get:OutputDirectory abstract val outputDir: DirectoryProperty

    @TaskAction @Throws(IOException::class)
    fun generate() {
        val input = if (inputDir.isPresent) inputDir.asFile.get().toPath() else null
        val output = outputDir.asFile.get().toPath()
        if (output.isDirectory()) {
            val stale = Files.walk(output).use { stream -> stream.sorted(Comparator.reverseOrder()).collect(Collectors.toList()) }
            for (path in stale) if (path != output) Files.deleteIfExists(path)
        }
        val filesRoot = input?.resolve("files") ?: return
        if (!Files.isDirectory(filesRoot)) return
        val baseDir = output.resolve("birchResources")
        val anchor = packageName.orNull?.trim()?.takeIf { it.isNotEmpty() }?.replace('.', '/')
        val targetRoot = (if (anchor != null) baseDir.resolve(anchor) else baseDir).resolve("files")
        Files.walk(filesRoot).use { stream ->
            for (source in stream.filter { Files.isRegularFile(it) }.sorted().collect(Collectors.toList())) {
                val relative = filesRoot.relativize(source)
                val target = targetRoot.resolve(relative.toString())
                Files.createDirectories(target.parent)
                Files.copy(source, target, StandardCopyOption.REPLACE_EXISTING)
            }
        }
    }
}
