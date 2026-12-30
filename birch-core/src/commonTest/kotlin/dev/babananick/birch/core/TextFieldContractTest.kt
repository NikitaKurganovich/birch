package dev.babananick.birch.core

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.ReusableContentHost
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import dev.babananick.birch.core.style.DefaultStyleKeys
import dev.babananick.birch.core.style.LocalBirchTheme
import dev.babananick.birch.core.style.StyleSpec
import dev.babananick.birch.core.style.birchTheme
import dev.babananick.birch.core.ui.Color
import dev.babananick.birch.core.ui.TextStyle
import dev.babananick.birch.core.ui.dp
import dev.babananick.birch.core.widgets.BasicTextField
import dev.babananick.birch.core.widgets.Column
import dev.babananick.birch.core.widgets.ImeAction
import dev.babananick.birch.core.widgets.InputTransformation
import dev.babananick.birch.core.widgets.KeyboardActions
import dev.babananick.birch.core.widgets.Text
import dev.babananick.birch.core.widgets.TextFieldFocusRequester
import dev.babananick.birch.core.widgets.TextFieldState
import dev.babananick.birch.core.widgets.TextRange
import kotlinx.coroutines.test.runTest
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertSame
import kotlin.test.assertTrue

class TextFieldContractTest {
    private val h = RecompositionBudgetHarness()

    @AfterTest fun tearDown() = h.dispose()

    @Test
    fun stateSyncsTextSelectionAndFocusWhileUserEditsAreTransformedOnce() = runTest {
        val state = TextFieldState("abcd", TextRange(1, 3))
        var transforms = 0
        val transform = InputTransformation {
            assertEquals("abcd", originalText)
            transforms++
            append("!")
        }
        h.setContent {
            BasicTextField(state, singleLine = true, maxLines = 10, inputTransformation = transform)
        }
        val field = h.root.children.single() as RecordingTextFieldFake
        assertEquals("abcd", field.value)
        assertEquals(TextRange(1, 3), field.selection)
        assertEquals(1, field.maxLines)
        assertEquals(0, field.updateCount)

        field.simulateNativeFocus(true)
        state.requestFocus()
        state.clearFocus()
        assertTrue(state.isFocused)
        assertEquals("aXd!" to TextRange(2), field.simulateNativeEdit("aX\r\nd", TextRange(4)))
        assertEquals("aXd!", state.text)
        assertEquals(TextRange(2), state.selection)
        assertEquals(1, transforms)
        h.pumpFrames()
        assertEquals(1, field.updateCount)
        assertEquals(1, field.requestFocusVersion)
        assertEquals(1, field.clearFocusVersion)
        assertEquals(state.text, field.value)
        assertEquals(state.selection, field.selection)

        val programmaticText = "\n" + "a".repeat(50_000)
        state.edit {
            replace(0, length, programmaticText)
            selectAll()
        }
        h.pumpFrames(maxFrames = 16)
        assertEquals(programmaticText, field.value)
        assertEquals(TextRange(0, programmaticText.length), field.selection)
        assertNotNull(field.onSelectionChange).invoke(TextRange(Int.MAX_VALUE, -1))
        assertEquals(TextRange(programmaticText.length, 0), state.selection)
        assertEquals(1, transforms)

        h.dispose()
        assertFalse(state.isFocused)
        assertFalse(field.listenersConnected)
        assertEquals(1, field.disposeCount)
        assertEquals(0, h.backend.activeNativeHandles)
    }

    @Test
    fun rejectedUserEditRestoresOriginalTextAndPreviousNativeSelection() = runTest {
        val previousSelection = TextRange(4, 2)
        val state = TextFieldState("already\nset", previousSelection)
        h.setContent {
            BasicTextField(state, singleLine = true, inputTransformation = InputTransformation { revertAllChanges() })
        }
        val field = h.root.children.single() as RecordingTextFieldFake
        assertEquals(
            "already\nset" to previousSelection,
            field.simulateNativeEdit("candidate", TextRange(9)),
        )
        assertEquals("already\nset", state.text)
        assertEquals(previousSelection, state.selection)
    }

