package dev.babananick.birch.resources.cldr

import dev.babananick.birch.resources.GeneratedCldrCardinalPlurals
import dev.babananick.birch.resources.GeneratedCldrOrdinalPlurals
import dev.babananick.birch.resources.GeneratedCldrPluralRanges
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
