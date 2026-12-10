package dev.babananick.birch.resources

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertTrue

class JsonParserTest {

    @Test
    fun parsesLocaleChunkShape() {
        val json = """
            {"strings":{"app_name":"Bouleau"},
             "plurals":{"apples":{"one":"%1${'$'}d pomme","other":"%1${'$'}d pommes"}},
             "stringArrays":{"colors":["Rouge","Bleu"]}}
        """.trimIndent()
        val value = parseJson(json)
        val members = assertIs<JsonObject>(value).members
        assertEquals("Bouleau", members["strings"].asObjectOrNull().orEmpty()["app_name"].asStringOrNull())
        val plurals = assertIs<JsonObject>(members["plurals"]).members
        val apples = assertIs<JsonObject>(plurals.getValue("apples")).members
        assertEquals("%1\$d pomme", apples.getValue("one").asStringOrNull())
        val stringArrays = assertIs<JsonObject>(members["stringArrays"]).members
        assertEquals(listOf("Rouge", "Bleu"), assertIs<JsonArray>(stringArrays.getValue("colors")).items.map { assertIs<JsonString>(it).value })
    }

    @Test
    fun parsesEscapesAndUnicode() {
        val json = "\"quote\\\" backslash\\n newline \\u00e9 \\uD83D\\uDE00\""
        val value = assertIs<JsonString>(parseJson(json))
        assertEquals("quote\" backslash\n newline é 😀", value.value)
    }

    @Test
    fun parsesNumbersAndLiterals() {
        assertEquals(42.0, assertIs<JsonNumber>(parseJson("42")).value)
        assertEquals(-3.5, assertIs<JsonNumber>(parseJson("-3.5")).value)
        assertEquals(1.0E3, assertIs<JsonNumber>(parseJson("1e3")).value)
        assertEquals(true, assertIs<JsonBoolean>(parseJson("true")).value)
        assertTrue(parseJson("null") is JsonNull)
        assertEquals(emptyMap(), assertIs<JsonObject>(parseJson("{}")).members)
        assertEquals(emptyList(), assertIs<JsonArray>(parseJson("[]")).items)
    }

    @Test
    fun rejectsMalformedJson() {
        assertFailsWith<IllegalArgumentException> { parseJson("{") }
        assertFailsWith<IllegalArgumentException> { parseJson("{\"a\":}") }
        assertFailsWith<IllegalArgumentException> { parseJson("{\"a\" 1}") }
        assertFailsWith<IllegalArgumentException> { parseJson("[1,]") }
        assertFailsWith<IllegalArgumentException> { parseJson("\"unterminated") }
        assertFailsWith<IllegalArgumentException> { parseJson("{} trailing") }
        assertFailsWith<IllegalArgumentException> { parseJson("") }
        assertFailsWith<IllegalArgumentException> { parseJson("\"\\uD83D\"") } // lone high surrogate
    }
}
