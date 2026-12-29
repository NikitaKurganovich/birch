package dev.babananick.birch.resources.gradle

import java.nio.file.Files
import java.nio.file.Path
import java.util.Locale
import java.util.stream.Collectors
import org.gradle.api.GradleException

private val NON_ALNUM_SPLIT_REGEX = Regex("[^A-Za-z0-9]+")

/** Scans and validates Birch resource inputs, throwing [GradleException] on any diagnostic. */
internal fun scanAndValidateResources(
    input: Path?,
    fallbackLocale: String,
): BirchResourcesGenerator.ScanResult {
    val diagnostics = mutableListOf<String>()
    val scan = BirchResourcesGenerator.scan(input, fallbackLocale, diagnostics)
    diagnostics += BirchResourcesGenerator.validate(scan, fallbackLocale)
    if (diagnostics.isNotEmpty()) {
        throw GradleException("Birch resource validation failed:\n - " + diagnostics.joinToString("\n - "))
    }
    return scan
}

/** Deletes all entries inside [directory] (keeping [directory] itself when it exists). */
internal fun cleanDirectoryContents(directory: Path) {
    if (!Files.isDirectory(directory)) return
    val stale = Files.walk(directory).use { stream ->
        stream.sorted(Comparator.reverseOrder()).collect(Collectors.toList())
    }
    for (path in stale) if (path != directory) Files.deleteIfExists(path)
}

/** Deletes only direct `.kt` files in [directory]. */
internal fun cleanGeneratedKotlinFiles(directory: Path) {
    if (!Files.isDirectory(directory)) return
    Files.list(directory).use { stream ->
        val staleFiles = stream.filter { it.fileName.toString().endsWith(".kt") }.collect(Collectors.toList())
        for (stale in staleFiles) Files.deleteIfExists(stale)
    }
}

/** Kotlin string literal quoting with `$` and control-char escaping. */
internal fun ktString(value: String): String = buildString(value.length + 2) {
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

/** Standard XML text/attribute escaping. */
internal fun xmlEscape(value: String): String = buildString(value.length) {
    for (c in value) when (c) {
        '&' -> append("&amp;")
        '<' -> append("&lt;")
        '>' -> append("&gt;")
        '"' -> append("&quot;")
        '\'' -> append("&apos;")
        else -> append(c)
    }
}

/** `lowerCamelCase` identifier for a resource key (`welcome_message` -> `welcomeMessage`). */
internal fun lowerCamelCase(key: String): String {
    val parts = key.split(NON_ALNUM_SPLIT_REGEX).filter { it.isNotEmpty() }
    val out = StringBuilder(key.length)
    for (part in parts) {
        if (out.isEmpty()) {
            out.append(part.first().lowercaseChar())
        } else {
            out.append(part.first().uppercaseChar())
        }
        if (part.length > 1) out.append(part.substring(1))
    }
    if (out.isEmpty()) out.append('_')
    if (out.first().isDigit()) out.insert(0, '_')
    return out.toString()
}

/** `UpperCamelCase` identifier (`SharedUiResources` -> `SharedUiResources`). */
internal fun upperCamelCase(value: String, fallback: String = "Res"): String {
    val parts = value.split(NON_ALNUM_SPLIT_REGEX).filter { it.isNotEmpty() }
    val out = buildString(value.length) {
        for (part in parts) {
            append(part.first().uppercaseChar())
            if (part.length > 1) append(part.substring(1))
        }
    }
    val candidate = out.ifEmpty { fallback }
    return if (candidate.first().isDigit()) "_$candidate" else candidate
}

/** Every locale present in strings, plurals, or string arrays, optionally unioned with [includeFallback]. */
internal fun collectScanLocales(
    scan: BirchResourcesGenerator.ScanResult,
    includeFallback: String? = null,
): Set<String> = buildSet {
    for (translations in scan.strings.values) addAll(translations.keys)
    for (translations in scan.plurals.values) addAll(translations.keys)
    for (translations in scan.stringArrays.values) addAll(translations.keys)
    if (includeFallback != null) add(includeFallback)
}

/** Normalizes `#rrggbb` or `#aarrggbb` into 8-hex-digit uppercase `AARRGGBB`. */
internal fun toArgbHex8(normalizedHex: String): String {
    val raw = normalizedHex.trim().removePrefix("#").uppercase(Locale.ROOT)
    return if (raw.length == 6) "FF$raw" else raw
}
