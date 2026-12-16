package dev.babananick.birch.resources.cldr

import dev.babananick.birch.resources.JsonValue
import dev.babananick.birch.resources.PluralCategory
import dev.babananick.birch.resources.asObjectOrNull
import dev.babananick.birch.resources.asStringOrNull
import dev.babananick.birch.resources.parseJson

import java.nio.file.Files
import java.nio.file.Path
import java.security.MessageDigest

internal fun JsonValue?.asObject(): Map<String, JsonValue> =
    asObjectOrNull() ?: error("Expected JSON object")

internal fun JsonValue?.asString(): String =
    asStringOrNull() ?: error("Expected JSON string")

internal operator fun JsonValue.get(key: String): JsonValue =
    asObjectOrNull()?.get(key) ?: error("Missing JSON key '$key'")

/**
 * Pinned CLDR provenance. Every value here is also documented in
 * `birch-resources-core/src/cldr/README.md`; the JVM verification test fails
 * when the checked-in snapshot, generated tables, or these pins drift apart.
 */
internal object PinnedCldr {
    const val RELEASE_TAG: String = "49.0.0"
    const val CLDR_VERSION: String = "49"
    const val UNICODE_VERSION: String = "16.0.0"

    const val CARDINAL_FILE: String = "plurals.json"
    const val ORDINAL_FILE: String = "ordinals.json"
    const val RANGES_FILE: String = "pluralRanges.json"

    val sha256: Map<String, String> = linkedMapOf(
        CARDINAL_FILE to "166cc4c4d7f45a3888c781e4e48974aab40f50bd42e592eacdcc79419f280353",
        ORDINAL_FILE to "3d2b2e70009e0d655f459683d1a32a124b13e75438c7ddc084e6597d3b460e6a",
        RANGES_FILE to "abe011d90159ccb3da91f21f879afbe7e32d7e057a8df098b15c14c90dbb5fbc",
    )
}

/** Parsed CLDR tables, keyed by canonical BCP-47 locale tag, in CLDR order. */
internal data class CldrTables(
    val cardinal: Map<String, List<Pair<PluralCategory, String>>>,
    val ordinal: Map<String, List<Pair<PluralCategory, String>>>,
    val ranges: Map<String, Map<Pair<PluralCategory, PluralCategory>, PluralCategory>>,
)

/**
 * Reads the pinned snapshot from [cldrDirectory], validates its SHA-256
 * checksums and embedded CLDR/Unicode versions, and returns the rule tables.
 * Throws [IllegalArgumentException] on any mismatch; there is no silent
 * fallback, so stale or tampered snapshots fail loudly.
 */
internal fun readCldrTables(
    cldrDirectory: Path,
    expectedSha256: Map<String, String> = PinnedCldr.sha256,
): CldrTables {
    val cardinalJson = readSnapshot(cldrDirectory, PinnedCldr.CARDINAL_FILE, expectedSha256)
    val ordinalJson = readSnapshot(cldrDirectory, PinnedCldr.ORDINAL_FILE, expectedSha256)
    val rangesJson = readSnapshot(cldrDirectory, PinnedCldr.RANGES_FILE, expectedSha256)

    for ((label, json) in listOf(
        PinnedCldr.CARDINAL_FILE to cardinalJson,
        PinnedCldr.ORDINAL_FILE to ordinalJson,
        PinnedCldr.RANGES_FILE to rangesJson,
    )) {
        val version = json["supplemental"]["version"]
        require(version["_cldrVersion"].asString() == PinnedCldr.CLDR_VERSION) {
            "$label expected CLDR ${PinnedCldr.CLDR_VERSION}, " +
                "was ${version["_cldrVersion"].asString()}"
        }
        require(version["_unicodeVersion"].asString() == PinnedCldr.UNICODE_VERSION) {
            "$label expected Unicode ${PinnedCldr.UNICODE_VERSION}, " +
                "was ${version["_unicodeVersion"].asString()}"
        }
    }

    return CldrTables(
        cardinal = parseCategoryRules(cardinalJson["supplemental"]["plurals-type-cardinal"]),
        ordinal = parseCategoryRules(ordinalJson["supplemental"]["plurals-type-ordinal"]),
        ranges = parsePluralRanges(rangesJson["supplemental"]["plurals"]),
    )
}

private fun readSnapshot(
    cldrDirectory: Path,
    fileName: String,
    expectedSha256: Map<String, String>,
): JsonValue {
    val path = cldrDirectory.resolve(fileName)
    require(Files.isRegularFile(path)) { "Missing pinned CLDR snapshot: $path" }
    val bytes = Files.readAllBytes(path)
    val actual = bytes.sha256()
    val expected = expectedSha256[fileName]
        ?: error("No pinned SHA-256 for $fileName")
    require(actual == expected) {
        "CLDR snapshot checksum mismatch for $fileName: expected $expected, was $actual"
    }
    return parseJson(bytes.decodeToString())
}

