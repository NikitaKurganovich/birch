package dev.babananick.birch.core

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import dev.babananick.birch.core.style.BirchPresetThemes
import dev.babananick.birch.core.style.DefaultStyleKeys
import dev.babananick.birch.core.style.DeviceTheme
import dev.babananick.birch.core.style.LocalBirchTheme
import dev.babananick.birch.core.style.SolidColor
import dev.babananick.birch.core.style.StyleSpec
import dev.babananick.birch.core.style.birchTheme
import dev.babananick.birch.core.ui.Color
import dev.babananick.birch.core.ui.Modifier
import dev.babananick.birch.core.ui.TextStyle
import dev.babananick.birch.core.ui.dp
import dev.babananick.birch.core.ui.width
import dev.babananick.birch.core.widgets.Button
import dev.babananick.birch.core.widgets.ImeAction
import dev.babananick.birch.core.widgets.InputTransformation
import dev.babananick.birch.core.widgets.KeyboardActions
import dev.babananick.birch.core.widgets.KeyboardOptions
import dev.babananick.birch.core.widgets.KeyboardType
import dev.babananick.birch.core.widgets.OutlinedTextField
import dev.babananick.birch.core.widgets.Text
import dev.babananick.birch.core.widgets.TextField
import dev.babananick.birch.core.widgets.TextFieldDefaults
import dev.babananick.birch.core.widgets.TextFieldFocusRequester
import dev.babananick.birch.core.widgets.TextFieldLabelPosition
import dev.babananick.birch.core.widgets.TextFieldState
import dev.babananick.birch.core.widgets.TextRange
import dev.babananick.birch.core.widgets.VisualTransformations
import dev.babananick.birch.core.widgets.requestTextFieldFocusOnTap
import kotlinx.coroutines.test.runTest
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertSame
import kotlin.test.assertTrue

class LayeredTextFieldTest {
    private val h = RecompositionBudgetHarness()

    @AfterTest fun tearDown() = h.dispose()

    @Test
    fun slotsToggleAroundOneEditorInBothVariantsAndFollowTheirKeys() = runTest {
        var slots by mutableStateOf(true)
        var value by mutableStateOf("")
        var variants by mutableStateOf(listOf(false, true))
        h.setContent {
            for (outlined in variants) {
                key(outlined) {
                    val label = slot(slots, "label")
                    val placeholder = slot(slots, "placeholder")
                    val leading = slot(slots, "leading")
                    val trailing = slot(slots, "trailing")
                    val prefix = slot(slots, "prefix")
                    val suffix = slot(slots, "suffix")
                    val supporting = slot(slots, "supporting")
                    if (outlined) {
                        OutlinedTextField(
                            value, {}, label = label, placeholder = placeholder, leadingIcon = leading,
                            trailingIcon = trailing, prefix = prefix, suffix = suffix, supportingText = supporting,
                        )
                    } else {
                        TextField(
                            value, {}, label = label, placeholder = placeholder, leadingIcon = leading,
                            trailingIcon = trailing, prefix = prefix, suffix = suffix, supportingText = supporting,
                        )
                    }
                }
            }
        }
        val wrappers = h.root.children.toList()
        val editors = wrappers.map { it.editor() }
        fun assertFields(hasSlots: Boolean = true, hasPlaceholder: Boolean = hasSlots) {
            val row = if (hasSlots) {
                listOf("leading", "prefix") + listOfNotNull("placeholder".takeIf { hasPlaceholder }) +
                    listOf("editor", "suffix", "trailing")
            } else {
                listOf("editor")
            }
            for ((index, wrapper) in wrappers.withIndex()) {
                val editor = editors[index]
                val order = when {
                    !hasSlots -> row
                    index == 0 -> listOf("label") + row + "supporting"
                    else -> row + listOf("label", "supporting")
                }
                assertSame(editor, wrapper.editor())
                assertEquals(order, wrapper.nodes().mapNotNull {
                    when (it) {
                        is BirchTextNode -> it.text
                        is BirchTextFieldNode -> "editor"
                        else -> null
                    }
                }.toList())
                assertNull(editor.placeholder)
            }
            val nodes = h.root.nodes().toList()
            assertEquals(nodes.size, nodes.toSet().size)
            assertEquals(nodes.size, h.backend.activeNativeHandles)
            for (node in nodes) {
                for (child in node.children) assertSame(node, child.parent)
            }
        }

        repeat(6) {
            assertFields()
            val placeholders = wrappers.map { it.text("placeholder") }
            value = "x".repeat(10_001)
            h.pumpFrames()
            assertFields(hasPlaceholder = false)
            placeholders.forEach { assertEquals(1, it.disposeCount) }

            slots = false
            value = ""
            h.pumpFrames()
            assertFields(hasSlots = false)

            slots = true
            h.pumpFrames()
        }
        h.backend.clearOps()
        variants = variants.reversed()
        h.pumpFrames()
        assertEquals(wrappers.reversed(), h.root.children)
        assertFields()
        assertTrue(h.backend.ops.any { it.startsWith("move:${h.root.tag}@") })
        assertTrue(h.backend.ops.none { it.startsWith("attach:") || it.startsWith("remove:") })

        variants = listOf(true)
        h.pumpFrames()
        assertSame(editors[1], h.root.children.single().editor())
        assertFalse(editors[0].listenersConnected)
        assertEquals(1, editors[0].disposeCount)
        val surviving = h.root.nodes().filterIsInstance<RecordingBirchNode>().toList()
        h.dispose()
        surviving.forEach { assertEquals(1, it.disposeCount) }
        assertEquals(0, h.backend.activeNativeHandles)
    }

