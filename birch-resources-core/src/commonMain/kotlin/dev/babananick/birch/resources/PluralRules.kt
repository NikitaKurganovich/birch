package dev.babananick.birch.resources

import kotlin.math.abs

/**
 * Pure-Kotlin CLDR **cardinal** plural evaluator, compiled directly from
 * Unicode CLDR (CLDR 49 / Unicode 16) rule tables — no `icu4j`, no regex
 * runtime parsing, no platform formatter.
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
    evaluateCardinal(localeTag, abs(quantity.toLong()), v = 0, w = 0, f = 0L, t = 0L, c = 0)

/**
 * Cardinal plural category for [localeTag] and a raw decimal [quantity].
 * Unlike [Int], the string form preserves visible fractional digits and
 * trailing zeros: `"1"`, `"1.0"`, `"1.00"`, `"1.50"`, `"-1.50"`.
 * Accepts leading `+`, leading zeros, and `.5` / `1.` shorthand.
 * Throws [IllegalArgumentException] if [quantity] isn't a plain decimal
 * number. Compact exponent forms (`1c3`) go through [pluralCategoryCompact].
 */
public fun pluralCategory(localeTag: String, quantity: String): PluralCategory =
    evaluateCardinalParsed(localeTag, quantity.trim(), compactExponent = 0)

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
    return evaluateCardinalParsed(localeTag, mantissa.trim(), compactExponent)
}

/**
 * CLDR **ordinal** plural category (`1st`, `2nd`, `3rd`, French `1re`,
 * `2e`, ...). Full generated CLDR ordinal tables; integer [quantity];
 * unknown locales return [PluralCategory.Other]. Distinct from
 * [pluralCategory], which selects *cardinal* forms.
 */
public fun ordinalCategory(localeTag: String, quantity: Int): PluralCategory {
    val i = abs(quantity.toLong())
    fastCanonicalSimpleTag(localeTag)?.let { canonical ->
        GeneratedCldrOrdinalPlurals.evaluate(canonical, i)?.let { return it }
    }
    for (candidate in localeFallbackChain(localeTag)) {
        GeneratedCldrOrdinalPlurals.evaluate(candidate, i)?.let { return it }
    }
    return PluralCategory.Other
}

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
    fastCanonicalSimpleTag(localeTag)?.let { canonical ->
        GeneratedCldrPluralRanges.evaluate(canonical, startCategory, endCategory)?.let { return it }
    }
    for (candidate in localeFallbackChain(localeTag)) {
        GeneratedCldrPluralRanges.evaluate(candidate, startCategory, endCategory)?.let { return it }
    }
    return PluralCategory.Other
}

private fun evaluateCardinal(
    localeTag: String,
    i: Long,
    v: Int,
    w: Int,
    f: Long,
    t: Long,
    c: Int,
): PluralCategory {
    fastCanonicalSimpleTag(localeTag)?.let { canonical ->
        GeneratedCldrCardinalPlurals.evaluate(canonical, i, v, w, f, t, c)?.let { return it }
    }
    for (candidate in localeFallbackChain(localeTag)) {
        GeneratedCldrCardinalPlurals.evaluate(candidate, i, v, w, f, t, c)?.let { return it }
    }
    return PluralCategory.Other
}

private val PLAIN_NUMBER = Regex("""^[+-]?(?:\d+(?:\.\d*)?|\.\d+)$""")

private fun evaluateCardinalParsed(
    localeTag: String,
    rawQuantity: String,
    compactExponent: Int,
): PluralCategory {
    require(compactExponent in 0..18) { "compactExponent must be in 0..18: $compactExponent" }
    require(rawQuantity.isNotEmpty()) { "quantity must not be empty" }
    require(PLAIN_NUMBER.matches(rawQuantity)) {
        "quantity is not a plain decimal number: '$rawQuantity'"
    }
    val unsignedRaw = if (rawQuantity[0] == '+' || rawQuantity[0] == '-') rawQuantity.substring(1) else rawQuantity
    val dot = unsignedRaw.indexOf('.')
    val intRaw = if (dot >= 0) unsignedRaw.substring(0, dot) else unsignedRaw
    val fracRaw = if (dot >= 0) unsignedRaw.substring(dot + 1) else ""

    val shiftedIntRaw = when {
        compactExponent == 0 -> intRaw
        compactExponent >= fracRaw.length -> intRaw + fracRaw + "0".repeat(compactExponent - fracRaw.length)
        else -> intRaw + fracRaw.substring(0, compactExponent)
    }
    val shiftedFracRaw = when {
        compactExponent == 0 -> fracRaw
        compactExponent >= fracRaw.length -> ""
        else -> fracRaw.substring(compactExponent)
    }

    val intPart = shiftedIntRaw.trimStart('0').ifEmpty { "0" }
    val i = intPart.toLongOrNull()
        ?: throw IllegalArgumentException("CLDR plural quantity integer digits exceed the supported range: '$rawQuantity'")

    val v = shiftedFracRaw.length
    val trimmedFrac = shiftedFracRaw.trimEnd('0')
    val w = trimmedFrac.length
    val f = shiftedFracRaw.ifEmpty { "0" }.toLongOrNull()
        ?: throw IllegalArgumentException("CLDR plural quantity fraction digits exceed the supported range: '$rawQuantity'")
    val t = trimmedFrac.ifEmpty { "0" }.toLongOrNull()
        ?: throw IllegalArgumentException("CLDR plural quantity fraction digits exceed the supported range: '$rawQuantity'")

    return evaluateCardinal(
        localeTag = localeTag,
        i = abs(i),
        v = v,
        w = w,
        f = abs(f),
        t = abs(t),
        c = compactExponent,
    )
}
