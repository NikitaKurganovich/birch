@file:OptIn(kotlin.concurrent.atomics.ExperimentalAtomicApi::class)

package dev.babananick.birch.resources

import kotlin.concurrent.atomics.AtomicReference
import kotlin.concurrent.atomics.update

/** CLDR plural categories (`zero`, `one`, `two`, `few`, `many`, `other`). */
public enum class PluralCategory { Zero, One, Two, Few, Many, Other }

/**
 * Pure-Kotlin CLDR **cardinal** plural evaluator, generated rule tables from
 * Unicode CLDR (CLDR 49 / Unicode 16), no `icu4j`, no platform formatter.
 *
 * Supported locales and rules are every `plurals-type-cardinal` entry in
 * CLDR. Conditions implement operands `n`, `i`, `v`, `w`, `f`, `t`, `c`, `e`,
 * `=`, `!=`, `%`, `and`, `or`, integer value lists, and `a..b` ranges.
 * `c`/`e` (compact exponent) are `0` for ordinary uncompacted numbers;
 * compact callers can use [pluralCategoryCompact]. Unknown locales return
 * [PluralCategory.Other]. Locale matching tries the canonical BCP-47
 * fallback chain (`pt-PT` → `pt`, `zh-Hans-CN` → `zh`, ...), then `root`
 * rules only if CLDR ships them; otherwise `Other`.
 */
public fun pluralCategory(localeTag: String, quantity: Int): PluralCategory =
    pluralCategory(localeTag, quantity.toString())

/**
 * Cardinal plural category for [localeTag] and a raw decimal [quantity].
 * Unlike [Int], the string form preserves visible fractional digits and
 * trailing zeros: `"1"`, `"1.0"`, `"1.00"`, `"1.50"`, `"-1.50"`.
 * Accepts leading `+`, leading zeros, and `.5` / `1.` shorthand.
 * Throws [IllegalArgumentException] if [quantity] isn't a plain decimal
 * number. Compact exponent forms (`1c3`) go through [pluralCategoryCompact].
 */
public fun pluralCategory(localeTag: String, quantity: String): PluralCategory =
    pluralCategoryOperands(localeTag, parseOperands(quantity.trim(), compactExponent = 0))

/**
 * Cardinal plural category for a compact-formatted number. [mantissa] is the
 * plain decimal mantissa and [compactExponent] is CLDR `c`/`e` (`1c3` means
 * [mantissa]=`"1"`, [compactExponent]=`3`, numeric value `1000`).
 */
public fun pluralCategoryCompact(
    localeTag: String,
    mantissa: String,
    compactExponent: Int,
): PluralCategory {
    require(compactExponent >= 0) { "compactExponent must be >= 0" }
    return pluralCategoryOperands(localeTag, parseOperands(mantissa.trim(), compactExponent))
}

private fun pluralCategoryOperands(localeTag: String, operands: PluralOperands): PluralCategory =
    evaluateRules(findRules(localeTag, GeneratedCldrCardinalPlurals.rules), operands)

/**
 * CLDR **ordinal** plural category (`1st`, `2nd`, `3rd`, French `1re`,
 * `2e`, ...). Full generated CLDR ordinal tables; integer [quantity];
 * unknown locales return [PluralCategory.Other]. Distinct from
 * [pluralCategory], which selects *cardinal* forms.
 */
public fun ordinalCategory(localeTag: String, quantity: Int): PluralCategory =
    evaluateRules(
        findRules(localeTag, GeneratedCldrOrdinalPlurals.rules),
        parseOperands(quantity.toString(), compactExponent = 0),
    )

/**
 * CLDR **plural range** category for a range whose endpoint plural categories
 * are [startCategory] / [endCategory] in [localeTag]. Use [pluralCategory] on
 * the formatted range endpoints first when selecting a localized template:
 * `pluralRangeCategory(locale, pluralCategory(locale, start), pluralCategory(locale, end))`.
 *
 * Full generated CLDR plural-range tables. Missing keys / unknown locales
 * return [PluralCategory.Other]. Numeric rendering of the range itself
 * (`1–5`, `1.5–2.5`, `1K–2K`, ...) stays with the number formatter.
 */
public fun pluralRangeCategory(
    localeTag: String,
    startCategory: PluralCategory,
    endCategory: PluralCategory,
): PluralCategory {
    val key = startCategory to endCategory
    val chain = localeFallbackChain(localeTag)
    for (candidate in chain) {
        val ranges = GeneratedCldrPluralRanges.rules[candidate] ?: continue
        ranges[key]?.let { return it }
        // CLDR lists only non-`other` result ranges in many locales. Continue
        // through the fallback chain before defaulting: a regional table may
        // omit a key that its base locale ships.
    }
    return PluralCategory.Other
}

