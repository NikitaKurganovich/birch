@file:OptIn(
    kotlinx.cinterop.ExperimentalForeignApi::class,
    kotlin.experimental.ExperimentalNativeApi::class,
)

package dev.babananick.birch.gtk

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import dev.babananick.birch.core.BirchComposable
import dev.babananick.birch.core.BirchNode
import dev.babananick.birch.core.lazy.LazyColumn
import dev.babananick.birch.core.lazy.items
import dev.babananick.birch.core.style.DeviceTheme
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
import dev.babananick.birch.core.widgets.TextField
import dev.babananick.birch.core.widgets.TextFieldFocusRequester
import dev.babananick.birch.core.widgets.TextFieldLabelPosition
import dev.babananick.birch.core.widgets.TextFieldState
import dev.babananick.birch.core.widgets.TextRange
import dev.babananick.birch.core.widgets.VisualTransformations
import dev.babananick.birch.core.widgets.hasTextFieldTapToFocus
import dev.babananick.birch.core.widgets.then
import dev.babananick.birch.gtk.cinterop.BIRCH_GTK_INPUT_HINT_NO_SPELLCHECK
import dev.babananick.birch.gtk.cinterop.BIRCH_GTK_INPUT_HINT_PRIVATE
import dev.babananick.birch.gtk.cinterop.BIRCH_GTK_INPUT_HINT_SPELLCHECK
import dev.babananick.birch.gtk.cinterop.BIRCH_GTK_INPUT_HINT_UPPERCASE_WORDS
import dev.babananick.birch.gtk.cinterop.BIRCH_GTK_INPUT_PURPOSE_EMAIL
import dev.babananick.birch.gtk.cinterop.BIRCH_GTK_INPUT_PURPOSE_PASSWORD
import dev.babananick.birch.gtk.cinterop.BIRCH_GTK_INPUT_PURPOSE_PHONE
import dev.babananick.birch.gtk.cinterop.BIRCH_GTK_INPUT_PURPOSE_PIN
import dev.babananick.birch.gtk.cinterop.GtkWidget
import dev.babananick.birch.gtk.cinterop.birch_gtk_display_get_default
import dev.babananick.birch.gtk.cinterop.birch_gtk_editor_emit_preedit
import dev.babananick.birch.gtk.cinterop.birch_gtk_editor_get_selection
import dev.babananick.birch.gtk.cinterop.birch_gtk_editor_insert_at_cursor
import dev.babananick.birch.gtk.cinterop.birch_gtk_editor_select_region
import dev.babananick.birch.gtk.cinterop.birch_gtk_entry_emit_activate
import dev.babananick.birch.gtk.cinterop.birch_gtk_entry_get_editable
import dev.babananick.birch.gtk.cinterop.birch_gtk_entry_get_input_hints
import dev.babananick.birch.gtk.cinterop.birch_gtk_entry_get_input_purpose
import dev.babananick.birch.gtk.cinterop.birch_gtk_entry_get_text
import dev.babananick.birch.gtk.cinterop.birch_gtk_entry_get_visibility
import dev.babananick.birch.gtk.cinterop.birch_gtk_object_ref
import dev.babananick.birch.gtk.cinterop.birch_gtk_object_ref_count
import dev.babananick.birch.gtk.cinterop.birch_gtk_object_unref
import dev.babananick.birch.gtk.cinterop.birch_gtk_text_free
import dev.babananick.birch.gtk.cinterop.birch_gtk_text_view_get_input_purpose
import dev.babananick.birch.gtk.cinterop.birch_gtk_text_view_get_line_height
import dev.babananick.birch.gtk.cinterop.birch_gtk_text_view_get_text
import dev.babananick.birch.gtk.cinterop.birch_gtk_widget_allocate_child
import dev.babananick.birch.gtk.cinterop.birch_gtk_widget_compute_bounds
import dev.babananick.birch.gtk.cinterop.birch_gtk_widget_contains_focus
import dev.babananick.birch.gtk.cinterop.birch_gtk_widget_emit_click
import dev.babananick.birch.gtk.cinterop.birch_gtk_widget_get_parent
import dev.babananick.birch.gtk.cinterop.birch_gtk_widget_get_prev_sibling
import dev.babananick.birch.gtk.cinterop.birch_gtk_widget_grab_focus
import dev.babananick.birch.gtk.cinterop.birch_gtk_window_close
import dev.babananick.birch.gtk.cinterop.birch_gtk_window_new
import dev.babananick.birch.gtk.cinterop.birch_gtk_window_present
import dev.babananick.birch.gtk.cinterop.birch_gtk_window_set_child
import dev.babananick.birch.gtk.cinterop.birch_gtk_window_set_default_size
import kotlinx.cinterop.CPointer
import kotlinx.cinterop.FloatVar
import kotlinx.cinterop.IntVar
import kotlinx.cinterop.alloc
import kotlinx.cinterop.memScoped
import kotlinx.cinterop.ptr
import kotlinx.cinterop.toKString
import kotlinx.cinterop.value
import kotlin.native.ref.WeakReference
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertSame
import kotlin.test.assertTrue

