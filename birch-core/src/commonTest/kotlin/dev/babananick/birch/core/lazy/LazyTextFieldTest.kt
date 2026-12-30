package dev.babananick.birch.core.lazy

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import dev.babananick.birch.core.BirchNode
import dev.babananick.birch.core.RecompositionBudgetHarness
import dev.babananick.birch.core.RecordingLazyListFake
import dev.babananick.birch.core.RecordingTextFake
import dev.babananick.birch.core.RecordingTextFieldFake
import dev.babananick.birch.core.widgets.BasicTextField
import dev.babananick.birch.core.widgets.ImeAction
import dev.babananick.birch.core.widgets.KeyboardActions
import dev.babananick.birch.core.widgets.OutlinedTextField
import dev.babananick.birch.core.widgets.Text
import dev.babananick.birch.core.widgets.TextField
import dev.babananick.birch.core.widgets.TextFieldState
import dev.babananick.birch.core.widgets.TextRange
import dev.babananick.birch.core.widgets.rememberTextFieldState
import kotlinx.coroutines.test.runTest
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertSame
import kotlin.test.assertTrue

class LazyTextFieldTest {
    private val h = RecompositionBudgetHarness()

    @AfterTest
    fun tearDown() = h.dispose()

    @Test
    fun lazyBasicFieldsDetachFocusAndListenersAndReuseThePeerWithTheNewState() = runTest {
        verifyRowLifecycle(FieldVariant.Basic)
    }

    @Test
    fun lazyFilledFieldsDetachFocusAndListenersAndReuseThePeerWithTheNewState() = runTest {
        verifyRowLifecycle(FieldVariant.Filled)
    }

    @Test
    fun lazyOutlinedFieldsDetachFocusAndListenersAndReuseThePeerWithTheNewState() = runTest {
        verifyRowLifecycle(FieldVariant.Outlined)
    }