private fun evaluateRules(
    rules: List<Pair<PluralCategory, String>>?,
    operands: PluralOperands,
): PluralCategory {
    if (rules == null) return PluralCategory.Other
    for ((category, condition) in rules) {
        if (category == PluralCategory.Other) continue
        if (evalOr(condition, operands)) return category
    }
    return PluralCategory.Other
}

private fun findRules(
    localeTag: String,
    table: Map<String, List<Pair<PluralCategory, String>>>,
): List<Pair<PluralCategory, String>>? {
    val chain = localeFallbackChain(localeTag)
    for (candidate in chain) {
        table[candidate]?.let { return it }
    }
    // CLDR keys sometimes retain legacy regional/script aliases; match canonical keys already normalized.
    val language = chain.lastOrNull() ?: return null
    return table[language]
}

private data class PluralOperands(
    val n: Double,   // absolute numeric value
    val i: Long,     // integer digits
    val v: Int,      // visible fraction digits, trailing zeros retained
    val w: Int,      // visible fraction digits, trailing zeros removed
    val f: Long,     // fraction digits as integer, trailing zeros retained
    val t: Long,     // fraction digits as integer, trailing zeros removed
    val c: Int,      // compact exponent
    val e: Int,      // compact exponent (CLDR alias)
)

private val OR_SPLIT = Regex("""\s+or\s+""")
private val AND_SPLIT = Regex("""\s+and\s+""")
private val RELATION = Regex("""^([nivwftce])(?:\s*%\s*(\d+))?\s*(=|!=)\s*(.+)$""")
private val PLAIN_NUMBER = Regex("""^[+-]?(?:\d+(?:\.\d*)?|\.\d+)$""")

/**
 * One parsed CLDR relation: operand (`n`/`i`/...), optional `%` modulo,
 * (`=`|`!=`) polarity, and the parsed inclusive value/range list.
 */
private data class ParsedRelation(
    val operand: Char,
    val modulo: Long?,
    val negated: Boolean,
    val ranges: List<ClosedRange<Long>>,
)

/** One `and`-group of a condition; a condition is a list of `or`-joined groups. */
private data class ParsedAndGroup(val relations: List<ParsedRelation>)

// CLDR rule strings are static generated data, but [evaluateRules] runs during
// composition for every plural resolution: parse each distinct condition once
// and keep the AST in a bounded copy-on-write cache.
private val parsedConditions = AtomicReference<Map<String, List<ParsedAndGroup>>>(emptyMap())
private const val PARSED_CONDITION_CACHE_LIMIT = 2048

private fun parsedConditionGroups(condition: String): List<ParsedAndGroup> {
    parsedConditions.load()[condition]?.let { return it }
    val parsed = parseCondition(condition)
    parsedConditions.update { current ->
        if (condition in current || current.size >= PARSED_CONDITION_CACHE_LIMIT) current
        else current + (condition to parsed)
    }
    return parsed
}

private fun parseCondition(condition: String): List<ParsedAndGroup> {
    val trimmed = condition.trim()
    if (trimmed.isEmpty()) return emptyList()
    return trimmed.split(OR_SPLIT).map { orPart ->
        ParsedAndGroup(orPart.trim().split(AND_SPLIT).map { parseRelation(it.trim()) })
    }
}

private fun parseRelation(relation: String): ParsedRelation {
    val match = RELATION.matchEntire(relation)
        ?: throw IllegalStateException("Unsupported CLDR plural relation: '$relation'")
    val operandName = match.groupValues[1]
    val modulo = match.groupValues[2].takeIf { it.isNotEmpty() }?.toLongOrNull()
    val negated = match.groupValues[3] == "!="
    val rangeList = match.groupValues[4].trim()

    val ranges = mutableListOf<ClosedRange<Long>>()
    for (rawPart in rangeList.split(',')) {
        val part = rawPart.trim()
        if (part.isEmpty()) continue
        val rangeSep = part.indexOf("..")
        if (rangeSep >= 0) {
            val lo = part.substring(0, rangeSep).trim().toLongOrNull()
                ?: throw IllegalStateException("Bad CLDR range lower bound: '$part'")
            val hi = part.substring(rangeSep + 2).trim().toLongOrNull()
                ?: throw IllegalStateException("Bad CLDR range upper bound: '$part'")
            ranges += lo..hi
        } else {
            val value = part.toLongOrNull()
                ?: throw IllegalStateException("Bad CLDR value list entry: '$part'")
            ranges += value..value
        }
    }
    return ParsedRelation(operandName.first(), modulo, negated, ranges)
}

private fun evalOr(condition: String, operands: PluralOperands): Boolean =
    parsedConditionGroups(condition).any { group -> group.relations.all { evalRelation(it, operands) } }

