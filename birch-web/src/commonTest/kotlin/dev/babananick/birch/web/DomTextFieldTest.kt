package dev.babananick.birch.web

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import dev.babananick.birch.core.BirchContent
import dev.babananick.birch.core.BirchNode
import dev.babananick.birch.core.BirchTextFieldNode
import dev.babananick.birch.core.ui.Modifier
import dev.babananick.birch.core.ui.TextStyle
import dev.babananick.birch.core.ui.dp
import dev.babananick.birch.core.ui.height
import dev.babananick.birch.core.widgets.BasicTextField
import dev.babananick.birch.core.widgets.Button
import dev.babananick.birch.core.widgets.Column
import dev.babananick.birch.core.widgets.ImeAction
import dev.babananick.birch.core.widgets.InputTransformation
import dev.babananick.birch.core.widgets.InputTransformations
import dev.babananick.birch.core.widgets.KeyboardActions
import dev.babananick.birch.core.widgets.KeyboardCapitalization
import dev.babananick.birch.core.widgets.KeyboardOptions
import dev.babananick.birch.core.widgets.KeyboardType
import dev.babananick.birch.core.widgets.OutlinedTextField
import dev.babananick.birch.core.widgets.Text
import dev.babananick.birch.core.widgets.TextContentType
import dev.babananick.birch.core.widgets.TextField
import dev.babananick.birch.core.widgets.TextFieldFocusRequester
import dev.babananick.birch.core.widgets.TextFieldState
import dev.babananick.birch.core.widgets.TextRange
import dev.babananick.birch.core.widgets.VisualTransformations
import dev.babananick.birch.core.widgets.then
import dev.babananick.birch.test.StandaloneRendererHarness
import kotlinx.browser.document
import org.w3c.dom.HTMLElement
import org.w3c.dom.HTMLInputElement
import org.w3c.dom.HTMLTextAreaElement
import org.w3c.dom.events.CompositionEvent
import org.w3c.dom.events.Event
import org.w3c.dom.events.InputEvent
import org.w3c.dom.events.InputEventInit
import org.w3c.dom.events.KeyboardEvent
import org.w3c.dom.events.KeyboardEventInit
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotSame
import kotlin.test.assertNull
import kotlin.test.assertSame
import kotlin.test.assertTrue

class DomTextFieldTest {
    @Test
    fun multilineFieldGrowsToMaxLinesAndShrinksBackToMinLines() = withDom { _, harness ->
        val styleProbe = (document.createElement("textarea") as HTMLTextAreaElement).style
        styleProbe.setProperty("field-sizing", "content")
        styleProbe.setProperty("min-height", "1lh")
        if (styleProbe.getPropertyValue("field-sizing") != "content" ||
            styleProbe.getPropertyValue("min-height") != "1lh"
        ) return@withDom

        var value by mutableStateOf("")
        var fixedHeight by mutableStateOf(false)
        harness.setContent {
            BasicTextField(
                value = value,
                onValueChange = { value = it },
                modifier = if (fixedHeight) Modifier.height(25.dp) else Modifier,
                textStyle = TextStyle(lineHeight = 20.dp),
                minLines = 2,
                maxLines = 3,
            )
        }
        val field = harness.root.editor().nativeElement() as HTMLTextAreaElement
        assertEquals(2, field.rows)
        assertEquals(40, field.clientHeight)

        field.editTo("one\ntwo\nthree\nfour")
        harness.pump(maxFrames = 16)
        assertEquals(60, field.clientHeight)
        assertTrue(field.scrollHeight > field.clientHeight)

        fixedHeight = true
        harness.pump(maxFrames = 16)
        assertEquals(25, field.clientHeight)

        fixedHeight = false
        value = ""
        harness.pump(maxFrames = 16)
        assertEquals(40, field.clientHeight)
    }

