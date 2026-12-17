package dev.babananick.birch.resources.cldr

import dev.babananick.birch.resources.GeneratedCldrCardinalPlurals
import dev.babananick.birch.resources.GeneratedCldrOrdinalPlurals
import dev.babananick.birch.resources.GeneratedCldrPluralRanges
import dev.babananick.birch.resources.PluralCategory
import dev.babananick.birch.resources.ordinalCategory
import dev.babananick.birch.resources.parseJson
import dev.babananick.birch.resources.pluralCategory
import dev.babananick.birch.resources.pluralCategoryCompact
import java.nio.file.Files
import java.nio.file.Path
import kotlin.test.Test
import kotlin.test.assertEquals

/**
 * Reproducibility guard for the checked-in CLDR tables.
 *
 * The pinned snapshot in `src/cldr` is the single source of truth: these
 * tests verify its provenance and fail when the generated Kotlin drifts from
 * it. Regenerate with `./gradlew :birch-resources-core:cldrGenerate`.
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
        assertEquals(GeneratedCldrCardinalPlurals.rules, tables.cardinal)
        assertEquals(
            Files.readString(outputDirectory.resolve("GeneratedCldrCardinalPlurals.kt")),
            renderCardinal(tables),
        )
    }

    @Test
    fun checkedInOrdinalTableMatchesSnapshot() {
        val tables = readCldrTables(cldrDirectory)
        assertEquals(GeneratedCldrOrdinalPlurals.rules, tables.ordinal)
        assertEquals(
            Files.readString(outputDirectory.resolve("GeneratedCldrOrdinalPlurals.kt")),
            renderOrdinal(tables),
        )
    }

    @Test
    fun checkedInPluralRangeTableMatchesSnapshot() {
        val tables = readCldrTables(cldrDirectory)
        assertEquals(GeneratedCldrPluralRanges.rules, tables.ranges)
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

    private fun categoryFromRuleKey(ruleKey: String): PluralCategory = when (ruleKey.removePrefix("pluralRule-count-")) {
        "zero" -> PluralCategory.Zero
        "one" -> PluralCategory.One
        "two" -> PluralCategory.Two
        "few" -> PluralCategory.Few
        "many" -> PluralCategory.Many
        "other" -> PluralCategory.Other
        else -> error("Unknown CLDR rule key: $ruleKey")
    }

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
        // Spot-check locales the evaluator resolves through the generated map.
        assertEquals(true, tables.cardinal.containsKey("ru"))
        assertEquals(true, tables.cardinal.containsKey("ar"))
        assertEquals(true, tables.cardinal.containsKey("ja"))
        assertEquals(true, tables.ordinal.containsKey("en"))
        assertEquals(true, tables.ranges.containsKey("fr"))
    }
}
