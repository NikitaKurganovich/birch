package dev.babananick.birch.core.widgets

import androidx.compose.runtime.Immutable

@Immutable
public fun interface InputTransformation {
    public fun TextFieldBuffer.transformInput()
}

public infix fun InputTransformation.then(other: InputTransformation): InputTransformation =
    InputTransformation {
        with(this@then) { transformInput() }
        with(other) { transformInput() }
    }

public object InputTransformations {
    /** Truncates to at most [maxChars] UTF-16 code units, preserving whole surrogate pairs. */
    public fun maxLength(maxChars: Int): InputTransformation {
        require(maxChars >= 0) { "maxChars must be nonnegative" }
        return InputTransformation {
            if (length > maxChars) {
                val text = asCharSequence()
                delete(text.codePointBoundaryAtOrBefore(maxChars), length)
            }
        }
    }

    public fun digitsOnly(): InputTransformation = filter { it.isDigit() }

    /** Keeps digits, one separator, and an optional leading minus. Accepts incomplete decimals. */
    public fun decimal(
        maxFractionDigits: Int = 2,
        allowNegative: Boolean = false,
        decimalSeparator: Char = '.',
    ): InputTransformation {
        require(maxFractionDigits >= 0) { "maxFractionDigits must be nonnegative" }
        return InputTransformation {
            var atStart = true
            var seenSeparator = false
            var fractionDigits = 0
            retainCharacters { char ->
                val keep = when {
                    char.isDigit() && !seenSeparator -> true
                    char.isDigit() && fractionDigits < maxFractionDigits -> {
                        fractionDigits++
                        true
                    }
                    char.isDigit() -> false
                    char == '-' && atStart && allowNegative -> true
                    char == decimalSeparator && !seenSeparator -> {
                        seenSeparator = true
                        maxFractionDigits > 0
                    }
                    else -> false
                }
                if (keep) atStart = false
                keep
            }
        }
    }

    /** Retains a surrogate pair when both of its code units satisfy [predicate]. */
    public fun filter(predicate: (Char) -> Boolean): InputTransformation = InputTransformation {
        retainCharacters(predicate)
    }

    /** Reverts the edit if the resulting text does not match the entire [pattern]. */
    public fun regex(pattern: Regex): InputTransformation = InputTransformation {
        if (!pattern.matches(asCharSequence())) revertAllChanges()
    }

    public fun allCaps(): InputTransformation = InputTransformation { changeCase(String::uppercase) }

    public fun lowercase(): InputTransformation = InputTransformation { changeCase(String::lowercase) }

    public fun trimWhitespace(): InputTransformation = InputTransformation {
        val text = asCharSequence()
        var start = 0
        var end = text.length
        while (start < end && text[start].isWhitespace()) start++
        while (end > start && text[end - 1].isWhitespace()) end--
        delete(end, length)
        delete(0, start)
    }

    public fun singleLine(): InputTransformation = filter {
        it != '\n' && it != '\r' && it != '\u0085' && it != '\u2028' && it != '\u2029'
    }
}

private fun TextFieldBuffer.retainCharacters(predicate: (Char) -> Boolean) {
    val text = asCharSequence()
    val originalSelection = selection
    var start = originalSelection.start
    var end = originalSelection.end
    val filtered = buildString(text.length) {
        var offset = 0
        while (offset < text.length) {
            val next = text.nextCodePointOffset(offset)
            val retainFirst = predicate(text[offset])
            val retainSecond = next - offset == 1 || predicate(text[offset + 1])
            if (retainFirst && retainSecond) {
                append(text, offset, next)
            } else {
                start -= (originalSelection.start - offset).coerceIn(0, next - offset)
                end -= (originalSelection.end - offset).coerceIn(0, next - offset)
            }
            offset = next
        }
    }
    if (filtered.length != text.length) {
        replace(0, length, filtered)
        selection = TextRange(start, end)
    }
}

private fun TextFieldBuffer.changeCase(transform: (String) -> String) {
    val original = asCharSequence().toString()
    val transformed = transform(original)
    if (transformed == original) return
    val previousSelection = selection
    fun mapOffset(offset: Int): Int = when (offset) {
        0 -> 0
        original.length -> transformed.length
        else -> transform(original.substring(0, original.codePointBoundaryAtOrBefore(offset))).length
    }
    replace(0, length, transformed)
    selection = TextRange(mapOffset(previousSelection.start), mapOffset(previousSelection.end))
}

internal fun CharSequence.nextCodePointOffset(offset: Int): Int =
    if (offset + 1 < length && this[offset].isHighSurrogate() && this[offset + 1].isLowSurrogate()) {
        offset + 2
    } else {
        offset + 1
    }

private fun CharSequence.codePointBoundaryAtOrBefore(offset: Int): Int =
    if (offset in 1 until length && nextCodePointOffset(offset - 1) > offset) offset - 1 else offset
