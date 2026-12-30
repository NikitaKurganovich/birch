package dev.babananick.birch.ios

import dev.babananick.birch.core.BirchTextFieldNode
import dev.babananick.birch.core.widgets.InputTransformations
import dev.babananick.birch.core.widgets.KeyboardOptions
import dev.babananick.birch.core.widgets.KeyboardType
import dev.babananick.birch.core.widgets.TextRange
import dev.babananick.birch.core.widgets.VisualTransformations
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class AppleTextFieldEditorTest {
    @Test
    fun maskedInsertionFiltersAndMapsBeforeDispatch() {
        val node = object : BirchTextFieldNode() {}
        node.value = "1234"
        node.visualTransformation = VisualTransformations.Mask("##-##")
        node.inputTransformation = InputTransformations.digitsOnly()
        node.selection = TextRange(2)
        val editor = AppleTextFieldEditor(node)
        editor.sync()
        assertEquals("12-34", editor.text)
        assertEquals(TextRange(3), editor.selection)

        val events = mutableListOf<String>()
        node.onValueChange = { events += it }
        node.onSelectionChange = { events += it.toString() }
        editor.edit("12-a934", TextRange(5)) {
            assertEquals("12-934", editor.text)
            assertEquals(TextRange(4), editor.selection)
            events += "apply"
        }
        assertEquals(listOf("apply", "12934", TextRange(3).toString()), events)
    }

    @Test
    fun maskedInsertionAfterUnreportedCaretMoveKeepsLiteralsOutOfRawText() {
        val node = object : BirchTextFieldNode() {}
        node.value = "1234"
        node.visualTransformation = VisualTransformations.Mask("##-##")
        val events = mutableListOf<String>()
        node.onValueChange = { events += it }
        node.onSelectionChange = { events += it.toString() }
        val editor = AppleTextFieldEditor(node)
        editor.sync()
        assertEquals(TextRange.Zero, editor.selection)

        editor.edit("12-345", TextRange(6)) {
            assertEquals("12-345", editor.text)
            assertEquals(TextRange(6), editor.selection)
            events += "apply"
        }
        assertEquals(listOf("apply", "12345", TextRange(5).toString()), events)
    }

    @Test
    fun filteredEditRestoresDisplayAndReportsSelectionWhenRawTextIsUnchanged() {
        val node = object : BirchTextFieldNode() {}
        node.value = "1234"
        node.visualTransformation = VisualTransformations.Mask("##-##")
        node.inputTransformation = InputTransformations.digitsOnly()
        val events = mutableListOf<String>()
        node.onValueChange = { events += it }
        node.onSelectionChange = { events += it.toString() }
        val editor = AppleTextFieldEditor(node)
        editor.sync()

        editor.edit("12-34x", TextRange(6)) {
            assertEquals("12-34", editor.text)
            assertEquals(TextRange(5), editor.selection)
            events += "apply"
        }
        assertEquals(listOf("apply", TextRange(4).toString()), events)
    }

    @Test
    fun numberSeparatorDeletionFollowsCaretDirection() {
        val node = object : BirchTextFieldNode() {}
        node.value = "1234"
        node.visualTransformation = VisualTransformations.NumberFormat()
        var accepted = ""
        node.onValueChange = { accepted = it }
        val editor = AppleTextFieldEditor(node)
        editor.sync()
        editor.select(TextRange(2))
        editor.edit("1234", TextRange(1)) {}
        assertEquals("234", accepted)
        assertEquals(TextRange.Zero, editor.selection)

        editor.sync()
        editor.select(TextRange(1))
        editor.edit("1234", TextRange(1)) {}
        assertEquals("134", accepted)
        assertEquals(TextRange(1), editor.selection)
    }

    @Test
    fun selectionsMapThroughAffixesAndReadOnlyKeepsSelection() {
        val node = object : BirchTextFieldNode() {}
        node.value = "abc"
        node.visualTransformation = VisualTransformations.Prefix("ID ")
        node.selection = TextRange(2, 1)
        var selected: TextRange? = null
        node.onSelectionChange = { selected = it }
        val editor = AppleTextFieldEditor(node)
        editor.sync()
        assertEquals("ID abc", editor.text)
        assertEquals(TextRange(5, 4), editor.selection)
        assertEquals(null, selected)

        node.readOnly = true
        editor.select(TextRange(4, 1))
        assertEquals(TextRange(1, 0), selected)
        editor.edit("replacement", TextRange(11)) {
            assertEquals("ID abc", editor.text)
            assertEquals(TextRange(4, 1), editor.selection)
        }

        node.visualTransformation = VisualTransformations.Suffix(" km")
        node.selection = TextRange(1, 3)
        editor.sync()
        assertEquals("abc km", editor.text)
        assertEquals(TextRange(1, 3), editor.selection)
    }

    @Test
    fun secureInputUsesNativeMaskingAndSanitizesLineBreaks() {
        val node = object : BirchTextFieldNode() {}
        node.value = "a\nb\u2028😀"
        node.selection = TextRange(4)
        node.visualTransformation = VisualTransformations.Password()
        val editor = AppleTextFieldEditor(node)
        editor.sync()
        assertTrue(editor.secure)
        assertTrue(editor.singleLine)
        assertEquals("ab😀", editor.text)
        assertEquals(TextRange(2), editor.selection)
        assertEquals("a\nb\u2028😀", node.value)

        node.visualTransformation = VisualTransformations.Prefix("$")
        for (type in listOf(KeyboardType.Password, KeyboardType.NumberPassword)) {
            node.keyboardOptions = KeyboardOptions(keyboardType = type)
            editor.sync()
            assertTrue(editor.secure)
            assertEquals("ab😀", editor.text)
        }
    }

    @Test
    fun rapidEditsUseLocalTextAndControlledUpdatesCanEchoOrReject() {
        val node = object : BirchTextFieldNode() {}
        node.value = "aaa"
        val values = mutableListOf<String>()
        node.onValueChange = { values += it }
        val editor = AppleTextFieldEditor(node)
        editor.sync()
        editor.select(TextRange(1))
        editor.edit("aaaa", null) {}
        assertEquals(TextRange(2), editor.selection)
        editor.edit("aabaa", null) {}
        assertEquals(TextRange(3), editor.selection)
        assertEquals(listOf("aaaa", "aabaa"), values)

        node.value = values.last()
        editor.sync()
        assertEquals(TextRange(3), editor.selection)
        editor.edit("aabcaa", null) {}
        editor.sync()
        assertEquals("aabaa", editor.text)
    }

    @Test
    fun replacementHandlesLargeUtf16OffsetsAndSurrogatePairs() {
        val node = object : BirchTextFieldNode() {}
        val prefix = "x".repeat(50_000)
        node.value = prefix + "😀x"
        var accepted = ""
        node.onValueChange = { accepted = it }
        val editor = AppleTextFieldEditor(node)
        editor.sync()
        val replacement = prefix + "😁x"
        editor.edit(replacement, null) {}
        assertEquals(replacement, accepted)
        assertEquals(TextRange(prefix.length + 2), editor.selection)
    }
}
