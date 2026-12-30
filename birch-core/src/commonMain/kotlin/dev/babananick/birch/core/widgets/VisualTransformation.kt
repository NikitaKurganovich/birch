package dev.babananick.birch.core.widgets

import androidx.compose.runtime.Immutable

/** Maps UTF-16 caret offsets between the raw text and its display text. */
public interface OffsetMapping {
    public fun originalToTransformed(offset: Int): Int
    public fun transformedToOriginal(offset: Int): Int

    public companion object {
        public val Identity: OffsetMapping = object : OffsetMapping {
            override fun originalToTransformed(offset: Int): Int = offset
            override fun transformedToOriginal(offset: Int): Int = offset
        }
    }
}

@Immutable
public data class TransformedText(
    public val text: String,
    public val offsetMapping: OffsetMapping,
)

@Immutable
public fun interface VisualTransformation {
    public fun filter(text: String): TransformedText
}

public object VisualTransformations {
    public val None: VisualTransformation = VisualTransformation { TransformedText(it, OffsetMapping.Identity) }

    /** Requests native secure input. The display fallback emits one mask per Unicode code point. */
    public data class Password(public val mask: Char = '\u2022') : VisualTransformation {
        override fun filter(text: String): TransformedText {
            val display = DisplayText(text, text.length)
            while (display.hasSource) display.appendMask(mask)
            return display.build()
        }
    }

    /**
     * Each slot holds one Unicode code point. Empty slots and their preceding literals are
     * omitted unless a [placeholderChar] is supplied. Overflow is displayed as-is after the
     * pattern. Use [InputTransformations.maxLength] to limit stored input.
     * Clicks on literals or placeholders map to the adjacent raw caret.
     */
    public data class Mask(
        public val pattern: String,
        public val slotChar: Char = '#',
        public val placeholderChar: Char? = null,
    ) : VisualTransformation {
        override fun filter(text: String): TransformedText {
            val display = DisplayText(text, pattern.length + text.length)
            val lastSlot = pattern.lastIndexOf(slotChar)
            for ((index, char) in pattern.withIndex()) {
                if (char == slotChar) {
                    if (display.hasSource) {
                        display.appendSource()
                    } else {
                        val placeholder = placeholderChar ?: break
                        display.appendLiteral(placeholder, advanceCaret = false)
                    }
                } else if (index > lastSlot || display.hasSource || placeholderChar != null) {
                    display.appendLiteral(char, advanceCaret = display.hasSource)
                }
            }
            while (display.hasSource) display.appendSource()
            return display.build()
        }
    }

    public data class Prefix(public val prefix: String) : VisualTransformation {
        override fun filter(text: String): TransformedText = TransformedText(
            prefix + text,
            AffixOffsetMapping(text.length, prefix.length, 0),
        )
    }

    public data class Suffix(public val suffix: String) : VisualTransformation {
        override fun filter(text: String): TransformedText = TransformedText(
            text + suffix,
            AffixOffsetMapping(text.length, 0, suffix.length),
        )
    }

    /** Groups the digits of the integer part, leaving any leading sign and fractional part intact. */
    public data class NumberFormat(
        public val thousandsSeparator: Char = ',',
        public val decimalSeparator: Char = '.',
    ) : VisualTransformation {
        override fun filter(text: String): TransformedText {
            val integerEnd = text.indexOf(decimalSeparator).let { if (it < 0) text.length else it }
            val integerStart = if (text.startsWith('+') || text.startsWith('-')) 1 else 0
            val integerLength = integerEnd - integerStart
            if (integerLength <= 3 || (integerStart until integerEnd).any { !text[it].isDigit() }) {
                return TransformedText(text, OffsetMapping.Identity)
            }
            val display = DisplayText(text, text.length + (integerLength - 1) / 3)
            while (display.hasSource) {
                val offset = display.originalOffset
                if (offset > integerStart && offset < integerEnd && (integerEnd - offset) % 3 == 0) {
                    display.appendLiteral(thousandsSeparator, advanceCaret = true)
                }
                display.appendSource()
            }
            return display.build()
        }
    }
}

private class AffixOffsetMapping(
    private val originalLength: Int,
    private val prefixLength: Int,
    suffixLength: Int,
) : OffsetMapping {
    private val transformedLength = prefixLength + originalLength + suffixLength

    override fun originalToTransformed(offset: Int): Int =
        offset.coerceIn(0, originalLength) + prefixLength

    override fun transformedToOriginal(offset: Int): Int =
        (offset.coerceIn(0, transformedLength) - prefixLength).coerceIn(0, originalLength)
}

private class DisplayText(private val source: String, capacity: Int) {
    private val text = StringBuilder(capacity)
    private val originalToDisplay = IntArray(source.length + 1)
    private val displayToOriginal = IntArray(capacity + 1)

    var originalOffset: Int = 0
        private set
    val hasSource: Boolean get() = originalOffset < source.length

    fun appendSource() {
        val end = source.nextCodePointOffset(originalOffset)
        while (originalOffset < end) {
            text.append(source[originalOffset++])
            originalToDisplay[originalOffset] = text.length
            displayToOriginal[text.length] = originalOffset
        }
    }

    fun appendMask(mask: Char) {
        val end = source.nextCodePointOffset(originalOffset)
        for (offset in originalOffset + 1 until end) originalToDisplay[offset] = text.length
        originalOffset = end
        text.append(mask)
        originalToDisplay[end] = text.length
        displayToOriginal[text.length] = end
    }

    fun appendLiteral(char: Char, advanceCaret: Boolean) {
        text.append(char)
        displayToOriginal[text.length] = originalOffset
        if (advanceCaret) originalToDisplay[originalOffset] = text.length
    }

    fun build(): TransformedText {
        val displayLength = text.length
        return TransformedText(
            text.toString(),
            DisplayOffsetMapping(originalToDisplay, displayToOriginal, displayLength),
        )
    }
}

private class DisplayOffsetMapping(
    private val originalToDisplay: IntArray,
    private val displayToOriginal: IntArray,
    private val displayLength: Int,
) : OffsetMapping {
    override fun originalToTransformed(offset: Int): Int =
        originalToDisplay[offset.coerceIn(0, originalToDisplay.lastIndex)]

    override fun transformedToOriginal(offset: Int): Int =
        displayToOriginal[offset.coerceIn(0, displayLength)]
}