    @Test
    fun singleLineSwapsTheEditorInPlaceAndRetiresOldListeners() = withDom { host, harness ->
        var singleLine by mutableStateOf(true)
        var value by mutableStateOf("seed")
        val edits = mutableListOf<String>()
        harness.setContent {
            Column {
                Text("before")
                BasicTextField(
                    value,
                    { edits += it; value = it },
                    singleLine = singleLine,
                    minLines = if (singleLine) 1 else 3,
                )
                Text("after")
            }
        }
        val field = harness.root.editor()
        val parent = (checkNotNull(field.parent) as DomWidgetNode).el
        val before = parent.firstElementChild
        val after = parent.lastElementChild
        repeat(12) { index ->
            val old = field.nativeElement()
            singleLine = !singleLine
            harness.pump(maxFrames = 16)
            val current = field.nativeElement()
            assertSame(field, harness.root.editor())
            assertNotSame(old, current)
            assertNull(old.parentNode)
            assertEquals(listOf(before, current, after), childElements(parent))
            assertSame(current, host.querySelector("input, textarea"))
            if (singleLine) {
                assertTrue(current is HTMLInputElement)
            } else {
                assertEquals(3, (current as HTMLTextAreaElement).rows)
            }
            assertEquals(value, current.editorValue())
            old.editTo("stale")
            assertEquals(index, edits.size)
            current.editTo("edit-$index")
            assertEquals(index + 1, edits.size)
            assertEquals("edit-$index", value)
            harness.pump(maxFrames = 16)
            assertSame(current, field.nativeElement())
        }
    }

    @Test
    fun controlledEchoPreservesSelectionAndCompositionCommitsOnce() = withDom { _, harness ->
        var value by mutableStateOf("ab")
        val edits = mutableListOf<String>()
        val actions = mutableListOf<ImeAction>()
        harness.setContent {
            BasicTextField(
                value, { edits += it; value = it },
                singleLine = true,
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                keyboardActions = KeyboardActions(onDone = { actions += ImeAction.Done }),
            )
        }
        val input = harness.root.editor().nativeElement() as HTMLInputElement
        input.value = "axb"
        input.setSelectionRange(1, 2, "backward")
        input.dispatchInput()
        harness.pump(maxFrames = 16)
        assertEquals(listOf("axb"), edits)
        assertEquals(1, input.selectionStart)
        assertEquals(2, input.selectionEnd)
        assertEquals("backward", input.selectionDirection)

        input.dispatchEvent(CompositionEvent("compositionstart"))
        input.value = "axにb"
        input.setSelectionRange(3, 3)
        input.dispatchInput(composing = true)
        input.pressEnter(composing = true)
        value = "external during preedit"
        harness.pump(maxFrames = 16)
        assertEquals("axにb", input.value)
        assertEquals(3, input.selectionStart)
        assertEquals(listOf("axb"), edits)
        assertTrue(actions.isEmpty())

        input.value = "ax日本b"
        input.setSelectionRange(4, 4)
        input.dispatchEvent(CompositionEvent("compositionend"))
        input.dispatchInput()
        harness.pump(maxFrames = 16)
        assertEquals(listOf("axb", "ax日本b"), edits)
        assertEquals("ax日本b", input.value)
        assertEquals(4, input.selectionStart)
    }

    @Test
    fun inputOnlyCompositionCommitsOnceAndContinuesEditing() = withDom { _, harness ->
        var value by mutableStateOf("ab")
        val edits = mutableListOf<String>()
        harness.setContent {
            BasicTextField(value, { edits += it; value = it }, singleLine = true)
        }
        val input = harness.root.editor().nativeElement() as HTMLInputElement

        input.value = "aにb"
        input.setSelectionRange(2, 2)
        input.dispatchInput(composing = true)
        harness.pump(maxFrames = 16)
        assertTrue(edits.isEmpty())
        assertEquals("aにb", input.value)

        input.value = "a日本b"
        input.setSelectionRange(3, 3)
        input.dispatchInput()
        assertEquals(listOf("a日本b"), edits)
        input.dispatchInput()
        harness.pump(maxFrames = 16)
        assertEquals(listOf("a日本b"), edits)
        assertEquals(3, input.selectionStart)

        input.editTo("a日本語b")
        harness.pump(maxFrames = 16)
        assertEquals(listOf("a日本b", "a日本語b"), edits)
        assertEquals("a日本語b", input.value)
    }

