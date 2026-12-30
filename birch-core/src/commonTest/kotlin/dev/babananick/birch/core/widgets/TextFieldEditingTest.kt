package dev.babananick.birch.core.widgets

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class TextFieldEditingTest {
    @Test
    fun bufferEditsClampAndMoveDirectedSelections() {
        val buffer = TextFieldBuffer("abcde", TextRange(8, 2))
        assertEquals(TextRange(5, 2), buffer.selection)

        buffer.replace(1, 3, "XYZ")
        assertEquals("aXYZde", buffer.asCharSequence().toString())
        assertEquals(TextRange(6, 4), buffer.selection)
        assertEquals(2, buffer.selection.length)
        assertTrue(buffer.selection.reversed)

        buffer.append("!")
        assertEquals(TextRange(7, 4), buffer.selection)
        buffer.selection = TextRange(-1, 20)
        assertEquals(TextRange(0, 7), buffer.selection)
        buffer.revertAllChanges()
        assertEquals("abcde", buffer.asCharSequence().toString())
        assertEquals(TextRange(5, 2), buffer.selection)
        assertFailsWith<IllegalArgumentException> { buffer.delete(4, 3) }
    }

    @Test
    fun stateCommitsEditsAndRollsBackWhenBlockThrows() {
        val state = TextFieldState("abc", TextRange(4, -1))
        assertEquals(TextRange(3, 0), state.selection)
        state.edit {
            append("de")
            placeCursorAtEnd()
        }
        assertEquals("abcde", state.text)
        assertEquals(TextRange(5), state.selection)

        assertFailsWith<IllegalStateException> {
            state.edit {
                delete(0, length)
                error("Edit aborted")
            }
        }
        assertEquals("abcde", state.text)
        assertEquals(TextRange(5), state.selection)

        state.selectAll()
        assertEquals(TextRange(0, 5), state.selection)
        state.clearText()
        assertEquals("", state.text)
        assertEquals(TextRange.Zero, state.selection)
    }

    @Test
    fun focusRequestsVersionEachInvocation() {
        val state = TextFieldState()
        state.requestFocus()
        state.requestFocus()
        state.clearFocus()
        assertEquals(2, state.focusRequester.requestFocusVersion)
        assertEquals(1, state.focusRequester.clearFocusVersion)
        assertFalse(state.isFocused)
    }
}
