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
            val category = PluralCategory.fromNameOrNull(categoryName) ?: continue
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
            val start = PluralCategory.fromNameOrNull(match.groupValues[1]) ?: continue
            val end = PluralCategory.fromNameOrNull(match.groupValues[2]) ?: continue
            val result = PluralCategory.fromNameOrNull(value.asString()) ?: continue
            pairs[start to end] = result
        }
        locales[locale] = pairs
    }
    return locales
}

// ---------- CLDR condition compiler ----------

private val OR_SPLIT = Regex("""\s+or\s+""")
private val AND_SPLIT = Regex("""\s+and\s+""")
private val RELATION = Regex("""^([nivwftce])(?:\s*%\s*(\d+))?\s*(=|!=)\s*(.+)$""")

internal data class CompiledRelation(
    val operand: Char,
    val modulo: Long?,
    val negated: Boolean,
    val ranges: List<LongRange>,
)

internal fun parseCldrCondition(condition: String): List<List<CompiledRelation>> {
    val trimmed = condition.trim()
    if (trimmed.isEmpty()) return emptyList()
    return trimmed.split(OR_SPLIT).map { orPart ->
        orPart.trim().split(AND_SPLIT).map { parseCldrRelation(it.trim()) }
    }
}

private fun parseCldrRelation(relation: String): CompiledRelation {
    val match = RELATION.matchEntire(relation)
        ?: error("Unsupported CLDR plural relation: '$relation'")
    val operand = match.groupValues[1].first()
    val modulo = match.groupValues[2].takeIf { it.isNotEmpty() }?.toLongOrNull()
    val negated = match.groupValues[3] == "!="
    val ranges = match.groupValues[4].trim().split(',').mapNotNull { rawPart ->
        val part = rawPart.trim()
        if (part.isEmpty()) return@mapNotNull null
        val sep = part.indexOf("..")
        if (sep >= 0) {
            val lo = part.substring(0, sep).trim().toLongOrNull()
                ?: error("Bad CLDR range lower bound: '$part'")
            val hi = part.substring(sep + 2).trim().toLongOrNull()
                ?: error("Bad CLDR range upper bound: '$part'")
            lo..hi
        } else {
            val v = part.toLongOrNull() ?: error("Bad CLDR value list entry: '$part'")
            v..v
        }
    }
    return CompiledRelation(operand, modulo, negated, ranges)
}

private fun compileCondition(condition: String, integerOnly: Boolean): String {
    val orGroups = parseCldrCondition(condition)
    if (orGroups.isEmpty()) return "true"
    val compiledOrs = orGroups.map { andList ->
        val compiledAnds = andList.map { rel -> compileRelation(rel, integerOnly, inAnd = andList.size > 1) }
        val joined = compiledAnds.joinToString(" && ")
        if (orGroups.size > 1 && andList.size > 1) "($joined)" else joined
    }
    return compiledOrs.joinToString(" || ")
}

private fun compileRelation(rel: CompiledRelation, integerOnly: Boolean, inAnd: Boolean): String {
    if (integerOnly) {
        require(rel.operand == 'n' || rel.operand == 'i') {
            "Unexpected non-integer operand '${rel.operand}' in ordinal CLDR rule"
        }
        return compileRangeExpr("i", isLong = true, modulo = rel.modulo, ranges = rel.ranges, negated = rel.negated)
    }
    if (rel.operand == 'n') {
        val check = compileRangeExpr("i", isLong = true, modulo = rel.modulo, ranges = rel.ranges, negated = rel.negated)
        val expr = if (rel.negated) "t != 0L || $check" else "t == 0L && $check"
        return if (inAnd && rel.negated) "($expr)" else expr
    }
    val isLong = rel.operand == 'i' || rel.operand == 'f' || rel.operand == 't'
    val varName = if (rel.operand == 'e') "c" else rel.operand.toString()
    return compileRangeExpr(varName, isLong = isLong, modulo = rel.modulo, ranges = rel.ranges, negated = rel.negated)
}

private fun compileRangeExpr(
    varName: String,
    isLong: Boolean,
    modulo: Long?,
    ranges: List<LongRange>,
    negated: Boolean,
): String {
    val suffix = if (isLong) "L" else ""
    val lhs = if (modulo != null) "($varName % $modulo$suffix)" else varName
    if (ranges.size == 1) {
        val r = ranges[0]
        return if (r.first == r.last) {
            if (negated) "$lhs != ${r.first}$suffix" else "$lhs == ${r.first}$suffix"
        } else {
            if (negated) "$lhs !in ${r.first}$suffix..${r.last}$suffix" else "$lhs in ${r.first}$suffix..${r.last}$suffix"
        }
    }
    val branches = ranges.joinToString(", ") { r ->
        if (r.first == r.last) "${r.first}$suffix" else "in ${r.first}$suffix..${r.last}$suffix"
    }
    val hit = if (negated) "false" else "true"
    val miss = if (negated) "true" else "false"
    return "when ($lhs) { $branches -> $hit; else -> $miss }"
}