    @Test
    fun textOnlyEditsDoNotReportAnUnchangedSelection() = withDom { _, harness ->
        var value by mutableStateOf("ab")
        val edits = mutableListOf<String>()
        val selections = mutableListOf<TextRange>()
        harness.setContent {
            BasicTextField(value, { edits += it; value = it }, singleLine = true)
        }
        val node = harness.root.editor()
        node.onSelectionChange = { selections += it }
        val input = node.nativeElement() as HTMLInputElement

        input.setSelectionRange(1, 1)
        input.dispatchEvent(Event("select"))
        assertEquals(listOf(TextRange(1)), selections)

        input.value = "xb"
        input.setSelectionRange(1, 1)
        input.dispatchInput()
        assertEquals(listOf("xb"), edits)
        assertEquals(listOf(TextRange(1)), selections)

        input.setSelectionRange(2, 2)
        input.dispatchEvent(Event("select"))
        assertEquals(listOf(TextRange(1), TextRange(2)), selections)
    }

    @Test
    fun filteredEditRestoresCanonicalCaretBeforeSuffix() = withDom { _, harness ->
        val state = TextFieldState("12", TextRange(2))
        harness.setContent {
            BasicTextField(
                state, singleLine = true,
                inputTransformation = InputTransformations.digitsOnly(),
                visualTransformation = VisualTransformations.Suffix(" kg"),
            )
        }
        val input = harness.root.editor().nativeElement() as HTMLInputElement
        assertEquals("12 kg", input.value)
        assertEquals(2, input.selectionStart)

        input.value = "12x kg"
        input.setSelectionRange(3, 3)
        input.dispatchInput()

        assertEquals("12", state.text)
        assertEquals(TextRange(2), state.selection)
        assertEquals("12 kg", input.value)
        assertEquals(2, input.selectionStart)
        assertEquals(2, input.selectionEnd)
    }

    @Test
    fun controlledValueRevertsIgnoredEditsAndCoalescesRapidEdits() = withDom { _, harness ->
        var value by mutableStateOf("seed")
        val edits = mutableListOf<String>()
        harness.setContent {
            BasicTextField(value, { proposal ->
                edits += proposal
                if (proposal != "ignored") value = proposal
            }, singleLine = true)
        }
        val node = harness.root.editor()
        val input = node.nativeElement() as HTMLInputElement

        input.editTo("ignored")
        assertEquals(listOf("ignored"), edits)
        harness.pump(maxFrames = 16)
        assertEquals("seed", input.value)
        assertEquals(listOf("ignored"), edits)

        input.editTo("first")
        input.editTo("seed")
        input.editTo("ignored")
        harness.pump(maxFrames = 16)
        assertEquals("seed", input.value)
        assertEquals(listOf("ignored", "first", "seed", "ignored"), edits)
        assertSame(node, harness.root.editor())
        assertSame(input, node.nativeElement())

        value = "programmatic"
        harness.pump(maxFrames = 16)
        assertEquals("programmatic", input.value)
        assertEquals(listOf("ignored", "first", "seed", "ignored"), edits)
    }

    @Test
    fun stateSyncsDirectedSelectionAndMapsFilteredMaskEditsToRawText() = withDom { _, harness ->
        val state = TextFieldState("1234", TextRange(3, 1))
        var masked by mutableStateOf(true)
        harness.setContent {
            BasicTextField(
                state, singleLine = true,
                inputTransformation = InputTransformations.digitsOnly() then InputTransformations.maxLength(5),
                visualTransformation = if (masked) VisualTransformations.Mask("##-###") else VisualTransformations.None,
            )
        }
        val input = harness.root.editor().nativeElement() as HTMLInputElement
        assertEquals("12-34", input.value)
        assertEquals(1, input.selectionStart)
        assertEquals(4, input.selectionEnd)
        assertEquals("backward", input.selectionDirection)

        input.setSelectionRange(1, 3, "backward")
        input.dispatchEvent(Event("select"))
        assertEquals(TextRange(2, 1), state.selection)

        input.value = "12-34x56"
        input.setSelectionRange(input.value.length, input.value.length)
        input.dispatchInput()
        assertEquals("12345", state.text)
        assertEquals("12-345", input.value)
        assertEquals(TextRange(5), state.selection)
        assertEquals(6, input.selectionStart)
        harness.pump(maxFrames = 16)
        assertEquals(6, input.selectionStart)

        val largeText = "a😀".repeat(17_000)
        masked = false
        state.edit {
            replace(0, length, largeText)
            selection = TextRange(length, 0)
        }
        harness.pump(maxFrames = 16)
        assertEquals(largeText, input.value)
        assertEquals(0, input.selectionStart)
        assertEquals(largeText.length, input.selectionEnd)
        assertEquals("backward", input.selectionDirection)
        state.clearText()
        harness.pump(maxFrames = 16)
        assertEquals("", input.value)
        assertEquals(0, input.selectionStart)
    }