private fun evalRelation(relation: ParsedRelation, operands: PluralOperands): Boolean {
    var actual = when (relation.operand) {
        'n' -> operands.n
        'i' -> operands.i.toDouble()
        'v' -> operands.v.toDouble()
        'w' -> operands.w.toDouble()
        'f' -> operands.f.toDouble()
        't' -> operands.t.toDouble()
        'c' -> operands.c.toDouble()
        'e' -> operands.e.toDouble()
        else -> error("unreachable")
    }
    val modulo = relation.modulo
    if (modulo != null && modulo != 0L) {
        actual = actual % modulo.toDouble()
        if (actual < 0.0) actual = -actual // CLDR operands are non-negative; be defensive.
    }
    // CLDR n itself is absolute; all generated operands are non-negative. CLDR
    // `=` + `a..b` range lists match integer values inside inclusive bounds.
    val result = relation.ranges.any { range ->
        actual % 1.0 == 0.0 && actual >= range.start.toDouble() && actual <= range.endInclusive.toDouble()
    }
    return if (relation.negated) !result else result
}

private fun parseOperands(rawQuantity: String, compactExponent: Int): PluralOperands {
    require(rawQuantity.isNotEmpty()) { "quantity must not be empty" }
    require(PLAIN_NUMBER.matches(rawQuantity)) {
        "quantity is not a plain decimal number: '$rawQuantity'"
    }
    val unsignedRaw = when {
        rawQuantity.startsWith("+") || rawQuantity.startsWith("-") -> rawQuantity.drop(1)
        else -> rawQuantity
    }
    val dot = unsignedRaw.indexOf('.')
    val intRaw = if (dot >= 0) unsignedRaw.substring(0, dot) else unsignedRaw
    val fracRaw = if (dot >= 0) unsignedRaw.substring(dot + 1) else ""
    val intPart = intRaw.ifEmpty { "0" }
    // Digits beyond Long range must fail loudly: substituting a sentinel would
    // silently evaluate CLDR rules (`i % 10`, ...) against a meaningless value.
    val integerValue = intPart.toLongOrNull()
        ?: throw IllegalArgumentException("CLDR plural quantity integer digits exceed the supported range: '$rawQuantity'")
    val scale = pow10Double(compactExponent)
    val numericValue = (intPart + "." + fracRaw.ifEmpty { "0" }).toDoubleOrNull()
    require(numericValue != null && numericValue.isFinite()) { "quantity is out of range: '$rawQuantity'" }
    // CLDR operands for compact formatting are measured after applying `c`.
    val expandedIntegerDigits = if (compactExponent == 0) integerValue else integerValueSafe(rawQuantity, compactExponent)
    val i = if (compactExponent == 0) integerValue else expandedIntegerDigits
    val n = numericValue * scale
    val v = fracRaw.length
    val w = fracRaw.trimEnd('0').length
    val f = fracRaw.ifEmpty { "0" }.toLongOrNull()
        ?: throw IllegalArgumentException("CLDR plural quantity fraction digits exceed the supported range: '$rawQuantity'")
    val t = fracRaw.trimEnd('0').ifEmpty { "0" }.toLongOrNull()
        ?: throw IllegalArgumentException("CLDR plural quantity fraction digits exceed the supported range: '$rawQuantity'")
    return PluralOperands(
        n = kotlin.math.abs(n),
        i = kotlin.math.abs(i),
        v = v,
        w = w,
        f = kotlin.math.abs(f),
        t = kotlin.math.abs(t),
        c = compactExponent,
        e = compactExponent,
    )
}

private fun integerValueSafe(rawQuantity: String, compactExponent: Int): Long {
    // Best-effort integer-digit operand for compact mantissas; uncompacted callers don't reach here.
    val unsignedRaw = rawQuantity.trimStart('+', '-')
    val dot = unsignedRaw.indexOf('.')
    val intRaw = (if (dot >= 0) unsignedRaw.substring(0, dot) else unsignedRaw).ifEmpty { "0" }
    val fracRaw = if (dot >= 0) unsignedRaw.substring(dot + 1) else ""
    val shifted = if (compactExponent >= fracRaw.length) {
        intRaw + fracRaw + "0".repeat(compactExponent - fracRaw.length)
    } else {
        intRaw + fracRaw.take(compactExponent)
    }
    return shifted.trimStart('0').ifEmpty { "0" }.toLongOrNull()
        ?: throw IllegalArgumentException("CLDR plural quantity integer digits exceed the supported range: '$rawQuantity'")
}

private fun pow10Double(p: Int): Double {
    var result = 1.0
    repeat(p) { result *= 10.0 }
    return result
}
