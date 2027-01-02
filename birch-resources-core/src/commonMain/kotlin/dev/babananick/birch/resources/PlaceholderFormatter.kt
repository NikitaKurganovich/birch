package dev.babananick.birch.resources

import kotlin.math.abs
import kotlin.math.floor

/**
 * Deterministic typed placeholder formatting. Canonical XML placeholders:
 *
 * | Input | Arg |
 * |---|---|
 * | `%s`, `%1$s`, `%2$s` | String (any value renders via `toString`; `null` renders `"null"`) |
 * | `%d`, `%1$d` | integer-valued number (`Int`, `Long`, `Short`, `Byte`, ...); numeric value must not have a fraction |
 * | `%f`, `%.2f`, `%1$.2f` | floating point (`Double`, `Float`, ...); precision = digits after `.`, default 6 |
 * | `%%` | literal `%`, consumes no argument |
 *
 * Positional `%n$` selects the 1-based argument; implicit placeholders take
 * arguments in order. Throws [IllegalArgumentException] on missing arguments
 * or type mismatches (generated typed formatters make this impossible; the
 * runtime check guards hand-written templates).
 */
public fun formatPlaceholders(template: String, args: List<Any?>): String {
    if ('%' !in template) return template
    val out = StringBuilder(template.length + 16)
    for (part in parsePlaceholdersCached(template)) {
        when (part) {
            is PlaceholderPart.Literal -> out.append(part.text)
            is PlaceholderPart.Percent -> out.append('%')
            is PlaceholderPart.Argument -> renderArgument(out, part, args)
        }
    }
    return out.toString()
}

private fun renderArgument(
    out: StringBuilder,
    placeholder: PlaceholderPart.Argument,
    args: List<Any?>,
) {
    val argIndex = placeholder.argumentIndex - 1
    if (argIndex !in args.indices) {
        throw IllegalArgumentException(
            "Missing argument ${placeholder.argumentIndex} for placeholder at ${placeholder.sourceOffset}",
        )
    }
    val arg = args[argIndex]
    when (placeholder.type) {
        PlaceholderType.String -> out.append(arg?.toString() ?: "null")
        PlaceholderType.Integer -> {
            val number = arg as? Number
                ?: throw IllegalArgumentException(
                    "Argument ${placeholder.argumentIndex} for %d must be an integer number, was ${arg ?: "null"}",
                )
            val numericValue = number.toDouble()
            val integerValue = number.toLong()
            // Kotlin/JS `is Int` doesn't reject a runtime `1.5`; check numeric integrality and Long range explicitly.
            if (!numericValue.isFinite() ||
                numericValue >= 9223372036854775808.0 ||
                numericValue < -9223372036854775808.0 ||
                numericValue != integerValue.toDouble()
            ) {
                throw IllegalArgumentException(
                    "Argument ${placeholder.argumentIndex} for %d must be an integer number, was $number",
                )
            }
            out.append(integerValue.toString())
        }
        PlaceholderType.Float -> {
            val number = arg as? Number
                ?: throw IllegalArgumentException(
                    "Argument ${placeholder.argumentIndex} for %f must be a floating-point number, was ${arg ?: "null"}",
                )
            out.append(formatFixed(number.toDouble(), placeholder.precision ?: 6))
        }
    }
}

/**
 * Fixed-precision rendering of [value] with [precision] digits after `.`,
 * rounding half away from zero, no exponent. `formatFixed(1.5, 2) == "1.50"`.
 * Values whose rounded magnitude overflows `Long` are rendered through a
 * decimal-digit expansion instead of saturating, and rounding to a zero
 * result drops the sign (`formatFixed(-0.001, 2) == "0.00"`).
 */
public fun formatFixed(value: Double, precision: Int): String {
    require(precision in 0..18) { "precision out of range: $precision" }
    if (value.isNaN()) return "NaN"
    if (value.isInfinite()) return if (value > 0) "Infinity" else "-Infinity"
    val negative = value < 0.0
    val absValue = abs(value)
    val p = precision
    val factor = pow10(p)
    val scaled = absValue * factor
    if (scaled <= MAX_SCALED_VALUE) {
        val scaledTotal = floor(scaled + 0.5).toLong()
        val intPart = scaledTotal / factor.toLong()
        val fracPart = scaledTotal % factor.toLong()
        val result = StringBuilder()
        if (negative && scaledTotal != 0L) result.append('-')
        result.append(intPart.toString())
        if (p > 0) {
            result.append('.')
            result.append(fracPart.toString().padStart(p, '0'))
        }
        return result.toString()
    }

    // Overflow path: the scaled value no longer fits a Long. Expand the
    // double's decimal digits and round the printed decimal at [p].
    val (rawIntDigits, rawFracDigits) = expandPlainDecimal(absValue)
    var intDigits = rawIntDigits
    val fracDigits = StringBuilder()
    for (index in 0 until p) fracDigits.append(rawFracDigits.getOrNull(index) ?: '0')
    val roundDigit = if (p == 0) rawFracDigits.firstOrNull() else rawFracDigits.getOrNull(p)
    if (roundDigit != null && roundDigit >= '5') {
        var carry = true
        for (index in fracDigits.length - 1 downTo 0) {
            val next = fracDigits[index] + 1
            if (next > '9') {
                fracDigits[index] = '0'
            } else {
                fracDigits[index] = next
                carry = false
                break
            }
        }
        if (carry) {
            val incremented = incrementDecimalDigits(intDigits)
            intDigits = incremented
        }
    }
    val result = StringBuilder(intDigits.length + p + 2)
    if (negative) result.append('-')
    result.append(intDigits)
    if (p > 0) {
        result.append('.')
        result.append(fracDigits)
    }
    return result.toString()
}

private const val MAX_SCALED_VALUE: Double = 9_007_199_254_740_991.0 // 2^53 - 1: exact Double integer limit

/** Increments a digit string by one (`"999"` → `"1000"`); never empty. */
private fun incrementDecimalDigits(digits: String): String {
    val out = StringBuilder(digits)
    for (index in out.length - 1 downTo 0) {
        val next = out[index] + 1
        if (next > '9') {
            out[index] = '0'
        } else {
            out[index] = next
            return out.toString()
        }
    }
    out.insert(0, '1')
    return out.toString()
}

/**
 * Shortest round-trip decimal expansion of a positive finite [value] into
 * (integer digits, fraction digits) without an exponent, e.g. `1e21` →
 * `("1" + 21 zeros, "")`.
 */
private fun expandPlainDecimal(value: Double): Pair<String, String> {
    val rendered = value.toString()
    val exponentSeparator = rendered.indexOfFirst { it == 'E' || it == 'e' }
    val mantissa = if (exponentSeparator >= 0) rendered.substring(0, exponentSeparator) else rendered
    val exponent = if (exponentSeparator >= 0) rendered.substring(exponentSeparator + 1).toInt() else 0
    val dot = mantissa.indexOf('.')
    val digits = if (dot >= 0) mantissa.substring(0, dot) + mantissa.substring(dot + 1) else mantissa
    val pointPosition = (if (dot >= 0) dot else mantissa.length) + exponent
    return when {
        pointPosition <= 0 -> "0" to "0".repeat(-pointPosition) + digits
        pointPosition >= digits.length -> (digits + "0".repeat(pointPosition - digits.length)) to ""
        else -> digits.substring(0, pointPosition) to digits.substring(pointPosition)
    }
}

private fun pow10(p: Int): Double {
    var result = 1.0
    repeat(p) { result *= 10.0 }
    return result
}