    @Test
    fun controlledEditsAndImeDispatchUseLatestClosuresOnSameNode() = runTest {
        var version by mutableStateOf(0)
        var enabled by mutableStateOf(true)
        var readOnly by mutableStateOf(false)
        val reports = mutableListOf<String>()
        var transforms = 0
        lateinit var field: RecordingTextFieldFake
        h.setContent {
            val captured = version
            BasicTextField(
                value = "a",
                onValueChange = {
                    assertEquals(it, field.displayedText)
                    assertEquals(TextRange(6, 1), field.displayedSelection)
                    reports += "edit:$captured:$it"
                },
                onFocusChanged = { reports += "focus:$captured:$it" },
                keyboardActions = KeyboardActions(
                    onDone = { reports += "done:$captured" },
                    onSubmit = { reports += "submit:$captured" },
                ),
                inputTransformation = InputTransformation {
                    transforms++
                    append(captured.toString())
                },
                enabled = enabled,
                readOnly = readOnly,
            )
        }
        field = h.root.children.single() as RecordingTextFieldFake
        repeat(2) {
            version++
            h.pumpFrames()
            assertSame(field, h.root.children.single())
        }
        assertEquals("hello2" to TextRange(6, 1), field.simulateNativeEdit("hello", TextRange(5, 1)))
        assertEquals(1, transforms)
        field.simulateNativeFocus(true)
        assertTrue(assertNotNull(field.onImeAction).invoke(ImeAction.Done))
        assertTrue(assertNotNull(field.onImeAction).invoke(ImeAction.Default))
        assertFalse(assertNotNull(field.onImeAction).invoke(ImeAction.None))
        assertEquals(listOf("edit:2:hello2", "focus:2:true", "done:2", "submit:2"), reports)
        assertEquals("a", field.value)

        readOnly = true
        h.pumpFrames()
        assertEquals("a" to TextRange(1), field.simulateNativeEdit("b", TextRange(1)))
        readOnly = false
        enabled = false
        h.pumpFrames()
        field.onValueChange("another")
        assertFalse(assertNotNull(field.onImeAction).invoke(ImeAction.Done))
        assertEquals(4, reports.size)
        assertEquals(1, transforms)

        h.dispose()
        assertEquals("focus:2:false", reports.last())
        assertNull(field.simulateNativeEdit("detached", TextRange(1)))
    }

    @Test
    fun replacingFocusRequesterPreservesFocusUntilNativeBlurOrUnmount() = runTest {
        var handle by mutableStateOf(TextFieldFocusRequester())
        val reports = mutableListOf<Boolean>()
        h.setContent {
            BasicTextField("", {}, focusRequester = handle, onFocusChanged = { reports += it })
        }
        val field = h.root.children.single() as RecordingTextFieldFake
        field.simulateNativeFocus(true)

        handle = TextFieldFocusRequester()
        h.pumpFrames()
        assertSame(field, h.root.children.single())
        field.simulateNativeFocus(true)
        assertEquals(listOf(true), reports)

        field.simulateNativeFocus(false)
        field.simulateNativeFocus(true)
        h.dispose()
        assertEquals(listOf(true, false, true, false), reports)
    }

    @Test
    fun replacingStateTransfersFocusOnTheSamePeer() = runTest {
        val first = TextFieldState("first")
        val second = TextFieldState("second")
        var state by mutableStateOf(first)
        h.setContent { BasicTextField(state) }
        val field = h.root.children.single() as RecordingTextFieldFake
        field.simulateNativeFocus(true)
        assertTrue(first.isFocused)

        state = second
        h.pumpFrames()
        assertSame(field, h.root.children.single())
        assertFalse(first.isFocused)
        assertTrue(second.isFocused)

        field.simulateNativeFocus(false)
        assertFalse(second.isFocused)
        field.simulateNativeFocus(true)
        assertTrue(second.isFocused)

        h.dispose()
        assertFalse(second.isFocused)
        assertFalse(field.listenersConnected)
        assertEquals(1, field.disposeCount)
    }

