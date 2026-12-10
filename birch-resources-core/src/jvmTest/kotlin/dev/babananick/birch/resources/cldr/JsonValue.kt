package dev.babananick.birch.resources.cldr

/**
 * Minimal JSON reader for the pinned CLDR snapshot. Scope is deliberately
 * small: CLDR supplemental files need objects, arrays, strings, numbers,
 * booleans, and null — no streaming, no schema, no dependencies.
 */
internal sealed interface JsonValue {
    data class ObjectValue(val entries: Map<String, JsonValue>) : JsonValue
    data class ArrayValue(val items: List<JsonValue>) : JsonValue
    data class StringValue(val value: String) : JsonValue
    data class NumberValue(val raw: String) : JsonValue
    data class BooleanValue(val value: Boolean) : JsonValue
    data object NullValue : JsonValue
}

internal operator fun JsonValue.get(key: String): JsonValue =
    (this as? JsonValue.ObjectValue)?.entries?.get(key)
        ?: throw IllegalArgumentException("JSON value has no object key '$key'")

internal fun JsonValue.asObject(): Map<String, JsonValue> =
    (this as? JsonValue.ObjectValue)?.entries
        ?: throw IllegalArgumentException("JSON value is not an object")

internal fun JsonValue.asArray(): List<JsonValue> =
    (this as? JsonValue.ArrayValue)?.items
        ?: throw IllegalArgumentException("JSON value is not an array")

internal fun JsonValue.asString(): String =
    (this as? JsonValue.StringValue)?.value
        ?: throw IllegalArgumentException("JSON value is not a string")

internal fun parseJson(text: String): JsonValue {
    val reader = JsonReader(text)
    val value = reader.readValue()
    reader.skipWhitespace()
    require(reader.atEnd()) { "Trailing JSON content at offset ${reader.offset}" }
    return value
}

private class JsonReader(private val text: String) {
    var offset: Int = 0
        private set

    fun atEnd(): Boolean = offset >= text.length

    fun skipWhitespace() {
        while (offset < text.length && text[offset].isJsonWhitespace()) offset++
    }

    fun readValue(): JsonValue {
        skipWhitespace()
        require(!atEnd()) { "Unexpected end of JSON" }
        return when (val char = text[offset]) {
            '{' -> readObject()
            '[' -> readArray()
            '"' -> JsonValue.StringValue(readString())
            't' -> readLiteral("true", JsonValue.BooleanValue(true))
            'f' -> readLiteral("false", JsonValue.BooleanValue(false))
            'n' -> readLiteral("null", JsonValue.NullValue)
            else -> {
                require(char == '-' || char.isDigit()) { "Unexpected JSON character '$char' at offset $offset" }
                readNumber()
            }
        }
    }

    private fun readObject(): JsonValue.ObjectValue {
        expect('{')
        val entries = LinkedHashMap<String, JsonValue>()
        skipWhitespace()
        if (peek() == '}') {
            offset++
            return JsonValue.ObjectValue(entries)
        }
        while (true) {
            skipWhitespace()
            val key = readString()
            skipWhitespace()
            expect(':')
            val value = readValue()
            require(entries.put(key, value) == null) { "Duplicate JSON key '$key'" }
            skipWhitespace()
            when (next()) {
                ',' -> continue
                '}' -> return JsonValue.ObjectValue(entries)
                else -> throw IllegalArgumentException("Expected ',' or '}' at offset $offset")
            }
        }
    }

    private fun readArray(): JsonValue.ArrayValue {
        expect('[')
        val items = mutableListOf<JsonValue>()
        skipWhitespace()
        if (peek() == ']') {
            offset++
            return JsonValue.ArrayValue(items)
        }
        while (true) {
            items += readValue()
            skipWhitespace()
            when (next()) {
                ',' -> continue
                ']' -> return JsonValue.ArrayValue(items)
                else -> throw IllegalArgumentException("Expected ',' or ']' at offset $offset")
            }
        }
    }

    private fun readString(): String {
        expect('"')
        val builder = StringBuilder()
        while (true) {
            require(!atEnd()) { "Unterminated JSON string" }
            when (val char = next()) {
                '"' -> return builder.toString()
                '\\' -> builder.append(readEscape())
                else -> builder.append(char)
            }
        }
    }

    private fun readEscape(): Char = when (val escaped = next()) {
        '"' -> '"'
        '\\' -> '\\'
        '/' -> '/'
        'b' -> '\b'
        'f' -> '\u000c'
        'n' -> '\n'
        'r' -> '\r'
        't' -> '\t'
        'u' -> {
            require(offset + 4 <= text.length) { "Truncated JSON unicode escape" }
            val hex = text.substring(offset, offset + 4)
            offset += 4
            hex.toIntOrNull(16)?.toChar()
                ?: throw IllegalArgumentException("Invalid JSON unicode escape '$hex'")
        }
        else -> throw IllegalArgumentException("Invalid JSON escape '\\$escaped' at offset $offset")
    }

    private fun readNumber(): JsonValue.NumberValue {
        val start = offset
        if (peek() == '-') offset++
        consumeDigits()
        if (!atEnd() && peek() == '.') {
            offset++
            consumeDigits()
        }
        if (!atEnd() && (peek() == 'e' || peek() == 'E')) {
            offset++
            if (!atEnd() && (peek() == '+' || peek() == '-')) offset++
            consumeDigits()
        }
        return JsonValue.NumberValue(text.substring(start, offset))
    }

    private fun consumeDigits() {
        require(!atEnd() && peek().isDigit()) { "Expected JSON number digits at offset $offset" }
        while (!atEnd() && peek().isDigit()) offset++
    }

    private fun <T : JsonValue> readLiteral(literal: String, value: T): T {
        require(text.startsWith(literal, offset)) { "Expected '$literal' at offset $offset" }
        offset += literal.length
        return value
    }

    private fun expect(char: Char) {
        require(!atEnd() && next() == char) { "Expected '$char' at offset ${offset - 1}" }
    }

    private fun peek(): Char {
        require(!atEnd()) { "Unexpected end of JSON" }
        return text[offset]
    }

    private fun next(): Char {
        require(!atEnd()) { "Unexpected end of JSON" }
        return text[offset++]
    }

    private fun Char.isJsonWhitespace(): Boolean = this == ' ' || this == '\n' || this == '\r' || this == '\t'
}
