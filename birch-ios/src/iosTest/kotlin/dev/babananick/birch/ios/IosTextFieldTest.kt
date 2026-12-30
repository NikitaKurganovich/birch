@file:OptIn(
    kotlinx.cinterop.BetaInteropApi::class,
    kotlinx.cinterop.ExperimentalForeignApi::class,
    kotlin.experimental.ExperimentalNativeApi::class,
    kotlin.native.runtime.NativeRuntimeApi::class,
)

package dev.babananick.birch.ios

import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import dev.babananick.birch.core.BirchNode
import dev.babananick.birch.core.WidgetFactory
import dev.babananick.birch.core.lazy.LazyColumn
import dev.babananick.birch.core.lazy.items
import dev.babananick.birch.core.widgets.BasicTextField
import dev.babananick.birch.core.widgets.Column
import dev.babananick.birch.core.widgets.ImeAction
import dev.babananick.birch.core.widgets.InputTransformation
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
import dev.babananick.birch.ios.swiftui.SwiftUIKitWidgetFactory
import dev.babananick.birch.ios.swiftui.SwiftUILazyListPeer
import dev.babananick.birch.ios.swiftui.SwiftUINode
import dev.babananick.birch.ios.swiftui.SwiftUIPeerOwner
import dev.babananick.birch.ios.swiftui.SwiftUITextFieldPeer
import dev.babananick.birch.test.StandaloneRendererHarness
import kotlinx.cinterop.autoreleasepool
import platform.Foundation.performSelectorOnMainThread
import platform.UIKit.UIControlEventEditingChanged
import platform.UIKit.UIKeyboardTypeEmailAddress
import platform.UIKit.UIReturnKeyType.UIReturnKeyDone
import platform.UIKit.UIStackView
import platform.UIKit.UITextField
import platform.UIKit.UITextView
import platform.UIKit.UITextViewDelegateProtocol
import platform.UIKit.UIView
import platform.darwin.NSObject
import platform.objc.sel_registerName
import kotlin.native.ref.WeakReference
import kotlin.native.runtime.GC
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertSame
import kotlin.test.assertTrue

class UIKitTextFieldTest {
    @Test
    fun nativeEditsFilterAndEchoWithUtf16SelectionAcrossSecureToggles() =
        withTextFieldHarness(UIKitWidgetFactory(UIKitSlotRegistry())) {
            val state = TextFieldState("a😀e\u0301ב", TextRange(1, 3))
            var secure by mutableStateOf(false)
            var generation by mutableStateOf(0)
            val filters = mutableListOf<Int>()
            val submissions = mutableListOf<Int>()
            setContent {
                val captured = generation
                BasicTextField(
                    state = state,
                    singleLine = true,
                    visualTransformation = if (secure) VisualTransformations.Password() else VisualTransformations.None,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Email, imeAction = ImeAction.Done),
                    keyboardActions = KeyboardActions(onDone = { submissions += captured }),
                    inputTransformation = InputTransformation {
                        filters += captured
                        if (asCharSequence().lastOrNull() == '!') delete(length - 1, length)
                    },
                )
            }
            val node = root.childAt(0) as UIKitTextFieldNode
            val entry = assertIs<UITextField>(node.editor)
            assertEquals(state.text, entry.text)
            assertEquals(TextRange(1, 3), entry.selection())
            assertEquals(UIKeyboardTypeEmailAddress, entry.keyboardType)
            assertEquals(UIReturnKeyDone, entry.returnKeyType)

            for (step in 1..2) {
                generation = step
                pump()
            }
            entry.replaceAndSendEdit("a😀e\u0301בx!", TextRange(8))
            assertEquals("a😀e\u0301בx", state.text)
            assertEquals(TextRange(7), state.selection)
            assertEquals(state.text, entry.text)
            assertEquals(listOf(2), filters)
            pump()
            assertEquals(TextRange(7), entry.selection())
            assertEquals(listOf(2), filters)
            assertFalse(assertNotNull(entry.delegate).textFieldShouldReturn(entry))
            assertEquals(listOf(2), submissions)