private fun StringBuilder.appendLocaleKeys(locales: List<String>, indent: String) {
    var col = indent.length
    append(indent)
    for ((idx, locale) in locales.withIndex()) {
        val token = locale.quoted()
        val sep = if (idx < locales.lastIndex) "," else ""
        if (idx > 0 && col + 1 + token.length + sep.length > 100) {
            append('\n').append(indent)
            col = indent.length
        } else if (idx > 0) {
            append(' ')
            col++
        }
        append(token).append(sep)
        col += token.length + sep.length
    }
}

private fun StringBuilder.appendCompiledCategorySwitch(
    table: Map<String, List<Pair<PluralCategory, String>>>,
    integerOnly: Boolean,
) {
    val grouped = linkedMapOf<List<Pair<PluralCategory, String>>, MutableList<String>>()
    for ((locale, pairs) in table) {
        grouped.getOrPut(pairs) { mutableListOf() }.add(locale)
    }
    for ((pairs, locales) in grouped) {
        appendLocaleKeys(locales, "        ")
        if (pairs.isEmpty()) {
            append(" -> PluralCategory.Other\n")
        } else {
            append(" -> when {\n")
            for ((category, condition) in pairs) {
                append("            ")
                    .append(compileCondition(condition, integerOnly))
                    .append(" -> PluralCategory.")
                    .append(category.name)
                    .append('\n')
            }
            append("            else -> PluralCategory.Other\n")
            append("        }\n")
        }
    }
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
        @Suppress("UNUSED_PARAMETER", "ComplexCondition", "CyclomaticComplexMethod")
        internal object GeneratedCldrCardinalPlurals {
            fun evaluate(
                locale: String,
                i: Long,
                v: Int,
                w: Int,
                f: Long,
                t: Long,
                c: Int,
            ): PluralCategory? = when (locale) {
        """.trimIndent(),
    )
    append('\n')
    appendCompiledCategorySwitch(tables.cardinal, integerOnly = false)
    append("        else -> null\n    }\n}\n")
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
        @Suppress("ComplexCondition", "CyclomaticComplexMethod")
        internal object GeneratedCldrOrdinalPlurals {
            fun evaluate(locale: String, i: Long): PluralCategory? = when (locale) {
        """.trimIndent(),
    )
    append('\n')
    appendCompiledCategorySwitch(tables.ordinal, integerOnly = true)
    append("        else -> null\n    }\n}\n")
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
         * Missing range keys return `null` so the caller continues the locale fallback chain.
         *
         * Copyright © 1991-2026 Unicode, Inc. All rights reserved.
         * Distributed under the Terms of Use in https://www.unicode.org/copyright.html.
         * Licensed under the Unicode License v3 (https://www.unicode.org/license.txt).
         */
        @Suppress("CyclomaticComplexMethod")
        internal object GeneratedCldrPluralRanges {
            fun evaluate(
                locale: String,
                start: PluralCategory,
                end: PluralCategory,
            ): PluralCategory? = when (locale) {
        """.trimIndent(),
    )
    append('\n')
    val grouped = linkedMapOf<Map<Pair<PluralCategory, PluralCategory>, PluralCategory>, MutableList<String>>()
    for ((locale, pairs) in tables.ranges) {
        if (pairs.isEmpty()) continue
        grouped.getOrPut(pairs) { mutableListOf() }.add(locale)
    }
    for ((pairs, locales) in grouped) {
        appendLocaleKeys(locales, "        ")
        append(" -> when (start) {\n")
        val byStart = linkedMapOf<PluralCategory, LinkedHashMap<PluralCategory, PluralCategory>>()
        for ((range, result) in pairs) {
            byStart.getOrPut(range.first) { linkedMapOf() }[range.second] = result
        }
        val groupedStarts = linkedMapOf<Map<PluralCategory, PluralCategory>, MutableList<PluralCategory>>()
        for ((startCat, endMap) in byStart) {
            groupedStarts.getOrPut(endMap) { mutableListOf() }.add(startCat)
        }
        for ((endMap, startCats) in groupedStarts) {
            val startKeys = startCats.joinToString(", ") { "PluralCategory.${it.name}" }
            val byResult = linkedMapOf<PluralCategory, MutableList<PluralCategory>>()
            for ((endCat, resCat) in endMap) {
                byResult.getOrPut(resCat) { mutableListOf() }.add(endCat)
            }
            if (byResult.size == 1) {
                val (resCat, endCats) = byResult.entries.first()
                val cond = endCats.joinToString(" || ") { "end == PluralCategory.${it.name}" }
                append("            ").append(startKeys).append(" -> if (").append(cond)
                    .append(") PluralCategory.").append(resCat.name).append(" else null\n")
            } else {
                append("            ").append(startKeys).append(" -> when (end) {\n")
                for ((resCat, endCats) in byResult) {
                    append("                ")
                    append(endCats.joinToString(", ") { "PluralCategory.${it.name}" })
                    append(" -> PluralCategory.").append(resCat.name).append('\n')
                }
                append("                else -> null\n")
                append("            }\n")
            }
        }
        if (byStart.size < PluralCategory.entries.size) {
            append("            else -> null\n")
        }
        append("        }\n")
    }
    append("        else -> null\n    }\n}\n")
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
