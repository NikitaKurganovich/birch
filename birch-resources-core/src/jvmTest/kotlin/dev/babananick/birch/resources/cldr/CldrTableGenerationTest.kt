package dev.babananick.birch.resources.cldr

import dev.babananick.birch.resources.PluralCategory
import dev.babananick.birch.resources.ordinalCategory
import dev.babananick.birch.resources.parseJson
import dev.babananick.birch.resources.pluralCategory
import dev.babananick.birch.resources.pluralCategoryCompact
import dev.babananick.birch.resources.pluralRangeCategory
import java.nio.file.Files
import java.nio.file.Path
import kotlin.test.Test
import kotlin.test.assertEquals

/**
 * Reproducibility and behavioral oracle guard for the compiled CLDR tables.
 *
 * The pinned snapshot in `src/cldr` is the single source of truth: these
 * tests verify its provenance, fail when the generated Kotlin drifts from
 * it, and cross-check every compiled locale against an independent reference
 * interpreter over the raw CLDR 49 rule expressions.
 * Regenerate with `./gradlew :birch-resources-core:cldrGenerate`.
 */
class CldrTableGenerationTest {
    private val cldrDirectory: Path = Path.of(System.getProperty("birch.cldr.dir", "src/cldr"))
    private val outputDirectory: Path =
        Path.of(System.getProperty("birch.cldr.output", "src/commonMain/kotlin/dev/babananick/birch/resources"))

    @Test
    fun pinnedSnapshotMatchesRecordedChecksums() {
        for ((fileName, expected) in PinnedCldr.sha256) {
            val path = cldrDirectory.resolve(fileName)
            check(Files.isRegularFile(path)) { "Missing pinned CLDR snapshot: $path" }
            assertEquals(expected, Files.readAllBytes(path).sha256Hex(), "SHA-256 mismatch for $fileName")
        }
    }

    @Test
    fun checkedInCardinalTableMatchesSnapshot() {
        val tables = readCldrTables(cldrDirectory)
        assertEquals(
            Files.readString(outputDirectory.resolve("GeneratedCldrCardinalPlurals.kt")),
            renderCardinal(tables),
        )
    }

    @Test
    fun checkedInOrdinalTableMatchesSnapshot() {
        val tables = readCldrTables(cldrDirectory)
        assertEquals(
            Files.readString(outputDirectory.resolve("GeneratedCldrOrdinalPlurals.kt")),
            renderOrdinal(tables),
        )
    }

    @Test
    fun checkedInPluralRangeTableMatchesSnapshot() {
        val tables = readCldrTables(cldrDirectory)
        assertEquals(
            Files.readString(outputDirectory.resolve("GeneratedCldrPluralRanges.kt")),
            renderRanges(tables),
        )
    }

    @Test
    fun cldrCardinalAndOrdinalSamplesMatchEvaluator() {
        verifyCldrSamples(
            fileName = PinnedCldr.CARDINAL_FILE,
            rootKey = "plurals-type-cardinal",
            evaluate = { locale, sample ->
                val cIdx = sample.indexOf('c')
                if (cIdx >= 0) {
                    val mantissa = sample.substring(0, cIdx)
                    val exp = sample.substring(cIdx + 1).toInt()
                    pluralCategoryCompact(locale, mantissa, exp)
                } else {
                    pluralCategory(locale, sample)
                }
            },
        )
        verifyCldrSamples(
            fileName = PinnedCldr.ORDINAL_FILE,
            rootKey = "plurals-type-ordinal",
            evaluate = { locale, sample ->
                val intVal = sample.toIntOrNull()
                if (intVal != null) ordinalCategory(locale, intVal) else PluralCategory.Other
            },
        )
    }

