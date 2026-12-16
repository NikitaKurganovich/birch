package dev.babananick.birch.resources

/**
 * Minimal strict JSON value model used by the Web locale-chunk runtime (R4).
 * Locale chunks are emitted by the Web resource exporter as
 * `locales/<bcp47>.json`; this parser reads them back without pulling any
 * JSON dependency (the resource runtime stays zero-dependency beyond stdlib).
 */
internal sealed interface JsonValue

internal data class JsonNull(val marker: Byte = 0) : JsonValue
internal data class JsonBoolean(val value: Boolean) : JsonValue
internal data class JsonNumber(val value: Double) : JsonValue
internal data class JsonString(val value: String) : JsonValue
internal data class JsonArray(val items: List<JsonValue>) : JsonValue
internal data class JsonObject(val members: Map<String, JsonValue>) : JsonValue

internal fun JsonValue?.asStringOrNull(): String? = (this as? JsonString)?.value

internal fun JsonValue?.asObjectOrNull(): Map<String, JsonValue>? =
    (this as? JsonObject)?.members

internal fun JsonValue?.asArrayOrNull(): List<JsonValue>? =
    (this as? JsonArray)?.items

/**
 * Parses [text] as JSON. Throws [IllegalArgumentException] with a positional
 * message on malformed input. Trailing content after the top-level value is an
 * error. Unicode surrogate pairs are decoded; lone surrogates are rejected.
 */
internal fun parseJson(text: String): JsonValue {
    val parser = JsonParser(text)
    parser.skipWhitespace()
    val value = parser.parseValue()
    parser.skipWhitespace()
    if (!parser.atEnd) parser.fail("Unexpected trailing content")
    return value
}

private class JsonParser(private val text: String) {
    private var position = 0

    val atEnd: Boolean get() = position >= text.length

    fun fail(message: String): Nothing = throw IllegalArgumentException("Invalid JSON at offset $position: $message")

    fun skipWhitespace() {
        while (position < text.length && text[position].let { it == ' ' || it == '\t' || it == '\n' || it == '\r' }) position++
    }

    fun parseValue(): JsonValue {
        if (atEnd) fail("Unexpected end of input")
        return when (text[position]) {
            '{' -> parseObject()
            '[' -> parseArray()
            '"' -> JsonString(parseString())
            't' -> parseLiteral("true", JsonBoolean(true))
            'f' -> parseLiteral("false", JsonBoolean(false))
            'n' -> parseLiteral("null", JsonNull())
            else -> parseNumber()
        }
    }

    private fun parseLiteral(literal: String, value: JsonValue): JsonValue {
        if (position + literal.length > text.length || text.substring(position, position + literal.length) != literal) {
            fail("Expected '$literal'")
        }
        position += literal.length
        return value
    }

    private var depth: Int = 0
    private val maxDepth: Int = 128

    private fun parseObject(): JsonValue {
        if (depth >= maxDepth) fail("Maximum JSON nesting depth ($maxDepth) exceeded")
        depth++
        try {
            position++ // consume '{'
            val members = LinkedHashMap<String, JsonValue>()
            skipWhitespace()
            if (!atEnd && text[position] == '}') {
                position++
                return JsonObject(members)
            }
            while (true) {
                skipWhitespace()
                if (atEnd || text[position] != '"') fail("Expected object key string")
                val key = parseString()
                skipWhitespace()
                if (atEnd || text[position] != ':') fail("Expected ':' after object key")
                position++
                skipWhitespace()
                members[key] = parseValue()
                skipWhitespace()
                if (atEnd) fail("Unterminated object")
                when (text[position]) {
                    ',' -> position++
                    '}' -> {
                        position++
                        return JsonObject(members)
                    }
                    else -> fail("Expected ',' or '}' in object")
                }
            }
        } finally {
            depth--
        }
    }