            state.edit { selection = TextRange(1, 3) }
            pump()
            repeat(4) {
                secure = !secure
                pump()
                assertSame(entry, node.editor)
                assertEquals(secure, entry.secureTextEntry)
                assertEquals(TextRange(1, 3), entry.selection())
                assertEquals(state.text, entry.text)
            }
            assertEquals(listOf(2), filters)
        }

    @Test
    fun editorSwapsKeepNativeSiblingOrderAndDisconnectRetiredEditors() =
        withTextFieldHarness(UIKitWidgetFactory(UIKitSlotRegistry())) {
            var singleLine by mutableStateOf(true)
            var order by mutableStateOf(listOf("a", "field", "b"))
            var visible by mutableStateOf(true)
            val state = TextFieldState("notes")
            setContent {
                Column {
                    for (id in order) {
                        key(id) {
                            if (id != "field") Text(id)
                            else if (visible) BasicTextField(state, singleLine = singleLine)
                        }
                    }
                }
            }
            val column = root.childAt(0) as UIKitColumnNode
            val stack = column.view as UIStackView
            val (left, field, right) = stack.arrangedSubviews.map { assertIs<UIView>(it) }
            val node = column.childAt(1) as UIKitTextFieldNode
            val firstEntry = assertIs<UITextField>(node.editor)
            val firstDelegate = assertNotNull(firstEntry.delegate)

            repeat(6) { swap ->
                val oldEditor = node.editor
                singleLine = !singleLine
                pump()
                assertSame(node, column.childAt(1))
                assertEquals(listOf(left, field, right), stack.arrangedSubviews)
                assertEquals(listOf(node.editor), node.view.subviews)
                if (singleLine) {
                    assertIs<UITextField>(node.editor)
                } else {
                    val editor = assertIs<UITextView>(node.editor)
                    if (swap == 0) {
                        editor.text = "notes\nline"
                        assertIs<UITextViewDelegateProtocol>(editor.delegate).textViewDidChange(editor)
                        assertEquals("notes\nline", state.text)
                        pump()
                    }
                }
                oldEditor.assertDisconnected()
            }
            firstEntry.replaceAndSendEdit("ignored", TextRange(7), expectsEditingTarget = false)
            assertFalse(firstDelegate.textFieldShouldReturn(firstEntry))
            assertEquals("notes\nline", state.text)

            order = listOf("b", "field", "a")
            pump()
            assertSame(node, column.childAt(1))
            assertEquals(listOf(right, field, left), stack.arrangedSubviews)
            val finalEditor = node.editor
            visible = false
            pump()
            assertEquals(listOf(right, left), stack.arrangedSubviews)
            assertNull(field.superview)
            assertTrue(node.isDisposed)
            finalEditor.assertDisconnected()
            node.disposePeer()
            finalEditor.assertDisconnected()
        }

    @Test
    fun multilinePlaceholderAndEditingRespectReadOnlyAndDisabledState() =
        withTextFieldHarness(UIKitWidgetFactory(UIKitSlotRegistry())) {
            val state = TextFieldState()
            var readOnly by mutableStateOf(false)
            var enabled by mutableStateOf(true)
            var edits = 0
            setContent {
                BasicTextField(
                    state = state,
                    singleLine = false,
                    placeholder = "Notes",
                    readOnly = readOnly,
                    enabled = enabled,
                    inputTransformation = InputTransformation { edits++ },
                )
            }
            val node = root.childAt(0) as UIKitTextFieldNode
            val editor = assertIs<BirchUITextView>(node.editor)
            val delegate = assertIs<UITextViewDelegateProtocol>(editor.delegate)
            val placeholder = editor.placeholderLabel
            assertEquals("Notes", placeholder.text)
            assertFalse(placeholder.hidden)
            assertTrue(editor.isEditable())
            assertTrue(editor.selectable)

            editor.text = "first\nsecond"
            delegate.textViewDidChange(editor)
            assertEquals("first\nsecond", state.text)
            assertTrue(placeholder.hidden)
            pump()

            readOnly = true
            pump()
            assertFalse(editor.isEditable())
            assertTrue(editor.selectable)
            editor.text = ""
            delegate.textViewDidChange(editor)
            assertEquals("first\nsecond", state.text)
            assertEquals(state.text, editor.text)
            assertTrue(placeholder.hidden)

            readOnly = false
            enabled = false
            pump()
            assertFalse(editor.isEditable())
            assertFalse(editor.selectable)
            assertFalse(editor.userInteractionEnabled)
            editor.text = ""
            delegate.textViewDidChange(editor)
            assertEquals("first\nsecond", state.text)
            assertEquals(state.text, editor.text)
            assertTrue(placeholder.hidden)
            assertEquals(1, edits)

            enabled = true
            pump()
            assertSame(editor, node.editor)
            assertTrue(editor.isEditable())
            editor.text = ""
            delegate.textViewDidChange(editor)
            assertEquals("", state.text)
            assertFalse(placeholder.hidden)
            assertEquals(2, edits)

            dispose()
            editor.assertDisconnected()
            editor.text = "late"
            delegate.textViewDidChange(editor)
            assertEquals("", state.text)
            assertEquals(2, edits)
        }

    @Test
    fun lazyReuseReconnectsEditorOnceAndReleasedNodeIsCollectedWithEditorRetained() {
        val (weak, entry) = exerciseReusableEditor()
        repeat(2) {
            GC.collect()
        }
        assertNull(weak.get())
        entry.assertDisconnected()
    }

    private fun exerciseReusableEditor(): Pair<WeakReference<UIKitTextFieldNode>, UITextField> = autoreleasepool {
        withTextFieldHarness(UIKitWidgetFactory(UIKitSlotRegistry())) {
            val rows = listOf(TextFieldState("first"), TextFieldState("second"))
            var visibleRows by mutableStateOf(listOf(0))
            val edits = mutableListOf<Int>()
            setContent {
                LazyColumn(overscan = 0) {
                    items(visibleRows, key = { it }) { index ->
                        BasicTextField(
                            state = rows[index],
                            singleLine = true,
                            inputTransformation = InputTransformation { edits += index },
                        )
                    }
                }
            }
            val list = root.childAt(0) as UIKitLazyListNode
            val slot = list.slotManager.activeSlotsInOrder().single()
            val node = slot.root.descendants().filterIsInstance<UIKitTextFieldNode>().single()
            val entry = assertIs<UITextField>(node.editor)
            entry.replaceAndSendEdit("first!", TextRange(6))
            assertEquals("first!", rows[0].text)
            assertEquals(listOf(0), edits)

            list.bindWindow(IntRange.EMPTY)
            assertEquals(1, list.slotManager.pooledSlotCount)
            assertFalse(node.isDisposed)
            assertNull(entry.delegate)
            assertTrue(entry.allTargets().isEmpty())
            entry.replaceAndSendEdit("ignored", TextRange(7), expectsEditingTarget = false)
            assertEquals("first!", rows[0].text)
            assertEquals(listOf(0), edits)

            visibleRows = listOf(1)
            pump()
            val reused = list.slotManager.activeSlotsInOrder().single()
            assertSame(slot.root, reused.root)
            assertSame(node, reused.root.descendants().filterIsInstance<UIKitTextFieldNode>().single())
            assertSame(entry, node.editor)
            assertEquals("second", entry.text)
            assertNotNull(entry.delegate)
            assertEquals(1, entry.allTargets().size)
            entry.replaceAndSendEdit("second!", TextRange(7))
            assertEquals("second!", rows[1].text)
            assertEquals("first!", rows[0].text)
            assertEquals(listOf(0, 1), edits)

            dispose()
            assertEquals(list.slotManager.createdSlotsCount, list.slotManager.disposedSlotsCount)
            assertEquals(0, list.slotManager.pooledSlotCount)
            assertTrue(node.isDisposed)
            entry.assertDisconnected()
            WeakReference(node) to entry
        }
    }

    private fun UIView.assertDisconnected() {
        assertNull(superview)
        when (this) {
            is UITextField -> {
                assertNull(delegate)
                assertTrue(allTargets().isEmpty())
            }
            is UITextView -> assertNull(delegate)
        }
    }

    private fun UITextField.replaceAndSendEdit(
        value: String,
        selection: TextRange,
        expectsEditingTarget: Boolean = true,
    ) {
        text = value
        val start = assertNotNull(positionFromPosition(beginningOfDocument, selection.start.toLong()))
        val end = assertNotNull(positionFromPosition(beginningOfDocument, selection.end.toLong()))
        selectedTextRange = textRangeFromPosition(start, end)
        val targets = allTargets()
        if (!expectsEditingTarget) {
            assertTrue(targets.isEmpty())
            return
        }
        assertEquals(1, targets.size)
        val target = assertIs<NSObject>(targets.single())
        assertSame<Any?>(delegate, target)
        val actions = assertNotNull(actionsForTarget(target, UIControlEventEditingChanged))
        assertEquals(1, actions.size)
        val action = assertIs<String>(actions.single())
        val selector = assertNotNull(sel_registerName(action))
        assertTrue(target.respondsToSelector(selector), "Editing target must respond to $action")

        // The standalone test runner has no UIApplication to dispatch the registered action.
        target.performSelectorOnMainThread(selector, this, true)
    }

    private fun UITextField.selection(): TextRange {
        val range = assertNotNull(selectedTextRange)
        return TextRange(
            offsetFromPosition(beginningOfDocument, range.start).toInt(),
            offsetFromPosition(beginningOfDocument, range.end).toInt(),
        )
    }
}