class GtkTextFieldTest {
    @Test
    fun mountedEntryUsesCurrentCallbacksPreservesEchoSelectionAndReconcilesRejection() = withMountedFields {
        var value by mutableStateOf("abc")
        var generation by mutableStateOf(0)
        var accept by mutableStateOf(true)
        val changes = mutableListOf<Pair<Int, String>>()
        val transformations = mutableListOf<Int>()
        val submits = mutableListOf<Int>()
        val focusChanges = mutableListOf<Pair<Int, Boolean>>()
        val requester = TextFieldFocusRequester()
        setContent {
            Column {
                Button(onClick = {}) { Text("Other") }
                val captured = generation
                BasicTextField(
                    value = value,
                    onValueChange = {
                        changes += captured to it
                        if (accept) value = it
                    },
                    singleLine = true,
                    focusRequester = requester,
                    onFocusChanged = { focusChanges += captured to it },
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                    keyboardActions = KeyboardActions(onDone = { submits += captured }),
                    inputTransformation = InputTransformation { transformations += captured },
                )
            }
        }
        present()
        val node = root.field()
        val entry = node.widget
        pump()
        assertEquals("abc", entry.entryText())
        for (step in 1..2) {
            generation = step
            pump()
            assertSame(node, root.field())
            assertEquals(entry, node.widget)
        }
        requester.requestFocus()
        pump()
        assertEquals(1, birch_gtk_widget_contains_focus(entry))
        assertEquals(2 to true, focusChanges.last())
        birch_gtk_editor_select_region(entry, 1, 1)
        birch_gtk_editor_insert_at_cursor(entry, "X")
        assertEquals(listOf(2 to "aXbc"), changes)
        assertEquals(listOf(2), transformations)
        birch_gtk_editor_select_region(entry, 3, 1)
        val nativeSelection = entry.selection()
        assertNotEquals(nativeSelection.first, nativeSelection.second)
        pump()
        assertEquals("aXbc", entry.entryText())
        assertEquals(nativeSelection, entry.selection())
        birch_gtk_entry_emit_activate(entry)
        assertEquals(listOf(2), submits)

        accept = false
        birch_gtk_editor_select_region(entry, 0, 0)
        birch_gtk_editor_insert_at_cursor(entry, "!")
        assertEquals(listOf(2 to "aXbc", 2 to "!aXbc"), changes)
        pump()
        assertEquals("aXbc", entry.entryText())
        assertEquals(listOf(2, 2), transformations)
        requester.clearFocus()
        pump()
        assertEquals(0, birch_gtk_widget_contains_focus(entry))
        assertEquals(2 to false, focusChanges.last())
    }

