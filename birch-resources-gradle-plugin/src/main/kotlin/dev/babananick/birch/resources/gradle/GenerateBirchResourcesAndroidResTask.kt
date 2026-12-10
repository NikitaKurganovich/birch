package dev.babananick.birch.resources.gradle

import com.android.ide.common.vectordrawable.Svg2Vector
import java.io.IOException
import java.nio.charset.StandardCharsets
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.StandardCopyOption
import java.util.Locale
import kotlin.io.path.isDirectory
import kotlin.io.path.isRegularFile
import kotlin.io.path.name
import org.gradle.api.DefaultTask
import org.gradle.api.file.DirectoryProperty
import org.gradle.api.provider.Property
import org.gradle.api.tasks.CacheableTask
import org.gradle.api.tasks.Input
import org.gradle.api.tasks.InputDirectory
import org.gradle.api.tasks.Optional
import org.gradle.api.tasks.OutputDirectory
import org.gradle.api.tasks.PathSensitive
import org.gradle.api.tasks.PathSensitivity
import org.gradle.api.tasks.TaskAction

/** Android `res/` output: localized values, drawable vectors/rasters, and bundled fonts. */
@CacheableTask
abstract class GenerateBirchResourcesAndroidResTask : DefaultTask() {
    @get:InputDirectory @get:Optional @get:PathSensitive(PathSensitivity.RELATIVE)
    abstract val inputDir: DirectoryProperty

    @get:OutputDirectory abstract val outputDir: DirectoryProperty
    @get:Input abstract val fallbackLocale: Property<String>

    @TaskAction @Throws(IOException::class)
    fun generate() {
        val input = if (inputDir.isPresent) inputDir.asFile.get().toPath() else null
        val output = outputDir.asFile.get().toPath()
        if (output.isDirectory()) {
            val stale = Files.walk(output).use { stream -> stream.sorted(Comparator.reverseOrder()).toList() }
            for (path in stale) if (path != output) Files.deleteIfExists(path)
        }
        Files.createDirectories(output)
        if (input == null || !input.isDirectory()) return

        val scan = BirchResourcesGenerator.scan(input, fallbackLocale.get())
        writeValues(scan, output, fallbackLocale.get())
        copyDrawables(input, output)
        copyFonts(input, output)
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
                xml.append("    <plurals name=\"").append(key).append("\">\n")
                for ((category, template) in categories) {
                    val quantity = category.name.lowercase(Locale.ROOT)
                    xml.append("        <item quantity=\"").append(quantity).append("\">")
                        .append(androidXmlEscape(template)).append("</item>\n")
                }
                xml.append("    </plurals>\n")
            }
            for ((key, translations) in scan.stringArrays) {
                val items = translations[locale] ?: continue
                xml.append("    <string-array name=\"").append(key).append("\">\n")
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
        xml.append("    <string name=\"").append(key).append("\">").append(androidXmlEscape(value)).append("</string>\n")
    }

    private fun androidXmlEscape(value: String): String = value
        .replace("&", "&amp;")
        .replace("<", "&lt;")
        .replace(">", "&gt;")
        .replace("'", "&apos;")
        .replace("\"", "&quot;")
        .replace("\n", "\\n")
        .replace("\t", "\\t")

    companion object {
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
                .sorted(Comparator.comparing { it.name }).toList()
        }
        for (drawableDir in drawableDirs) {
            val directoryName = drawableDir.name
            val outputDir = outputRoot.resolve(directoryName)
            val files = Files.list(drawableDir).use { stream -> stream.filter { it.isRegularFile() }.sorted(Comparator.comparing { it.name }).toList() }
            for (source in files) {
                val fileName = source.name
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

    private fun convertSvg(source: Path, target: Path) {
        try {
            Files.newOutputStream(target).use { output ->
                val diagnostic = Svg2Vector.parseSvgToXml(source, output)
                if (diagnostic.isNotEmpty()) logger.warn("Svg2Vector diagnostic for {}: {}", source, diagnostic)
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
        val files = Files.list(fontDir).use { stream -> stream.filter { it.isRegularFile() }.sorted(Comparator.comparing { it.name }).toList() }
        for (source in files) {
            val lower = source.name.lowercase(Locale.ROOT)
            if (!lower.endsWith(".ttf") && !lower.endsWith(".otf")) continue
            Files.createDirectories(outputDir)
            Files.copy(source, outputDir.resolve(source.name), StandardCopyOption.REPLACE_EXISTING)
        }
    }
}