    @Test
    fun controlledCallbacksStayFreshAndOnlyUnhandledEnabledTapsRequestFocus() = runTest {
        val requester = TextFieldFocusRequester()
        val keyboard = KeyboardOptions(keyboardType = KeyboardType.Email, imeAction = ImeAction.Done)
        val visual = VisualTransformations.Password()
        val reports = mutableListOf<String>()
        var version by mutableStateOf(0)
        var readOnly by mutableStateOf(false)
        var enabled by mutableStateOf(true)
        h.setContent {
            val captured = version
            TextField(
                value = "initial",
                onValueChange = { reports += "edit:$captured:$it" },
                modifier = Modifier.width(324.dp),
                enabled = enabled,
                readOnly = readOnly,
                label = { Text("label") },
                leadingIcon = { Button(onClick = { reports += "icon:$captured" }) { Text("action") } },
                supportingText = { Text("supporting") },
                inputTransformation = InputTransformation { append(captured.toString()) },
                visualTransformation = visual,
                keyboardOptions = keyboard,
                keyboardActions = KeyboardActions(onDone = { reports += "done:$captured" }),
                singleLine = true,
                maxLines = 9,
                contentDescription = "Email",
                focusRequester = requester,
                onFocusChanged = { reports += "focus:$captured:$it" },
            )
        }
        val wrapper = h.root.children.single()
        val field = wrapper.editor()
        val button = wrapper.nodes().filterIsInstance<RecordingButtonFake>().single()
        assertEquals(324.dp, wrapper.resolvedModifier.width)
        assertFalse(field.resolvedModifier.width == 324.dp)
        assertEquals(keyboard, field.keyboardOptions)
        assertSame(visual, field.visualTransformation)
        assertEquals("Email", field.contentDescription)
        assertTrue(field.singleLine)
        assertEquals(1, field.maxLines)

        repeat(2) {
            version++
            h.pumpFrames()
            assertSame(field, wrapper.editor())
        }
        assertEquals("abc2" to TextRange(4), field.simulateNativeEdit("a\nbc", TextRange(4)))
        assertEquals("initial", field.value)
        assertTrue(assertNotNull(field.onImeAction).invoke(ImeAction.Done))
        field.simulateNativeFocus(true)
        assertEquals(listOf("edit:2:abc2", "done:2", "focus:2:true"), reports)

        fun tap(target: BirchNode): Boolean =
            generateSequence(target) { it.parent }.any { node ->
                (node is RecordingButtonFake && node.simulateNativeClick()) ||
                    node.modifier.requestTextFieldFocusOnTap()
            }

        val start = field.requestFocusVersion
        assertTrue(tap(wrapper.text("action")))
        h.pumpFrames()
        assertEquals("icon:2", reports.last())
        assertEquals(start, field.requestFocusVersion)

        assertFalse(tap(wrapper.text("supporting")))
        h.pumpFrames()
        assertEquals(start, field.requestFocusVersion)

        assertTrue(tap(wrapper.text("label")))
        h.pumpFrames()
        assertEquals(start + 1, field.requestFocusVersion)
        requester.clearFocus()
        h.pumpFrames()
        assertEquals(1, field.clearFocusVersion)

        readOnly = true
        h.pumpFrames()
        assertTrue(field.readOnly)
        assertEquals(field.displayedText to field.displayedSelection, field.simulateNativeEdit("ignored", TextRange(1)))
        assertTrue(tap(wrapper.text("label")))
        h.pumpFrames()
        assertEquals(start + 2, field.requestFocusVersion)

        enabled = false
        h.pumpFrames()
        assertFalse(field.enabled)
        assertFalse(tap(wrapper.text("label")))
        assertFalse(assertNotNull(field.onImeAction).invoke(ImeAction.Done))
        h.pumpFrames()
        assertEquals(start + 2, field.requestFocusVersion)
        h.dispose()
        assertFalse(field.listenersConnected)
        assertFalse(button.listenersConnected)
        assertEquals(1, field.disposeCount)
        assertEquals(1, button.disposeCount)
    }