    @Test
    fun entryDefersReconciliationDuringPreeditThenTransformsTheCommit() = withMountedFields {
        var value by mutableStateOf("1")
        val changes = mutableListOf<String>()
        setContent {
            BasicTextField(
                value,
                onValueChange = {
                    changes += it
                    value = it
                },
                singleLine = true,
                inputTransformation = InputTransformations.digitsOnly() then InputTransformations.maxLength(3),
            )
        }
        val entry = root.field().widget
        birch_gtk_editor_select_region(entry, 1, 1)
        birch_gtk_editor_emit_preedit(entry, "に")
        value = "8"
        pump()
        assertEquals("1", entry.entryText())
        assertTrue(changes.isEmpty())
        birch_gtk_editor_insert_at_cursor(entry, "日23a4")
        assertTrue(changes.isEmpty())
        birch_gtk_editor_emit_preedit(entry, "")
        pump()
        assertEquals(listOf("123"), changes)
        assertEquals("123", entry.entryText())
        assertEquals(3 to 3, entry.selection())
    }

    @Test
    fun multilineDefersPreeditAndDispatchesFilteredNativeEditsOnce() = withMountedFields {
        val tail = "\n" + "1".repeat(100)
        val state = TextFieldState("😀$tail", TextRange(2))
        val changes = mutableListOf<String>()
        setContent {
            BasicTextField(
                state,
                maxLines = 3,
                inputTransformation = InputTransformations.filter {
                    it.isDigit() || it == '\n' || it.isSurrogate()
                },
            )
        }
        present()
        val node = root.field()
        val view = node.editor
        assertEquals(node.widget, birch_gtk_widget_get_parent(view))
        state.requestFocus()
        pump()
        val changeValue = node.onValueChange
        node.onValueChange = {
            changes += it
            changeValue(it)
        }
        birch_gtk_editor_select_region(view, 1, 1)

        birch_gtk_editor_emit_preedit(view, "に")
        birch_gtk_editor_insert_at_cursor(view, "日2a")
        pump()
        assertEquals("😀$tail", state.text)
        assertTrue(changes.isEmpty())
        birch_gtk_editor_emit_preedit(view, "")
        pump()
        assertEquals(listOf("😀2$tail"), changes)
        assertEquals("😀2$tail", view.viewText())
        assertEquals(TextRange(3), state.selection)
        assertEquals(2 to 2, view.selection())

        birch_gtk_editor_insert_at_cursor(view, "a3界")
        assertEquals(listOf("😀2$tail", "😀23$tail"), changes)
        pump()
        assertEquals("😀23$tail", state.text)
        assertEquals("😀23$tail", view.viewText())
        assertEquals(TextRange(4), state.selection)
        assertEquals(3 to 3, view.selection())

        birch_gtk_editor_insert_at_cursor(view, "abc")
        pump()
        assertEquals("😀23$tail", view.viewText())
        assertEquals(TextRange(4), state.selection)
        assertEquals(3 to 3, view.selection())
        state.edit { append("abc") }
        pump()
        assertEquals("😀23${tail}abc", view.viewText())
        assertEquals(listOf("😀2$tail", "😀23$tail"), changes)
    }

    @Test
    fun maskedEntryReconcilesNativeTypingAndRemapsTheCaretWhenFormattingChanges() = withMountedFields {
        val state = TextFieldState("12", TextRange(2))
        var useMask by mutableStateOf(true)
        setContent {
            BasicTextField(
                state,
                singleLine = true,
                inputTransformation = InputTransformations.digitsOnly(),
                visualTransformation = if (useMask) {
                    VisualTransformations.Mask("##-###")
                } else {
                    VisualTransformations.NumberFormat()
                },
            )
        }
        present()
        val entry = root.field().widget
        state.requestFocus()
        pump()
        birch_gtk_editor_select_region(entry, 2, 2)
        birch_gtk_editor_insert_at_cursor(entry, "3")
        assertEquals("123", state.text)
        assertEquals(TextRange(3), state.selection)
        assertEquals("12-3", entry.entryText())
        assertEquals(4 to 4, entry.selection())

        birch_gtk_editor_insert_at_cursor(entry, "4")
        assertEquals("1234", state.text)
        assertEquals("12-34", entry.entryText())
        assertEquals(5 to 5, entry.selection())
        birch_gtk_editor_insert_at_cursor(entry, "a")
        assertEquals("1234", state.text)
        assertEquals(TextRange(4), state.selection)
        assertEquals("12-34", entry.entryText())
        assertEquals(5 to 5, entry.selection())

        birch_gtk_editor_select_region(entry, 1, 1)
        useMask = false
        pump()
        assertEquals(entry, root.field().widget)
        assertEquals("1234", state.text)
        assertEquals(TextRange(1), state.selection)
        assertEquals("1,234", entry.entryText())
        assertEquals(2 to 2, entry.selection())
    }