    private fun parseArray(): JsonValue {
        if (depth >= maxDepth) fail("Maximum JSON nesting depth ($maxDepth) exceeded")
        depth++
        try {
            position++ // consume '['
            val items = mutableListOf<JsonValue>()
            skipWhitespace()
            if (!atEnd && text[position] == ']') {
                position++
                return JsonArray(items)
            }
            while (true) {
                skipWhitespace()
                items += parseValue()
                skipWhitespace()
                if (atEnd) fail("Unterminated array")
                when (text[position]) {
                    ',' -> position++
                    ']' -> {
                        position++
                        return JsonArray(items)
                    }
                    else -> fail("Expected ',' or ']' in array")
                }
            }
        } finally {
            depth--
        }
    }

    fun parseString(): String {
        position++ // consume '"'
        val builder = StringBuilder()
        while (true) {
            if (atEnd) fail("Unterminated string")
            when (val c = text[position]) {
                '"' -> {
                    position++
                    return builder.toString()
                }
                '\\' -> {
                    position++
                    if (atEnd) fail("Unterminated escape sequence")
                    when (val escape = text[position]) {
                        '"' -> builder.append('"')
                        '\\' -> builder.append('\\')
                        '/' -> builder.append('/')
                        'b' -> builder.append('\b')
                        'f' -> builder.append('\u000C')
                        'n' -> builder.append('\n')
                        'r' -> builder.append('\r')
                        't' -> builder.append('\t')
                        'u' -> builder.append(parseUnicodeEscape()) // may append a decoded surrogate pair
                        else -> fail("Unsupported escape '\\$escape'")
                    }
                    position++
                }
                else -> {
                    if (c.code < 0x20) fail("Unescaped control character in string")
                    builder.append(c)
                    position++
                }
            }
        }
    }

    private fun parseUnicodeEscape(): String {
        if (position + 4 >= text.length) fail("Truncated \\u escape")
        val hex = text.substring(position + 1, position + 5)
        val code = hex.toIntOrNull(16) ?: fail("Bad \\u escape '$hex'")
        position += 4 // caller advances past the final hex digit
        if (code in 0xD800..0xDBFF) {
            // High surrogate: expect an immediately following low surrogate pair.
            if (position + 6 < text.length && text[position + 1] == '\\' && text[position + 2] == 'u') {
                val lowHex = text.substring(position + 3, position + 7)
                val low = lowHex.toIntOrNull(16)
                if (low != null && low in 0xDC00..0xDFFF) {
                    position += 6
                    val codePoint = 0x10000 + ((code - 0xD800) shl 10) + (low - 0xDC00)
                    val high = (((codePoint - 0x10000) shr 10) + 0xD800).toChar()
                    val lowChar = (((codePoint - 0x10000) and 0x3FF) + 0xDC00).toChar()
                    return "$high$lowChar"
                }
            }
            fail("Lone high surrogate in \\u escape")
        }
        if (code in 0xDC00..0xDFFF) fail("Lone low surrogate in \\u escape")
        return code.toChar().toString()
    }

    private fun parseNumber(): JsonValue {
        val start = position
        if (!atEnd && text[position] == '-') position++
        if (atEnd || text[position] !in '0'..'9') fail("Invalid number")
        if (text[position] == '0') {
            position++
            if (!atEnd && text[position] in '0'..'9') fail("Invalid leading zero in number")
        } else {
            while (!atEnd && text[position] in '0'..'9') position++
        }
        if (!atEnd && text[position] == '.') {
            position++
            if (atEnd || text[position] !in '0'..'9') fail("Invalid number fraction")
            while (!atEnd && text[position] in '0'..'9') position++
        }
        if (!atEnd && (text[position] == 'e' || text[position] == 'E')) {
            position++
            if (!atEnd && (text[position] == '+' || text[position] == '-')) position++
            if (atEnd || text[position] !in '0'..'9') fail("Invalid number exponent")
            while (!atEnd && text[position] in '0'..'9') position++
        }
        val literal = text.substring(start, position)
        val value = literal.toDoubleOrNull() ?: fail("Invalid number '$literal'")
        if (!value.isFinite()) fail("Non-finite number '$literal'")
        return JsonNumber(value)
    }
}
