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
    val out = StringBuilder(template.length + 16)
    for (part in parsePlaceholders(template)) {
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
            // Kotlin/JS `is Int` doesn't reject a runtime `1.5`; check numeric integrality explicitly.
            if (!numericValue.isFinite() || numericValue != integerValue.toDouble()) {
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
 */
public fun formatFixed(value: Double, precision: Int): String {
    require(precision in 0..18) { "precision out of range: $precision" }
    if (value.isNaN()) return "NaN"
    if (value.isInfinite()) return if (value > 0) "Infinity" else "-Infinity"
    val negative = value < 0.0
    val p = precision
    val factor = pow10(p)
    val scaledTotal = floor(abs(value) * factor + 0.5).toLong()
    val intPart = scaledTotal / factor.toLong()
    val fracPart = scaledTotal % factor.toLong()
    val result = StringBuilder()
    if (negative) result.append('-')
    result.append(intPart.toString())
    if (p > 0) {
        result.append('.')
        result.append(fracPart.toString().padStart(p, '0'))
    }
    return result.toString()
}

private fun pow10(p: Int): Double {
    var result = 1.0
    repeat(p) { result *= 10.0 }
    return result
}