    @Test
    fun mapsPasswordKeyboardAndAccessibilityToNativeProperties() = withDom { _, harness ->
        var secure by mutableStateOf(true)
        var enabled by mutableStateOf(false)
        harness.setContent {
            BasicTextField(
                value = "1234", onValueChange = {},
                singleLine = true, enabled = enabled, readOnly = secure, isError = secure,
                placeholder = if (secure) "Account code" else null,
                contentDescription = if (secure) "Security code" else null,
                visualTransformation = if (secure) VisualTransformations.Password() else VisualTransformations.None,
                keyboardOptions = KeyboardOptions(
                    keyboardType = if (secure) KeyboardType.Text else KeyboardType.Number,
                    imeAction = ImeAction.Done,
                    capitalization = KeyboardCapitalization.Words,
                    contentType = TextContentType.Password.takeIf { secure },
                    autoCorrect = false,
                    spellCheck = false,
                ),
            )
        }
        val input = harness.root.editor().nativeElement() as HTMLInputElement
        assertEquals("password", input.type)
        assertEquals("1234", input.value)
        assertEquals("current-password", input.getAttribute("autocomplete"))
        assertEquals("words", input.getAttribute("autocapitalize"))
        assertEquals("done", input.getAttribute("enterkeyhint"))
        assertEquals("false", input.getAttribute("spellcheck"))
        assertEquals("Account code", input.placeholder)
        assertEquals("Security code", input.getAttribute("aria-label"))
        assertEquals("true", input.getAttribute("aria-invalid"))
        assertTrue(input.disabled)
        assertTrue(input.readOnly)

        secure = false
        enabled = true
        harness.pump(maxFrames = 16)
        assertEquals("text", input.type)
        assertEquals("numeric", input.getAttribute("inputmode"))
        assertTrue(input.getAttribute("autocomplete") != "current-password")
        assertTrue(input.getAttribute("aria-invalid") != "true")
        assertNull(input.getAttribute("aria-label"))
        assertEquals("", input.placeholder)
        assertFalse(input.disabled)
        assertFalse(input.readOnly)
    }

    @Test
    fun handlersStayFreshThroughRecompositionDeactivationReuseAndDisposal() = withDom { host, harness ->
        val requester = TextFieldFocusRequester()
        val reports = mutableListOf<String>()
        var value by mutableStateOf("initial")
        var version by mutableStateOf(0)
        var enabled by mutableStateOf(true)
        harness.setContent {
            val captured = version
            BasicTextField(
                value, { reports += "edit:$captured:$it"; value = it },
                enabled = enabled, singleLine = true, focusRequester = requester,
                inputTransformation = InputTransformation { append(captured.toString()) },
                onFocusChanged = { reports += "focus:$captured:$it" },
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                keyboardActions = KeyboardActions(onDone = { reports += "done:$captured" }),
            )
        }
        val field = harness.root.editor()
        val input = field.nativeElement() as HTMLInputElement
        repeat(2) {
            version++
            harness.pump(maxFrames = 16)
            assertSame(input, field.nativeElement())
        }
        requester.requestFocus()
        harness.pump(maxFrames = 16)
        assertSame(input, document.activeElement)
        assertFalse(input.pressEnter(), "A handled Enter prevents the browser default")
        input.editTo("next")
        assertEquals("next2", input.value)
        requester.clearFocus()
        harness.pump(maxFrames = 16)
        assertEquals(listOf("focus:2:true", "done:2", "edit:2:next2", "focus:2:false"), reports)

        enabled = false
        harness.pump(maxFrames = 16)
        requester.requestFocus()
        harness.pump(maxFrames = 16)
        assertNotSame(input, document.activeElement)
        input.pressEnter()
        input.editTo("disabled")
        assertEquals(4, reports.size)
        enabled = true
        harness.pump(maxFrames = 16)

        input.focus()
        assertSame(input, document.activeElement)
        field.onDeactivate()
        assertNotSame(input, document.activeElement)
        assertEquals("focus:2:false", reports.last())
        val reportCount = reports.size
        input.probeListeners()
        assertEquals(reportCount, reports.size)
        field.onReuse()
        assertSame(input, field.nativeElement())
        assertEquals("next2", input.value)
        input.editTo("reused")
        assertEquals(reportCount + 1, reports.size)
        assertEquals("edit:2:reused2", reports.last())

        harness.dispose()
        harness.dispose()
        assertFalse(host.contains(input))
        input.probeListeners()
        assertEquals(reportCount + 1, reports.size)
    }