    private fun verifyRowLifecycle(variant: FieldVariant) {
        val states = List(10) { TextFieldState("Row $it") }
        var rowOrder by mutableStateOf(states.indices.toList())
        var showSupport by mutableStateOf(true)
        val completedRows = mutableListOf<Int>()
        h.setContent {
            LazyColumn {
                items(rowOrder, key = { "row-$it" }) { index ->
                    val actions = KeyboardActions(onDone = { completedRows += index })
                    when (variant) {
                        FieldVariant.Basic -> BasicTextField(states[index], keyboardActions = actions)
                        FieldVariant.Filled -> TextField(
                            states[index],
                            keyboardActions = actions,
                            supportingText = if (showSupport && index == 0) ({ Text("Support $index") }) else null,
                        )
                        FieldVariant.Outlined -> OutlinedTextField(
                            states[index],
                            keyboardActions = actions,
                            supportingText = if (showSupport && index == 0) ({ Text("Support $index") }) else null,
                        )
                    }
                }
            }
        }
        val list = h.root.children.single() as RecordingLazyListFake
        val slots = list.slotManager
        list.bindWindow(0..0)
        val firstSlot = slots.activeSlotsInOrder().single()
        val field = firstSlot.root.field()
        val support = firstSlot.root.descendants().filterIsInstance<RecordingTextFake>().singleOrNull()
        if (variant != FieldVariant.Basic) {
            assertEquals("Support 0", support?.text)
            showSupport = false
            h.pumpFrames()
            assertEquals(1, support?.disposeCount)
            assertSame(field, firstSlot.root.field())
        }
        states[0].requestFocus()
        h.pumpFrames()
        assertEquals(1, field.requestFocusVersion)
        field.simulateNativeFocus(true)
        assertTrue(states[0].isFocused)
        assertEquals(true, field.onImeAction?.invoke(ImeAction.Done))

        list.bindWindow(IntRange.EMPTY)
        assertEquals(0, slots.activeSlotCount)
        assertEquals(1, slots.pooledSlotCount)
        assertFalse(states[0].isFocused)
        assertFalse(field.listenersConnected)
        assertEquals(0, field.disposeCount)
        field.simulateNativeFocus(true)
        assertFalse(states[0].isFocused)

        list.bindWindow(1..1)
        val reused = slots.activeSlotsInOrder().single()
        assertEquals("row-1", reused.key)
        assertSame(firstSlot.root, reused.root)
        assertSame(field, reused.root.field())
        assertEquals(1, slots.reusedSlotsCount)
        assertEquals("Row 1", field.value)
        assertEquals(0, field.requestFocusVersion)
        assertTrue(field.listenersConnected)
        states[1].requestFocus()
        h.pumpFrames()
        assertEquals(1, field.requestFocusVersion)
        field.simulateNativeFocus(true)
        assertFalse(states[0].isFocused)
        assertTrue(states[1].isFocused)
        field.onValueChange("Updated row 1")
        h.pumpFrames()
        assertEquals("Updated row 1", field.value)
        assertEquals("Updated row 1", states[1].text)
        assertEquals("Row 0", states[0].text)
        assertEquals(true, field.onImeAction?.invoke(ImeAction.Done))
        assertEquals(listOf(0, 1), completedRows)

        // Nine rows of the same content type exceed the eight-slot reuse pool.
        list.bindWindow(1..9)
        val fields = slots.activeSlotsInOrder().map { it.root.field() }
        rowOrder = listOf(0, 2, 1) + (3..9)
        h.pumpFrames()
        list.bindWindow(1..9)
        assertEquals(listOf("row-2", "row-1") + (3..9).map { "row-$it" }, slots.activeSlotsInOrder().map { it.key })
        assertEquals(listOf(fields[1], field) + fields.drop(2), slots.activeSlotsInOrder().map { it.root.field() })
        val evicted = fields.last()
        evicted.simulateNativeFocus(true)
        assertTrue(states[9].isFocused)
        list.bindWindow(IntRange.EMPTY)
        assertEquals(0, slots.activeSlotCount)
        assertEquals(8, slots.pooledSlotCount)
        assertEquals(1, slots.disposedSlotsCount)
        assertEquals(1, evicted.disposeCount)
        assertNull(evicted.onFocusChanged)
        assertFalse(states[1].isFocused)
        assertFalse(states[9].isFocused)
        assertTrue(fields.none { it.listenersConnected })

        h.dispose()
        assertEquals(0, slots.pooledSlotCount)
        assertEquals(slots.createdSlotsCount, slots.disposedSlotsCount)
        for (released in fields) {
            assertEquals(1, released.disposeCount)
            released.dispose()
            assertEquals(1, released.disposeCount)
        }
        assertEquals(0, h.backend.activeNativeHandles)
    }

    private enum class FieldVariant { Basic, Filled, Outlined }

    private fun BirchNode.descendants(): Sequence<BirchNode> =
        children.asSequence().flatMap { sequenceOf(it) + it.descendants() }

    private fun BirchNode.field(): RecordingTextFieldFake =
        descendants().filterIsInstance<RecordingTextFieldFake>().single()

    @Test
    fun rememberedInitialValuesAreOnlyAppliedOnFirstComposition() = runTest {
        var initialText by mutableStateOf("initial")
        var initialSelection by mutableStateOf(TextRange(1))
        h.setContent {
            val state = rememberTextFieldState(initialText, initialSelection)
            BasicTextField(state)
        }
        val field = h.root.children.single() as RecordingTextFieldFake
        assertEquals("initial", field.value)
        assertEquals(TextRange(1), field.selection)
        field.onValueChange("edited")
        initialText = "new initial"
        initialSelection = TextRange(0)
        h.pumpFrames()

        assertSame(field, h.root.children.single())
        assertEquals("edited", field.value)
        assertEquals(TextRange(1), field.selection)
    }
}