private fun ByteArray.sha256(): String = sha256Hex()

internal fun ByteArray.sha256Hex(): String =
    MessageDigest.getInstance("SHA-256").digest(this).joinToString("") { byte ->
        byte.toUByte().toString(16).padStart(2, '0')
    }

private fun parseCategoryRules(root: JsonValue): Map<String, List<Pair<PluralCategory, String>>> {
    val locales = sortedMapOf<String, List<Pair<PluralCategory, String>>>()
    for ((locale, rules) in root.asObject()) {
        // `root` has no meaningful categories for these tables; the evaluator
        // already returns Other when no locale matches.
        if (locale == "root") continue
        val pairs = mutableListOf<Pair<PluralCategory, String>>()
        for ((ruleKey, rawRule) in rules.asObject()) {
            if (!ruleKey.startsWith("pluralRule-count-")) continue
            val categoryName = ruleKey.removePrefix("pluralRule-count-")
            val category = categoryName.toPluralCategoryOrNull() ?: continue
            // `other` is the evaluator default, so it is not stored as a rule.
            if (category == PluralCategory.Other) continue
            // CLDR appends `@integer ... @decimal ...` samples; only the
            // condition before the first `@` is executable.
            val condition = rawRule.asString().substringBefore('@').trim()
            if (condition.isEmpty()) continue
            pairs += category to condition
        }
        locales[locale] = pairs
    }
    return locales
}

private fun parsePluralRanges(
    root: JsonValue,
): Map<String, Map<Pair<PluralCategory, PluralCategory>, PluralCategory>> {
    val rangeKey = Regex("""^pluralRange-start-(\w+)-end-(\w+)$""")
    val locales = sortedMapOf<String, Map<Pair<PluralCategory, PluralCategory>, PluralCategory>>()
    for ((locale, rules) in root.asObject()) {
        if (locale == "root") continue
        val pairs = linkedMapOf<Pair<PluralCategory, PluralCategory>, PluralCategory>()
        for ((key, value) in rules.asObject()) {
            val match = rangeKey.matchEntire(key) ?: continue
            val start = match.groupValues[1].toPluralCategoryOrNull() ?: continue
            val end = match.groupValues[2].toPluralCategoryOrNull() ?: continue
            val result = value.asString().toPluralCategoryOrNull() ?: continue
            pairs[start to end] = result
        }
        locales[locale] = pairs
    }
    return locales
}

private fun String.toPluralCategoryOrNull(): PluralCategory? = when (this) {
    "zero" -> PluralCategory.Zero
    "one" -> PluralCategory.One
    "two" -> PluralCategory.Two
    "few" -> PluralCategory.Few
    "many" -> PluralCategory.Many
    "other" -> PluralCategory.Other
    else -> null
}

internal fun renderCardinal(tables: CldrTables): String = buildString {
    append(
        """
        package dev.babananick.birch.resources

        /**
         * GENERATED from Unicode CLDR ${PinnedCldr.CLDR_VERSION}
         * `plurals-type-cardinal` (Unicode ${PinnedCldr.UNICODE_VERSION}); DO NOT EDIT.
         * Source: unicode-org/cldr-json `cldr-core/supplemental/${PinnedCldr.CARDINAL_FILE}`
         * at `${PinnedCldr.RELEASE_TAG}` (SHA-256 `${PinnedCldr.sha256.getValue(PinnedCldr.CARDINAL_FILE)}`).
         * Empty `other` rules are the evaluator default; `root` has no cardinal rules in CLDR.
         *
         * Copyright © 1991-2026 Unicode, Inc. All rights reserved.
         * Distributed under the Terms of Use in https://www.unicode.org/copyright.html.
         * Licensed under the Unicode License v3 (https://www.unicode.org/license.txt).
         */
        internal object GeneratedCldrCardinalPlurals {
            val rules: Map<String, List<Pair<PluralCategory, String>>> = mapOf(
        """.trimIndent(),
    )
    append('\n')
    appendCategoryRules(tables.cardinal)
    append("    )\n}\n")
}