    @Test
    fun numberPasswordUsesSecureEntryAndOverridesSpellCheckWithoutSingleLine() = withMountedFields {
        val state = TextFieldState("1234")
        var secure by mutableStateOf(true)
        setContent {
            BasicTextField(
                state,
                keyboardOptions = KeyboardOptions(
                    keyboardType = if (secure) KeyboardType.NumberPassword else KeyboardType.Text,
                    spellCheck = true,
                    autoCorrect = true,
                ),
            )
        }
        present()
        val node = root.field()
        val entry = node.widget
        assertEquals(entry, node.editor)
        assertEquals(0, birch_gtk_entry_get_visibility(entry))
        assertEquals(BIRCH_GTK_INPUT_PURPOSE_PIN, birch_gtk_entry_get_input_purpose(entry))
        val secureHints = BIRCH_GTK_INPUT_HINT_PRIVATE or BIRCH_GTK_INPUT_HINT_NO_SPELLCHECK
        val checkedHints = secureHints or BIRCH_GTK_INPUT_HINT_SPELLCHECK
        assertEquals(secureHints, birch_gtk_entry_get_input_hints(entry) and checkedHints)

        secure = false
        pump()
        assertSame(node, root.field())
        assertNotEquals(node.widget, node.editor)
        assertEquals(node.widget, birch_gtk_widget_get_parent(node.editor))
        assertEquals("1234", node.editor.viewText())
    }

    @Test
    fun passwordVisibilityAndInputOptionsUpdateInPlaceWhileFocused() = withMountedFields {
        var password by mutableStateOf(false)
        var readOnly by mutableStateOf(false)
        val state = TextFieldState("A😀e\u0301", TextRange(3))
        setContent {
            BasicTextField(
                state,
                singleLine = true,
                readOnly = readOnly,
                keyboardOptions = KeyboardOptions(
                    keyboardType = if (password) KeyboardType.Password else KeyboardType.Email,
                    capitalization = KeyboardCapitalization.Words,
                    spellCheck = false,
                ),
                visualTransformation = if (password) VisualTransformations.Password() else VisualTransformations.None,
            )
        }
        present()
        val node = root.field()
        val entry = node.widget
        state.requestFocus()
        pump()
        state.edit { selection = TextRange(3) }
        pump()
        assertTrue(state.isFocused)
        assertEquals(2 to 2, entry.selection())
        assertEquals(BIRCH_GTK_INPUT_PURPOSE_EMAIL, birch_gtk_entry_get_input_purpose(entry))
        val expectedHints = BIRCH_GTK_INPUT_HINT_UPPERCASE_WORDS or BIRCH_GTK_INPUT_HINT_NO_SPELLCHECK
        assertEquals(expectedHints, birch_gtk_entry_get_input_hints(entry) and expectedHints)
        repeat(6) { step ->
            password = step % 2 == 0
            readOnly = password
            pump()
            assertSame(node, root.field())
            assertEquals(entry, node.widget)
            assertEquals(1, birch_gtk_widget_contains_focus(entry))
            assertEquals(2 to 2, entry.selection())
            assertEquals(state.text, entry.entryText())
            assertEquals(if (password) 0 else 1, birch_gtk_entry_get_visibility(entry))
            assertEquals(if (readOnly) 0 else 1, birch_gtk_entry_get_editable(entry))
            assertEquals(
                if (password) {
                    BIRCH_GTK_INPUT_PURPOSE_PASSWORD
                } else {
                    BIRCH_GTK_INPUT_PURPOSE_EMAIL
                },
                birch_gtk_entry_get_input_purpose(entry),
            )
        }
    }