class SwiftUITextFieldBridgeTest {
    @Test
    fun decoratedFieldsSynchronizeSnapshotsAndReleaseTheirBridgeModels() {
        val bridge = RecordingSwiftUIBridge()
        withTextFieldHarness(SwiftUIKitWidgetFactory(bridge)) {
            var visible by mutableStateOf(true)
            var generation by mutableStateOf(0)
            var value by mutableStateOf("original")
            var accept by mutableStateOf(true)
            val state = TextFieldState("a😀éב", TextRange(1, 3))
            val changes = mutableListOf<Pair<Int, String>>()
            val focus = mutableListOf<Pair<Int, Boolean>>()
            val submissions = mutableListOf<Int>()
            val filters = mutableListOf<Int>()
            val requester = TextFieldFocusRequester()
            setContent {
                Column {
                    if (visible) {
                        val captured = generation
                        TextField(
                            value = value,
                            onValueChange = {
                                changes += captured to it
                                if (accept) value = it
                            },
                            label = { Text("Account") },
                            contentDescription = "Account editor",
                            isError = captured == 2,
                            singleLine = true,
                            focusRequester = requester,
                            onFocusChanged = { focus += captured to it },
                            keyboardOptions = KeyboardOptions(
                                keyboardType = KeyboardType.Email,
                                capitalization = KeyboardCapitalization.Words,
                                imeAction = ImeAction.Done,
                                autoCorrect = false,
                                spellCheck = true,
                                contentType = TextContentType.EmailAddress,
                            ),
                            keyboardActions = KeyboardActions(onDone = { submissions += captured }),
                            inputTransformation = InputTransformation { filters += captured },
                        )
                        OutlinedTextField(
                            state = state,
                            contentDescription = "Notes editor",
                            minLines = 2,
                            maxLines = 4,
                            supportingText = if (captured == 2) ({ Text("Hint") }) else null,
                        )
                    }
                }
            }
            val fields = root.descendants().filterIsInstance<SwiftUITextFieldPeer>().toList()
            assertEquals(2, fields.size)
            val (filled, outlined) = fields.map { it.swift }
            assertEquals(SwiftUINode.KIND_TEXT_FIELD, filled.kind)
            assertEquals("original", filled.value)
            assertEquals("Account editor", filled.contentDescription)
            assertTrue(filled.singleLine)
            assertEquals(KeyboardType.Email.ordinal, filled.keyboardType)
            assertEquals(KeyboardCapitalization.Words.ordinal, filled.capitalization)
            assertEquals(ImeAction.Done.ordinal, filled.imeAction)
            assertEquals(TextContentType.EmailAddress.ordinal, filled.contentType)
            assertEquals(0, filled.autoCorrect)
            assertEquals(1, filled.spellCheck)
            assertEquals("Notes editor", outlined.contentDescription)
            assertFalse(outlined.singleLine)
            assertEquals(2, outlined.minLines)
            assertEquals(4, outlined.maxLines)
            assertEquals(TextRange(1, 3), outlined.selection())

            for (step in 1..2) {
                generation = step
                pump()
                assertEquals(fields, root.descendants().filterIsInstance<SwiftUITextFieldPeer>().toList())
            }
            assertTrue(filled.isError)
            val chrome = root.childAt(0).childAt(0).descendants()
                .filterIsInstance<SwiftUIPeerOwner>().map { it.swift }
                .single { it.hasTextFieldTapToFocus }
            val request = filled.requestFocusVersion
            chrome.performClick()
            pump()
            assertTrue(filled.requestFocusVersion > request)
            filled.performFocusChange(true)
            assertTrue(filled.performImeAction())
            assertEquals(listOf(2), submissions)
            assertEquals(listOf(2 to true), focus)
            val clear = filled.clearFocusVersion
            requester.clearFocus()
            pump()
            assertTrue(filled.clearFocusVersion > clear)
            filled.performFocusChange(false)
            assertEquals(listOf(2 to true, 2 to false), focus)

            filled.performTextChange("accepted")
            pump()
            assertEquals("accepted", filled.value)
            accept = false
            filled.performTextChange("rejected")
            pump()
            assertEquals("accepted", filled.value)
            assertEquals(listOf(2 to "accepted", 2 to "rejected"), changes)
            assertEquals(listOf(2, 2), filters)

            outlined.performSelectionChange(3, 4)
            assertEquals(TextRange(3, 4), state.selection)
            pump()
            assertEquals(TextRange(3, 4), outlined.selection())
            outlined.performTextChange("a😀Xב")
            pump()
            assertEquals("a😀Xב", state.text)
            assertEquals(state.text, outlined.value)

            visible = false
            pump()
            assertTrue(fields.all { it.isDisposed })
            for (node in listOf(filled, outlined)) {
                assertTrue(node in bridge.disposedNodes)
                assertNull(node.textChangeHandler)
                assertNull(node.selectionChangeHandler)
                assertNull(node.focusChangeHandler)
                assertNull(node.imeActionHandler)
                node.performTextChange("late")
                node.performSelectionChange(0, 0)
                node.performFocusChange(true)
                assertFalse(node.performImeAction())
            }
            assertEquals(listOf(2 to "accepted", 2 to "rejected"), changes)
            assertEquals(listOf(2 to true, 2 to false), focus)
            assertEquals("a😀Xב", state.text)
            assertEquals(listOf(2), submissions)
            assertNull(chrome.clickHandler)

            val disposeCount = bridge.ops.count { it == "dispose" }
            fields.forEach { it.disposePeer() }
            assertEquals(disposeCount, bridge.ops.count { it == "dispose" })
            dispose()
            assertEquals(bridge.createdNodes, bridge.disposedNodes)
            assertEquals(bridge.createdNodes.size, bridge.ops.count { it == "dispose" })
        }
    }