    @Test
    fun outlinedStateForwardsEditsSelectionAndFocusAcrossLabelPositions() = runTest {
        val state = TextFieldState("abcd", TextRange(3, 1))
        val surfaceColor = Color(0xFF123456u)
        val theme = birchTheme {
            token(BirchPresetThemes.Surface, surfaceColor)
            style(DefaultStyleKeys.Surface) {
                background(Color(0x80345678u))
            }
        }
        var position by mutableStateOf(TextFieldLabelPosition.Floating)
        h.setContent {
            CompositionLocalProvider(LocalBirchTheme provides theme) {
                OutlinedTextField(
                    state,
                    label = { Text("name") },
                    labelPosition = position,
                    inputTransformation = InputTransformation { append("!") },
                    minLines = 2,
                    maxLines = 5,
                )
            }
        }
        val wrapper = h.root.children.single()
        val field = wrapper.editor()
        assertEquals(TextRange(3, 1), field.selection)
        assertEquals(2, field.minLines)
        assertEquals(5, field.maxLines)
        val border = wrapper.nodes().single { it.style.borderWidth == 1.dp }
        assertTrue(wrapper.labelAncestors("name").any {
            it !== border && it.style.background == SolidColor(surfaceColor)
        })

        field.simulateNativeFocus(true)
        assertTrue(state.isFocused)
        assertEquals("new!" to TextRange(2, 0), field.simulateNativeEdit("new", TextRange(2, 0)))
        state.requestFocus()
        position = TextFieldLabelPosition.Above
        h.pumpFrames()
        assertSame(field, wrapper.editor())
        assertTrue(wrapper.labelAncestors("name").none {
            it.style.background != null && it.style.background != SolidColor(Color.Transparent)
        })
        assertEquals(1, field.requestFocusVersion)
        assertEquals("new!", field.value)
        assertEquals(TextRange(2, 0), field.selection)
        assertSame(border, wrapper.nodes().single { it.style.borderWidth == 2.dp })
        state.clearFocus()
        h.pumpFrames()
        assertEquals(1, field.clearFocusVersion)
        h.dispose()
        assertFalse(state.isFocused)
        assertEquals(1, field.disposeCount)
    }