    @Test
    fun multilineUsesUnicodeOffsetsAndGrowsOnlyToTheConfiguredLineBounds() = withMountedFields {
        val state = TextFieldState()
        var textStyle by mutableStateOf(TextStyle())
        setContent {
            BasicTextField(
                state,
                textStyle = textStyle,
                minLines = 2,
                maxLines = 4,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Phone),
                visualTransformation = VisualTransformations.Prefix("» "),
            )
        }
        pump()
        val node = root.field()
        val view = node.editor
        assertNotEquals(node.widget, view)
        assertEquals(node.widget, birch_gtk_widget_get_parent(view))
        assertEquals(BIRCH_GTK_INPUT_PURPOSE_PHONE, birch_gtk_text_view_get_input_purpose(view))
        fun assertHeight(lines: Int, lineHeight: Float): Float {
            val height = node.measureNativeOuter(300f).height
            assertEquals(maxOf(nativeHeight(node.widget, 300), lines * lineHeight), height)
            return height
        }

        fun assertLineBounds(lineHeight: Float): Boolean {
            state.edit { replace(0, length, "") }
            pump()
            val emptyHeight = assertHeight(2, lineHeight)
            state.edit { append("a\nb\nc") }
            pump()
            val threeLines = assertHeight(3, lineHeight)
            state.edit { append("\nd") }
            pump()
            val fourLines = assertHeight(4, lineHeight)
            state.edit { append("\ne\nf\ng") }
            pump()
            assertEquals(fourLines, assertHeight(4, lineHeight))
            return emptyHeight < threeLines && threeLines < fourLines
        }

        val nativeLineHeight = birch_gtk_text_view_get_line_height(view).coerceAtLeast(1).toFloat()
        if (!assertLineBounds(nativeLineHeight)) {
            // Small fonts can leave several lines below the scrolled window's native minimum height.
            val explicitLineHeight = nativeHeight(node.widget, 300) + nativeLineHeight
            textStyle = TextStyle(lineHeight = explicitLineHeight.dp)
            assertTrue(assertLineBounds(explicitLineHeight))
        }