    @Test
    fun pooledSwiftUIFieldDetachesHandlersAndBindsNewSlotCallbacks() {
        val bridge = RecordingSwiftUIBridge()
        withTextFieldHarness(SwiftUIKitWidgetFactory(bridge)) {
            val rows = listOf(TextFieldState("first"), TextFieldState("second"))
            val submissions = mutableListOf<Int>()
            setContent {
                LazyColumn(overscan = 0) {
                    items(rows.size, key = { it }) { index ->
                        OutlinedTextField(
                            state = rows[index],
                            singleLine = true,
                            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                            keyboardActions = KeyboardActions(onDone = { submissions += index }),
                        )
                    }
                }
            }
            val list = root.childAt(0) as SwiftUILazyListPeer
            val first = assertNotNull(list.swift.lazyAcquireSlot(0))
            val field = list.activeSlotsInOrder().single().root.descendants()
                .filterIsInstance<SwiftUITextFieldPeer>().single().swift
            assertEquals("first", field.value)
            assertTrue(field.performImeAction())

            list.swift.lazyReleaseSlot(first.token)
            assertEquals(1, list.slotManager.pooledSlotCount)
            assertFalse(field.enabled)
            assertNull(field.textChangeHandler)
            assertNull(field.selectionChangeHandler)
            assertNull(field.focusChangeHandler)
            assertNull(field.imeActionHandler)
            field.performTextChange("ignored")
            assertFalse(field.performImeAction())
            assertEquals("first", rows[0].text)
            assertEquals(listOf(0), submissions)

            val second = assertNotNull(list.swift.lazyAcquireSlot(1))
            assertSame(first.node, second.node)
            assertTrue(field.enabled)
            assertEquals("second", field.value)
            field.performTextChange("second!")
            assertTrue(field.performImeAction())
            assertEquals("first", rows[0].text)
            assertEquals("second!", rows[1].text)
            assertEquals(listOf(0, 1), submissions)

            list.swift.lazyReleaseSlot(second.token)
            dispose()
            assertEquals(0, list.slotManager.pooledSlotCount)
            assertEquals(bridge.createdNodes, bridge.disposedNodes)
            assertEquals(bridge.createdNodes.size, bridge.ops.count { it == "dispose" })
        }
    }

    private fun SwiftUINode.selection(): TextRange = TextRange(selectionStart, selectionEnd)
}

private fun BirchNode.descendants(): Sequence<BirchNode> =
    sequenceOf(this) + children.asSequence().flatMap { it.descendants() }

private fun <T> withTextFieldHarness(
    delegate: WidgetFactory,
    exercise: StandaloneRendererHarness.() -> T,
): T {
    val factory = TrackingIosWidgetFactory(delegate)
    val harness = StandaloneRendererHarness(
        factory = factory,
        onClickButton = {},
        onDisposeRoot = ::iosDisposeRoot,
    )
    return try {
        harness.exercise()
    } finally {
        harness.dispose()
        factory.verifyAllDisposed()
    }
}