    @Test
    fun decoratedFieldTapsFocusUnlessAnInteractiveChildHandlesTheClick() {
        for (outlined in listOf(false, true)) {
            withDom { host, harness ->
                val state = TextFieldState()
                var enabled by mutableStateOf(true)
                var clicks = 0
                harness.setContent {
                    val label: BirchContent = { Text("Account") }
                    val action: BirchContent = {
                        Button(onClick = { clicks++ }) { Text("Help") }
                    }
                    if (outlined) {
                        OutlinedTextField(state, label = label, trailingIcon = action, enabled = enabled)
                    } else {
                        TextField(state, label = label, trailingIcon = action, enabled = enabled)
                    }
                }
                val field = harness.root.editor()
                val editor = field.nativeElement()
                val label = (harness.root.descendants().filterIsInstance<DomTextNode>()
                    .single { it.text == "Account" }).el
                val buttonContent = checkNotNull(host.querySelector("button")?.firstElementChild) as HTMLElement

                buttonContent.click()
                harness.pump(maxFrames = 16)
                assertEquals(1, clicks)
                assertFalse(state.isFocused)
                assertNotSame(editor, document.activeElement)

                label.click()
                harness.pump(maxFrames = 16)
                assertTrue(state.isFocused)
                assertSame(editor, document.activeElement)
                assertSame(editor, harness.root.editor().nativeElement())

                state.clearFocus()
                enabled = false
                harness.pump(maxFrames = 16)
                label.click()
                harness.pump(maxFrames = 16)
                assertFalse(state.isFocused)
                assertNotSame(editor, document.activeElement)
            }
        }
    }
}

private fun withDom(block: (HTMLElement, StandaloneRendererHarness) -> Unit) {
    ensureBirchWebBaseStyles(injectGlobalBodyStyles = false)
    val mountHost = (document.createElement("div") as HTMLElement).also { document.body?.appendChild(it) }
    val harness = StandaloneRendererHarness(
        factory = DomWidgetFactory(embedded = true).apply { host = mountHost },
        onClickButton = {},
    )
    try {
        block(mountHost, harness)
    } finally {
        harness.dispose()
        mountHost.remove()
    }
}

private fun BirchNode.descendants(): Sequence<BirchNode> = sequence {
    for (child in children) {
        yield(child)
        yieldAll(child.descendants())
    }
}

private fun BirchNode.editor(): BirchTextFieldNode = descendants().filterIsInstance<BirchTextFieldNode>().single()

private fun BirchTextFieldNode.nativeElement(): HTMLElement = (this as DomWidgetNode).el

private fun HTMLElement.editorValue(): String = when (this) {
    is HTMLInputElement -> value
    else -> (this as HTMLTextAreaElement).value
}

private fun HTMLElement.editTo(value: String) {
    when (this) {
        is HTMLInputElement -> this.value = value
        else -> (this as HTMLTextAreaElement).value = value
    }
    dispatchInput()
}

private fun HTMLElement.dispatchInput(composing: Boolean = false) {
    dispatchEvent(InputEvent("input", InputEventInit(bubbles = true, isComposing = composing)))
}

private fun HTMLElement.pressEnter(composing: Boolean = false): Boolean =
    dispatchEvent(KeyboardEvent("keydown", KeyboardEventInit(
        key = "Enter", bubbles = true, cancelable = true, isComposing = composing,
    )))

private fun HTMLInputElement.probeListeners() {
    dispatchEvent(Event("focus"))
    pressEnter()
    dispatchEvent(CompositionEvent("compositionstart"))
    value = "stale"
    dispatchEvent(CompositionEvent("compositionend"))
    dispatchInput()
    dispatchEvent(Event("blur"))
}