    @Test
    fun compiledTablesMatchReferenceInterpreterExhaustively() {
        val tables = readCldrTables(cldrDirectory)
        val intInputs = listOf(
            Int.MIN_VALUE, -21, -2, -1, 0, 1, 2, 3, 4, 5, 6, 7, 8, 9, 10, 11, 12, 13, 14, 15,
            19, 20, 21, 22, 23, 24, 25, 40, 41, 80, 81, 99, 100, 101, 102, 103, 104, 110, 111,
            112, 113, 114, 120, 121, 200, 1000, 1000000, 2000000, Int.MAX_VALUE,
        )
        val decimalInputs = listOf(
            "0.0", "0.00", "0.1", "0.5", "1.0", "1.00", "1.1", "1.5", "2.0", "2.5",
            "3.0", "10.0", "11.0", "100.0", "1000000.0",
        )
        val compactInputs = listOf("1" to 3, "1" to 6, "1.1" to 6, "2" to 6, "0.5" to 6)

        for ((locale, rules) in tables.cardinal) {
            for (n in intInputs) {
                val i = kotlin.math.abs(n.toLong())
                val expected = referenceEval(rules, i = i, v = 0, w = 0, f = 0L, t = 0L, c = 0)
                assertEquals(expected, pluralCategory(locale, n), "Cardinal Int mismatch: locale=$locale n=$n")
            }
            for (raw in decimalInputs) {
                val dot = raw.indexOf('.')
                val i = raw.substring(0, dot).toLong()
                val frac = raw.substring(dot + 1)
                val trimmed = frac.trimEnd('0')
                val expected = referenceEval(
                    rules,
                    i = i,
                    v = frac.length,
                    w = trimmed.length,
                    f = frac.ifEmpty { "0" }.toLong(),
                    t = trimmed.ifEmpty { "0" }.toLong(),
                    c = 0,
                )
                assertEquals(expected, pluralCategory(locale, raw), "Cardinal decimal mismatch: locale=$locale raw=$raw")
            }
            for ((mantissa, exp) in compactInputs) {
                val dot = mantissa.indexOf('.')
                val intRaw = if (dot >= 0) mantissa.substring(0, dot) else mantissa
                val fracRaw = if (dot >= 0) mantissa.substring(dot + 1) else ""
                val shiftedInt = if (exp >= fracRaw.length) intRaw + fracRaw + "0".repeat(exp - fracRaw.length) else intRaw + fracRaw.take(exp)
                val shiftedFrac = if (exp >= fracRaw.length) "" else fracRaw.substring(exp)
                val trimmed = shiftedFrac.trimEnd('0')
                val expected = referenceEval(
                    rules,
                    i = shiftedInt.trimStart('0').ifEmpty { "0" }.toLong(),
                    v = shiftedFrac.length,
                    w = trimmed.length,
                    f = shiftedFrac.ifEmpty { "0" }.toLong(),
                    t = trimmed.ifEmpty { "0" }.toLong(),
                    c = exp,
                )
                assertEquals(expected, pluralCategoryCompact(locale, mantissa, exp), "Compact mismatch: locale=$locale ${mantissa}c$exp")
            }
        }

        for ((locale, rules) in tables.ordinal) {
            for (n in intInputs) {
                val i = kotlin.math.abs(n.toLong())
                val expected = referenceEval(rules, i = i, v = 0, w = 0, f = 0L, t = 0L, c = 0)
                assertEquals(expected, ordinalCategory(locale, n), "Ordinal mismatch: locale=$locale n=$n")
            }
        }

        for ((locale, ranges) in tables.ranges) {
            for (start in PluralCategory.entries) {
                for (end in PluralCategory.entries) {
                    val expected = ranges[start to end] ?: PluralCategory.Other
                    assertEquals(
                        expected,
                        pluralRangeCategory(locale, start, end),
                        "Range mismatch: locale=$locale $start..$end",
                    )
                }
            }
        }
    }

    private fun referenceEval(
        rules: List<Pair<PluralCategory, String>>,
        i: Long,
        v: Int,
        w: Int,
        f: Long,
        t: Long,
        c: Int,
    ): PluralCategory {
        for ((category, condition) in rules) {
            val matched = parseCldrCondition(condition).any { andList ->
                andList.all { rel ->
                    val hit = if (rel.operand == 'n' && t != 0L) {
                        false
                    } else {
                        var actual = when (rel.operand) {
                            'n', 'i' -> i
                            'v' -> v.toLong()
                            'w' -> w.toLong()
                            'f' -> f
                            't' -> t
                            'c', 'e' -> c.toLong()
                            else -> error("Unknown operand ${rel.operand}")
                        }
                        if (rel.modulo != null && rel.modulo != 0L) actual %= rel.modulo
                        rel.ranges.any { actual in it }
                    }
                    if (rel.negated) !hit else hit
                }
            }
            if (matched) return category
        }
        return PluralCategory.Other
    }

    private fun verifyCldrSamples(
        fileName: String,
        rootKey: String,
        evaluate: (String, String) -> PluralCategory,
    ) {
        val root = parseJson(Files.readString(cldrDirectory.resolve(fileName)))
        val byLocale = root["supplemental"][rootKey].asObject()
        for ((locale, rulesValue) in byLocale) {
            for ((ruleKey, ruleTextValue) in rulesValue.asObject()) {
                val expected = categoryFromRuleKey(ruleKey)
                val ruleText = ruleTextValue.asString()
                for (sample in extractSamples(ruleText)) {
                    val actual = evaluate(locale, sample)
                    assertEquals(
                        expected,
                        actual,
                        "CLDR sample mismatch in $fileName for locale='$locale' sample='$sample' (rule='$ruleText')",
                    )
                }
            }
        }
    }

    private fun categoryFromRuleKey(ruleKey: String): PluralCategory =
        PluralCategory.fromNameOrNull(ruleKey.removePrefix("pluralRule-count-"))
            ?: error("Unknown CLDR rule key: $ruleKey")

    private fun extractSamples(ruleText: String): List<String> {
        val atIdx = ruleText.indexOf('@')
        if (atIdx < 0) return emptyList()
        val samplesPart = ruleText.substring(atIdx)
            .replace("@integer", " ")
            .replace("@decimal", " ")
        val out = mutableListOf<String>()
        for (token in samplesPart.split(',', ' ', '\t', '\n')) {
            val trimmed = token.trim()
            if (trimmed.isEmpty() || trimmed == "…" || trimmed == "...") continue
            val tilde = trimmed.indexOf('~')
            if (tilde >= 0) {
                out += trimmed.substring(0, tilde).trim()
                out += trimmed.substring(tilde + 1).trim()
            } else {
                out += trimmed
            }
        }
        return out
    }

    @Test
    fun snapshotCoversEveryCldrLocale() {
        val tables = readCldrTables(cldrDirectory)
        // CLDR 49 ships 225 cardinal, 109 ordinal, and 92 plural-range locales.
        assertEquals(225, tables.cardinal.size)
        assertEquals(109, tables.ordinal.size)
        assertEquals(92, tables.ranges.size)
        assertEquals(true, tables.cardinal.containsKey("ru"))
        assertEquals(true, tables.cardinal.containsKey("ar"))
        assertEquals(true, tables.cardinal.containsKey("ja"))
        assertEquals(true, tables.ordinal.containsKey("en"))
        assertEquals(true, tables.ranges.containsKey("fr"))
    }
}
