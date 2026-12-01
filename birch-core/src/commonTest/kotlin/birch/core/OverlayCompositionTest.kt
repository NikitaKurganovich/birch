package birch.core

import birch.core.widgets.AlertDialog
import birch.core.widgets.BasicBottomSheet
import birch.core.widgets.BasicDialog
import birch.core.widgets.BasicPopup
import birch.core.widgets.BottomSheet
import birch.core.widgets.BottomSheetDetent
import birch.core.widgets.BottomSheetState
import birch.core.widgets.OverlayAnimation
import birch.core.widgets.OverlayState
import birch.core.widgets.Popup
import birch.core.widgets.Text
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class OverlayCompositionTest {
    private val h = RecompositionBudgetHarness()

    @AfterTest fun tearDown() = h.dispose()

    private fun findOverlays(node: BirchNode): List<BirchOverlayNode> {
        val out = mutableListOf<BirchOverlayNode>()
        fun walk(n: BirchNode) {
            if (n is BirchOverlayNode) out += n
            n.children.forEach(::walk)
        }
        walk(node)
        return out
    }

    @Test
    fun basicDialogEmitsBirchDialogNodeWithProps() {
        val state = OverlayState()
        state.show(OverlayAnimation.None)
        h.setContent {
            BasicDialog(state = state, animation = OverlayAnimation.None) { Text("hi") }
        }
        h.pumpFrames()
        val dialogs = findOverlays(h.root).filterIsInstance<BirchDialogNode>()
        assertEquals(1, dialogs.size)
        assertTrue(dialogs.single().presented)
        assertEquals(1f, dialogs.single().animationProgress)
        assertEquals(1, dialogs.single().children.size)
    }

    @Test
    fun alertDialogRendersSlots() {
        val state = OverlayState()
        state.show(OverlayAnimation.None)
        h.setContent {
            AlertDialog(
                state = state,
                animation = OverlayAnimation.None,
                title = { Text("Title") },
                text = { Text("Body") },
                dismissButton = { Text("Cancel") },
                confirmButton = { Text("OK") },
            )
        }
        h.pumpFrames()
        val dialog = findOverlays(h.root).filterIsInstance<BirchDialogNode>().single()
        // slotted content produces a column subtree inside the dialog
        assertTrue(dialog.children.isNotEmpty())
    }

    @Test
    fun basicBottomSheetEmitsBirchBottomSheetNode() {
        val state = BottomSheetState(initialDetent = BottomSheetDetent.Half)
        state.show(OverlayAnimation.None)
        h.setContent {
            BasicBottomSheet(state = state, animation = OverlayAnimation.None) { Text("sheet") }
        }
        h.pumpFrames()
        val sheet = findOverlays(h.root).filterIsInstance<BirchBottomSheetNode>().single()
        assertEquals(BottomSheetDetent.Half, sheet.detent)
    }

    @Test
    fun slottedBottomSheetEmitsSheetNode() {
        val state = BottomSheetState()
        state.show(OverlayAnimation.None)
        h.setContent {
            BottomSheet(state = state, animation = OverlayAnimation.None, header = { Text("h") }) { Text("c") }
        }
        h.pumpFrames()
        assertEquals(1, findOverlays(h.root).filterIsInstance<BirchBottomSheetNode>().size)
    }

    @Test
    fun basicPopupEmitsBirchPopupNode() {
        val state = OverlayState()
        state.show(OverlayAnimation.None)
        h.setContent { BasicPopup(state = state, animation = OverlayAnimation.None) { Text("p") } }
        h.pumpFrames()
        assertEquals(1, findOverlays(h.root).filterIsInstance<BirchPopupNode>().size)
    }

    @Test
    fun slottedPopupEmitsPopupNode() {
        val state = OverlayState()
        state.show(OverlayAnimation.None)
        h.setContent { Popup(state = state, animation = OverlayAnimation.None) { Text("p") } }
        h.pumpFrames()
        assertEquals(1, findOverlays(h.root).filterIsInstance<BirchPopupNode>().size)
    }

    @Test
    fun hiddenOverlayNotMounted() {
        val state = OverlayState() // hidden
        h.setContent { BasicDialog(state = state, animation = OverlayAnimation.None) { Text("x") } }
        h.pumpFrames()
        assertTrue(findOverlays(h.root).isEmpty())
    }
}