    @Test
    fun decorationOwnsStructureAndFieldForegroundFollowsPrecedence() = runTest {
        val themeColor = Color(0xFF123456u)
        val inheritedColor = Color(0xFF234567u)
        val explicitColor = Color(0xFF345678u)
        val inlineColor = Color(0xFF456789u)
        val theme = birchTheme {
            style(DefaultStyleKeys.BasicTextField) {
                foreground = themeColor
                textStyle = TextStyle(fontSize = 18.dp)
            }
        }
        var useTheme by mutableStateOf(true)
        var inline by mutableStateOf<Color?>(inlineColor)
        var explicit by mutableStateOf<Color?>(explicitColor)
        h.setContent {
            CompositionLocalProvider(LocalBirchTheme provides if (useTheme) theme else birchTheme {}) {
                BasicTextField(
                    value = "editor",
                    onValueChange = {},
                    textStyle = TextStyle(color = explicit),
                    style = StyleSpec(foreground = inline),
                    decorationBox = { inner ->
                        Column(style = StyleSpec(foreground = inheritedColor)) {
                            Text("label")
                            inner()
                        }
                    },
                )
            }
        }
        val wrapper = h.root.children.single() as RecordingColumnFake
        val field = wrapper.childAt(1) as RecordingTextFieldFake
        assertEquals("label", (wrapper.childAt(0) as BirchTextNode).text)
        assertEquals(inlineColor, field.style.foreground)
        assertEquals(inlineColor, field.textStyle.color)
        assertEquals(18.dp, field.textStyle.fontSize)
        inline = null
        h.pumpFrames()
        assertEquals(explicitColor, field.textStyle.color)
        explicit = null
        h.pumpFrames()
        assertEquals(themeColor, field.textStyle.color)
        useTheme = false
        h.pumpFrames()
        assertEquals(inheritedColor, field.textStyle.color)
        assertSame(field, wrapper.childAt(1))
        h.dispose()
        assertTrue(h.backend.disposalOrder.indexOf(field.tag) < h.backend.disposalOrder.indexOf(wrapper.tag))
    }

    @Test
    fun keyedFieldsReorderWithNoTeardownAndConditionalFieldsDisposeExactlyOnce() = runTest {
        var values by mutableStateOf(listOf("A", "B", "C", "D"))
        var alternate by mutableStateOf(false)
        h.setContent {
            Column {
                for (value in values) key(value) {
                    BasicTextField(value, {})
                }
                if (alternate) BasicTextField("alternate", {}) else Text("label")
            }
        }
        val column = h.root.children.single() as RecordingColumnFake
        val fields = column.children.filterIsInstance<RecordingTextFieldFake>().associateBy { it.value }
        h.backend.clearOps()
        values = listOf("D", "B", "A", "C")
        h.pumpFrames()
        assertEquals(values.map { fields.getValue(it) }, column.children.take(4))
        assertTrue(h.backend.ops.any { it.startsWith("move:${column.tag}") })
        assertTrue(h.backend.ops.all { it.startsWith("move:${column.tag}") })
        values = listOf("B", "E", "A")
        h.pumpFrames()
        assertEquals(values, column.children.filterIsInstance<RecordingTextFieldFake>().map { it.value })
        assertEquals(1, fields.getValue("D").disposeCount)
        assertEquals(1, fields.getValue("C").disposeCount)
        assertSame(fields.getValue("B"), column.childAt(0))
        assertSame(fields.getValue("A"), column.childAt(2))
        repeat(5) {
            alternate = true
            h.pumpFrames()
            val field = column.childAt(3) as RecordingTextFieldFake
            assertEquals(4, column.childCount)
            alternate = false
            h.pumpFrames()
            assertEquals(4, column.childCount)
            assertEquals(1, field.disposeCount)
            assertFalse(field.listenersConnected)
            field.dispose()
            assertEquals(1, field.disposeCount)
        }
        h.dispose()
        assertEquals(0, h.backend.activeNativeHandles)
    }

    @Test
    fun reusableFieldDisconnectsAndLosesFocusUntilReused() = runTest {
        val state = TextFieldState()
        var active by mutableStateOf(true)
        h.setContent {
            ReusableContentHost(active) { BasicTextField(state) }
        }
        val field = h.root.children.single() as RecordingTextFieldFake
        field.simulateNativeFocus(true)
        assertTrue(state.isFocused)
        active = false
        h.pumpFrames()
        assertFalse(state.isFocused)
        assertFalse(field.listenersConnected)
        assertEquals(0, field.disposeCount)
        assertNull(field.simulateNativeEdit("inactive", TextRange(2)))

        active = true
        h.pumpFrames()
        assertSame(field, h.root.children.single())
        assertTrue(field.listenersConnected)
        field.simulateNativeFocus(true)
        assertTrue(state.isFocused)
        h.dispose()
        assertFalse(state.isFocused)
        assertEquals(1, field.disposeCount)
    }

    @Test
    fun invalidLineBoundsFailBeforeNodeCreation() = runTest {
        assertFailsWith<IllegalArgumentException> {
            h.setContent { BasicTextField("", {}, minLines = 4, maxLines = 2) }
        }
        assertEquals(0, h.root.childCount)
    }

    @Test
    fun singleLineRejectsMinimumAboveOne() = runTest {
        assertFailsWith<IllegalArgumentException> {
            h.setContent { BasicTextField("", {}, singleLine = true, minLines = 2, maxLines = 3) }
        }
        assertEquals(0, h.root.childCount)
    }
}