internal fun renderOrdinal(tables: CldrTables): String = buildString {
    append(
        """
        package dev.babananick.birch.resources

        /**
         * GENERATED from Unicode CLDR ${PinnedCldr.CLDR_VERSION}
         * `plurals-type-ordinal` (Unicode ${PinnedCldr.UNICODE_VERSION}); DO NOT EDIT.
         * Source: unicode-org/cldr-json `cldr-core/supplemental/${PinnedCldr.ORDINAL_FILE}`
         * at `${PinnedCldr.RELEASE_TAG}` (SHA-256 `${PinnedCldr.sha256.getValue(PinnedCldr.ORDINAL_FILE)}`).
         * Empty `other` rules are the evaluator default.
         *
         * Copyright © 1991-2026 Unicode, Inc. All rights reserved.
         * Distributed under the Terms of Use in https://www.unicode.org/copyright.html.
         * Licensed under the Unicode License v3 (https://www.unicode.org/license.txt).
         */
        internal object GeneratedCldrOrdinalPlurals {
            val rules: Map<String, List<Pair<PluralCategory, String>>> = mapOf(
        """.trimIndent(),
    )
    append('\n')
    appendCategoryRules(tables.ordinal)
    append("    )\n}\n")
}

private fun StringBuilder.appendCategoryRules(table: Map<String, List<Pair<PluralCategory, String>>>) {
    for ((locale, pairs) in table) {
        append("        ").append(locale.quoted()).append(" to listOf(\n")
        for ((category, condition) in pairs) {
            append("            PluralCategory.")
                .append(category.name)
                .append(" to ")
                .append(condition.quoted())
                .append(",\n")
        }
        append("        ),\n")
    }
}

internal fun renderRanges(tables: CldrTables): String = buildString {
    append(
        """
        package dev.babananick.birch.resources

        /**
         * GENERATED from Unicode CLDR ${PinnedCldr.CLDR_VERSION}
         * `pluralRanges` (Unicode ${PinnedCldr.UNICODE_VERSION}); DO NOT EDIT.
         * Source: unicode-org/cldr-json `cldr-core/supplemental/${PinnedCldr.RANGES_FILE}`
         * at `${PinnedCldr.RELEASE_TAG}` (SHA-256 `${PinnedCldr.sha256.getValue(PinnedCldr.RANGES_FILE)}`).
         * Missing range keys fall back to [PluralCategory.Other].
         *
         * Copyright © 1991-2026 Unicode, Inc. All rights reserved.
         * Distributed under the Terms of Use in https://www.unicode.org/copyright.html.
         * Licensed under the Unicode License v3 (https://www.unicode.org/license.txt).
         */
        internal object GeneratedCldrPluralRanges {
            val rules: Map<String, Map<Pair<PluralCategory, PluralCategory>, PluralCategory>> = mapOf(
        """.trimIndent(),
    )
    append('\n')
    for ((locale, pairs) in tables.ranges) {
        append("        ").append(locale.quoted()).append(" to mapOf(\n")
        for ((range, result) in pairs) {
            val (start, end) = range
            append("            (PluralCategory.")
                .append(start.name)
                .append(" to PluralCategory.")
                .append(end.name)
                .append(") to PluralCategory.")
                .append(result.name)
                .append(",\n")
        }
        append("        ),\n")
    }
    append("    )\n}\n")
}

private fun String.quoted(): String = buildString(length + 2) {
    append('"')
    for (char in this@quoted) {
        when (char) {
            '\\' -> append("\\\\")
            '"' -> append("\\\"")
            '$' -> append("\\$")
            '\n' -> append("\\n")
            '\r' -> append("\\r")
            '\t' -> append("\\t")
            else -> append(char)
        }
    }
    append('"')
}

/**
 * Regenerates the three Kotlin tables from `src/cldr`. Invoked by
 * `./gradlew :birch-resources-core:cldrGenerate`.
 */
fun main(args: Array<String>) {
    val cldrDirectory = Path.of(args.getOrNull(0) ?: "src/cldr")
    val outputDirectory = Path.of(args.getOrNull(1) ?: "src/commonMain/kotlin/dev/babananick/birch/resources")
    val tables = readCldrTables(cldrDirectory)
    Files.createDirectories(outputDirectory)
    val outputs = linkedMapOf(
        "GeneratedCldrCardinalPlurals.kt" to renderCardinal(tables),
        "GeneratedCldrOrdinalPlurals.kt" to renderOrdinal(tables),
        "GeneratedCldrPluralRanges.kt" to renderRanges(tables),
    )
    for ((fileName, content) in outputs) {
        Files.writeString(outputDirectory.resolve(fileName), content)
        println("Regenerated $fileName (${content.length} chars)")
    }
    println(
        "CLDR ${PinnedCldr.CLDR_VERSION}/${PinnedCldr.UNICODE_VERSION}: " +
            "${tables.cardinal.size} cardinal, ${tables.ordinal.size} ordinal, " +
            "${tables.ranges.size} plural-range locales",
    )
}