        val large = "😀אe\u0301" + "x".repeat(49_995)
        assertEquals(50_000, large.length)
        state.edit {
            replace(0, length, large)
            selection = TextRange(2)
        }
        pump()
        assertEquals("» " + large, view.viewText())
        assertEquals(3 to 3, view.selection())
        birch_gtk_editor_insert_at_cursor(view, "界")
        pump()
        assertEquals("😀界" + large.drop(2), state.text)
        assertEquals(TextRange(3), state.selection)
        assertEquals("» " + state.text, view.viewText())
        assertEquals(4 to 4, view.selection())
    }

    @Test
    fun swappingEditorsKeepsSiblingOrderAndReleasesBothNativeWidgets() {
        val refs = withFields {
            var singleLine by mutableStateOf(true)
            var show by mutableStateOf(true)
            val state = TextFieldState("seed", TextRange(2))
            setContent {
                Column {
                    Text("before")
                    if (show) BasicTextField(state, singleLine = singleLine)
                    Text("after")
                }
            }
            pump()
            val column = root.childAt(0)
            val before = column.childAt(0) as GtkTextNode
            val after = column.childAt(2) as GtkTextNode
            val field = column.childAt(1) as GtkTextFieldNode
            val weak = WeakReference(field)
            val active = GtkTextFieldNode.activeStableRefs
            assertTrue(active > stableRefBaseline)
            repeat(11) { index ->
                val retiredOuter = guard(field.widget)
                val retiredEditor = guard(field.editor)
                val wasSingleLine = singleLine
                singleLine = !singleLine
                pump()
                assertEquals(3, column.childCount)
                assertSame(before, column.childAt(0))
                assertSame(field, column.childAt(1))
                assertSame(after, column.childAt(2))
                assertEquals(before.widget, birch_gtk_widget_get_prev_sibling(field.widget))
                assertEquals(field.widget, birch_gtk_widget_get_prev_sibling(after.widget))
                assertEquals((column as GtkWidgetNode).widget, birch_gtk_widget_get_parent(field.widget))
                assertNotEquals(retiredOuter, field.widget)
                assertEquals("seed", if (singleLine) field.editor.entryText() else field.editor.viewText())
                assertEquals(2 to 2, field.editor.selection())
                assertEquals(active, GtkTextFieldNode.activeStableRefs, "swap $index")
                retiredOuter.assertGuardOnly("Outer widget retired at swap $index")
                retiredEditor.assertGuardOnly("Editor widget retired at swap $index")
                birch_gtk_editor_insert_at_cursor(retiredEditor, "!")
                if (wasSingleLine) birch_gtk_entry_emit_activate(retiredEditor)
                assertEquals("seed", state.text)
            }
            val finalPeer = guard(field.widget)
            val finalEditor = guard(field.editor)
            assertNotEquals(finalPeer, finalEditor)
            show = false
            pump()
            assertEquals(2, column.childCount)
            assertSame(before, column.childAt(0))
            assertSame(after, column.childAt(1))
            assertEquals(before.widget, birch_gtk_widget_get_prev_sibling(after.widget))
            assertTrue(field.isDisposed)
            finalPeer.assertGuardOnly("Final outer widget after removal")
            finalEditor.assertGuardOnly("Final editor widget after removal")
            field.onRelease()
            field.disposePeer()
            finalPeer.assertGuardOnly("Final outer widget after repeated disposal")
            finalEditor.assertGuardOnly("Final editor widget after repeated disposal")
            assertEquals(stableRefBaseline, GtkTextFieldNode.activeStableRefs)
            listOf(weak)
        } ?: return
        awaitCollectedSinglePass(refs, "GTK text field retired after editor swaps")
    }

    @Test
    fun lazyDeactivationDisconnectsSignalsAndReuseBindsTheNewState() {
        val refs = withFields {
            val rows = listOf(TextFieldState("first"), TextFieldState("second"))
            val submitted = mutableListOf<Int>()
            setContent {
                LazyColumn(modifier = Modifier.height(20.dp), overscan = 0) {
                    items(rows.indices.toList(), key = { it }) { index ->
                        BasicTextField(
                            rows[index],
                            modifier = Modifier.height(60.dp),
                            singleLine = true,
                            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                            keyboardActions = KeyboardActions(onDone = { submitted += index }),
                        )
                    }
                }
            }
            pump()
            val list = root.childAt(0) as GtkLazyListNode
            list.bindWindow(0..0)
            val firstSlot = list.slotManager.activeSlotsInOrder().single()
            val field = firstSlot.root.field()
            val weak = WeakReference(field)
            val entry = guard(field.widget)
            birch_gtk_entry_emit_activate(entry)
            assertEquals(listOf(0), submitted)
            assertTrue(GtkTextFieldNode.activeStableRefs > stableRefBaseline)
            list.bindWindow(IntRange.EMPTY)
            assertEquals(0, list.slotManager.activeSlotCount)
            assertEquals(1, list.slotManager.pooledSlotCount)
            assertFalse(field.isDisposed)
            assertEquals(stableRefBaseline, GtkTextFieldNode.activeStableRefs)
            birch_gtk_editor_insert_at_cursor(entry, "!")
            birch_gtk_entry_emit_activate(entry)
            assertEquals("first", rows[0].text)
            assertEquals(listOf(0), submitted)

            list.bindWindow(1..1)
            val secondSlot = list.slotManager.activeSlotsInOrder().single()
            assertSame(firstSlot.root, secondSlot.root)
            assertSame(field, secondSlot.root.field())
            assertEquals(entry, field.widget)
            assertEquals("second", entry.entryText())
            assertTrue(GtkTextFieldNode.activeStableRefs > stableRefBaseline)
            birch_gtk_editor_select_region(entry, 6, 6)
            birch_gtk_editor_insert_at_cursor(entry, ".")
            birch_gtk_entry_emit_activate(entry)
            assertEquals("second.", rows[1].text)
            assertEquals("first", rows[0].text)
            assertEquals(listOf(0, 1), submitted)
            dispose()
            assertEquals(0, list.slotManager.pooledSlotCount)
            assertEquals(list.slotManager.createdSlotsCount, list.slotManager.disposedSlotsCount)
            assertTrue(field.isDisposed)
            entry.assertGuardOnly()
            assertEquals(stableRefBaseline, GtkTextFieldNode.activeStableRefs)
            listOf(weak)
        } ?: return
        awaitCollectedSinglePass(refs, "GTK text field released from the lazy list")
    }

    @Test
    fun keyedDecoratedFieldsKeepTheirEditorsWhenSlotsToggleAndRowsReorder() = withMountedFields {
        var order by mutableStateOf(listOf(0, 1, 2))
        var slots by mutableStateOf(true)
        val states = List(3) { TextFieldState(if (it == 1) "" else "row $it") }
        setContent {
            Column {
                for (index in order) key(index) {
                    if (index % 2 == 0) {
                        TextField(
                            states[index],
                            singleLine = true,
                            leadingIcon = if (slots) ({ Text("leading") }) else null,
                            supportingText = if (slots) ({ Text("support") }) else null,
                        )
                    } else {
                        OutlinedTextField(
                            states[index],
                            singleLine = true,
                            placeholder = if (slots) ({ Text("hint") }) else null,
                            trailingIcon = if (slots) ({ Text("trailing") }) else null,
                        )
                    }
                }
            }
        }
        pump()
        val column = root.childAt(0)
        val rows = column.children.toList()
        val editors = rows.map { it.field() }
        val counts = rows.map { it.descendants().count() }
        slots = false
        order = listOf(2, 0, 1)
        pump()
        assertEquals(order.map(rows::get), column.children)
        assertEquals(order.map(editors::get), column.children.map { it.field() })
        assertEquals(listOf(3, 2, 3), rows.mapIndexed { index, row -> counts[index] - row.descendants().count() })
        for ((previous, next) in column.children.zipWithNext()) {
            assertEquals(
                (previous as GtkWidgetNode).widget,
                birch_gtk_widget_get_prev_sibling((next as GtkWidgetNode).widget),
            )
        }
        slots = true
        pump()
        assertEquals(counts, rows.map { it.descendants().count() })
        assertEquals(order.map { states[it].text }, column.children.map { it.field().widget.entryText() })
    }

    @Test
    fun decoratedLabelTapFocusesEntryButInteractiveSlotKeepsItsOwnTarget() = withMountedFields {
        val state = TextFieldState("seed")
        var enabled by mutableStateOf(true)
        setContent {
            Column {
                Button(onClick = {}) { Text("Other") }
                OutlinedTextField(
                    state,
                    enabled = enabled,
                    singleLine = true,
                    labelPosition = TextFieldLabelPosition.Above,
                    label = { Text("Label") },
                    leadingIcon = { Button(onClick = {}) { Text("Action") } },
                )
            }
        }
        present()
        pump()
        val outside = root.descendants().filterIsInstance<GtkButtonNode>().first()
        birch_gtk_widget_grab_focus(outside.widget)
        pump()
        assertFalse(state.isFocused)
        val tapNode = root.descendants().filterIsInstance<GtkColumnNode>()
            .single { it.modifier.hasTextFieldTapToFocus }
        val button = tapNode.descendants().filterIsInstance<GtkButtonNode>().single()
        val label = tapNode.descendants().filterIsInstance<GtkTextNode>().single { it.text == "Label" }
        val entry = tapNode.field().widget

        tapNode.widget.clickCenterOf(button.widget)
        pump()
        assertFalse(state.isFocused)
        tapNode.widget.clickCenterOf(label.widget)
        pump()
        assertTrue(state.isFocused)
        assertEquals(1, birch_gtk_widget_contains_focus(entry))

        enabled = false
        pump()
        assertFalse(state.isFocused)
        tapNode.widget.clickCenterOf(label.widget)
        pump()
        assertEquals(0, birch_gtk_widget_contains_focus(entry))
    }

    private fun withMountedFields(block: FieldHarness.() -> Unit) {
        withFields(block)
    }

    private fun <T> withFields(block: FieldHarness.() -> T): T? {
        if (!requireGtkDisplay()) return null
        val harness = FieldHarness()
        try {
            return harness.block()
        } finally {
            harness.close()
        }
    }

    private class FieldHarness {
        val stableRefBaseline = GtkTextFieldNode.activeStableRefs
        private val styleSheets = GtkStyleSheetManager(
            display = birch_gtk_display_get_default(),
            defaultStyles = false,
            initialDeviceTheme = DeviceTheme.Light,
            scopedTokens = false,
        )
        private val context = GtkHostContext(styleSheets = styleSheets, onTreeDirty = {})
        private val factory = TrackingGtkWidgetFactory(GtkWidgetFactory(context))
        private val harness = GtkContractHarness(styleSheets, context, factory)
        private val guards = linkedSetOf<CPointer<GtkWidget>>()
        private var window: CPointer<GtkWidget>? = null
        val root: BirchNode get() = harness.root

        fun setContent(content: @Composable @BirchComposable () -> Unit) {
            harness.setContent(content)
        }

        fun present() {
            val peer = assertNotNull(birch_gtk_window_new())
            window = peer
            val rootWidget = (root as GtkWidgetNode).widget
            birch_gtk_window_set_default_size(peer, 360, 180)
            birch_gtk_window_set_child(peer, rootWidget)
            birch_gtk_window_present(peer)
            pump()
            birch_gtk_widget_allocate_child(rootWidget, 0f, 0f, 360f, 180f, 1f, 1f)
        }

        fun pump() {
            harness.pump(16)
            context.flushPendingUpdates()
            drainGtkLoop()
        }

        fun nativeHeight(widget: CPointer<GtkWidget>, width: Int): Float =
            context.measureGtkWidget(widget, width).height

        fun guard(widget: CPointer<GtkWidget>): CPointer<GtkWidget> {
            if (guards.add(widget)) birch_gtk_object_ref(widget)
            return widget
        }

        fun dispose() {
            window?.let {
                birch_gtk_window_set_child(it, null)
                birch_gtk_window_close(it)
                window = null
            }
            harness.dispose()
            harness.afterDisposeVerify()
        }

        fun close() {
            try {
                dispose()
                assertEquals(stableRefBaseline, GtkTextFieldNode.activeStableRefs)
            } finally {
                guards.forEach { birch_gtk_object_unref(it) }
                factory.releaseGuardsBestEffort()
            }
        }
    }

    private fun BirchNode.descendants(): Sequence<BirchNode> =
        children.asSequence().flatMap { sequenceOf(it) + it.descendants() }

    private fun BirchNode.field(): GtkTextFieldNode = descendants().filterIsInstance<GtkTextFieldNode>().single()

    private fun CPointer<GtkWidget>.entryText(): String = assertNotNull(birch_gtk_entry_get_text(this)).toKString()

    private fun CPointer<GtkWidget>.viewText(): String {
        val nativeText = assertNotNull(birch_gtk_text_view_get_text(this))
        return try {
            nativeText.toKString()
        } finally {
            birch_gtk_text_free(nativeText)
        }
    }

    private fun CPointer<GtkWidget>.selection(): Pair<Int, Int> = memScoped {
        val anchor = alloc<IntVar>()
        val cursor = alloc<IntVar>()
        birch_gtk_editor_get_selection(this@selection, anchor.ptr, cursor.ptr)
        anchor.value to cursor.value
    }

    private fun CPointer<GtkWidget>.clickCenterOf(child: CPointer<GtkWidget>) = memScoped {
        val x = alloc<FloatVar>()
        val y = alloc<FloatVar>()
        val width = alloc<FloatVar>()
        val height = alloc<FloatVar>()
        assertEquals(1, birch_gtk_widget_compute_bounds(child, this@clickCenterOf, x.ptr, y.ptr, width.ptr, height.ptr))
        assertTrue(width.value > 0f && height.value > 0f)
        birch_gtk_widget_emit_click(
            this@clickCenterOf,
            (x.value + width.value / 2f).toDouble(),
            (y.value + height.value / 2f).toDouble(),
        )
    }

    private fun CPointer<GtkWidget>.assertGuardOnly(label: String = "Retired widget") {
        assertNull(birch_gtk_widget_get_parent(this), "$label should have no parent")
        assertEquals(1u, birch_gtk_object_ref_count(this), "$label should have only the test guard reference")
    }
}