    @Test
    fun paletteChangesPaintSlotsAndEditorAndInlineStyleOverridesTheme() = runTest {
        val themeText = Color(0xFF123456u)
        val themeBackground = Color(0xFF234567u)
        val inlineText = Color(0xFF345678u)
        val inlineBackground = Color(0xFF456789u)
        val palette = TextFieldDefaults.colors(DeviceTheme.Light).copy(
            focusedContainerColor = Color(0xFF567890u),
            focusedTextColor = Color(0xFF678901u),
        )
        val theme = birchTheme {
            style(DefaultStyleKeys.TextField) {
                foreground = themeText
                background(themeBackground)
                textStyle = TextStyle(fontSize = 18.dp, letterSpacing = 1.dp)
            }
        }
        var enabled by mutableStateOf(true)
        var error by mutableStateOf(false)
        var explicit by mutableStateOf(true)
        var inline by mutableStateOf(false)
        h.setContent {
            CompositionLocalProvider(LocalBirchTheme provides theme) {
                TextField(
                    value = "",
                    onValueChange = {},
                    label = { Text("label") },
                    placeholder = { Text("placeholder") },
                    supportingText = { Text("supporting") },
                    enabled = enabled,
                    isError = error,
                    colors = palette.takeIf { explicit },
                    style = if (inline) StyleSpec(
                        background = SolidColor(inlineBackground),
                        foreground = inlineText,
                        textStyle = TextStyle(letterSpacing = 2.dp),
                    ) else null,
                )
            }
        }
        val wrapper = h.root.children.single()
        val field = wrapper.editor()
        fun assertIndicator(color: Color, height: Int) {
            val bar = wrapper.nodes().single {
                it.style.background == SolidColor(color) && it.resolvedModifier.height == height.dp
            }
            assertEquals(0.dp, bar.style.borderWidth ?: 0.dp)
        }

        assertEquals(palette.unfocusedLabelColor, wrapper.text("label").style.foreground)
        assertIndicator(palette.unfocusedIndicatorColor, 1)
        field.simulateNativeFocus(true)
        h.pumpFrames()
        assertEquals(palette.focusedTextColor, field.textStyle.color)
        assertEquals(palette.focusedLabelColor, wrapper.text("label").style.foreground)
        assertEquals(palette.focusedPlaceholderColor, wrapper.text("placeholder").style.foreground)
        assertTrue(wrapper.nodes().any { it.style.background == SolidColor(palette.focusedContainerColor) })
        assertEquals(palette.cursorColor, field.cursorColor)
        assertEquals(palette.selectionBackgroundColor, field.selectionColor)
        assertIndicator(palette.focusedIndicatorColor, 2)

        error = true
        h.pumpFrames()
        assertTrue(field.isError)
        assertEquals(palette.errorCursorColor, field.cursorColor)
        assertEquals(palette.errorSupportingTextColor, wrapper.text("supporting").style.foreground)
        assertIndicator(palette.errorIndicatorColor, 2)

        enabled = false
        h.pumpFrames()
        assertEquals(palette.disabledTextColor, field.textStyle.color)
        assertEquals(palette.disabledLabelColor, wrapper.text("label").style.foreground)
        assertEquals(palette.disabledSupportingTextColor, wrapper.text("supporting").style.foreground)
        assertIndicator(palette.disabledIndicatorColor, 1)

        enabled = true
        error = false
        explicit = false
        h.pumpFrames()
        assertEquals(themeText, field.textStyle.color)
        assertEquals(18.dp, field.textStyle.fontSize)
        assertEquals(1.dp, field.textStyle.letterSpacing)
        assertTrue(wrapper.nodes().any { it.style.background == SolidColor(themeBackground) })

        inline = true
        h.pumpFrames()
        assertSame(field, wrapper.editor())
        assertEquals(inlineText, field.textStyle.color)
        assertEquals(18.dp, field.textStyle.fontSize)
        assertEquals(2.dp, field.textStyle.letterSpacing)
        assertTrue(wrapper.nodes().any { it.style.background == SolidColor(inlineBackground) })
    }

    private fun slot(shown: Boolean, text: String): BirchContent? =
        if (shown) ({ Text(text) }) else null

    private fun BirchNode.nodes(): Sequence<BirchNode> = sequence {
        yield(this@nodes)
        for (child in children) yieldAll(child.nodes())
    }

    private fun BirchNode.editor(): RecordingTextFieldFake =
        nodes().filterIsInstance<RecordingTextFieldFake>().single()

    private fun BirchNode.text(value: String): RecordingTextFake =
        nodes().filterIsInstance<RecordingTextFake>().single { it.text == value }

    private fun BirchNode.labelAncestors(value: String): Sequence<BirchNode> =
        generateSequence(text(value).parent) { it.parent }.takeWhile { it !== this }
}
