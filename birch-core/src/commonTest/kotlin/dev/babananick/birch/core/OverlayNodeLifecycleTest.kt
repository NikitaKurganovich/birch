package dev.babananick.birch.core

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import dev.babananick.birch.core.widgets.BasicDialog
import dev.babananick.birch.core.widgets.OverlayAnimation
import dev.babananick.birch.core.widgets.OverlayDismissReason
import dev.babananick.birch.core.widgets.OverlayState
import dev.babananick.birch.core.widgets.Text
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class OverlayNodeLifecycleTest {
    private val h = RecompositionBudgetHarness()

    @AfterTest fun tearDown() = h.dispose()

    private fun firstDialog(): BirchDialogNode {
        fun walk(n: BirchNode): BirchDialogNode? {
            if (n is BirchDialogNode) return n
            n.children.forEach { walk(it)?.let { d -> return d } }
            return null
        }
        return walk(h.root)!!
    }

    @Test
    fun recomposeUpdatesOnDismissRequestNoStaleClosure() {
        val state = OverlayState()
        state.show(OverlayAnimation.None)
        var version by mutableStateOf(0)
        val seen = mutableListOf<Pair<Int, OverlayDismissReason>>()
        h.setContent {
            val v = version
            BasicDialog(
                state = state,
                animation = OverlayAnimation.None,
                onDismissRequest = { reason -> seen += v to reason },
            ) { Text("x") }
        }
        h.pumpFrames()
        version = 1
        h.pumpFrames()
        version = 2
        h.pumpFrames()
        val dialog = firstDialog()
        dialog.onDismissRequest?.invoke(OverlayDismissReason.OutsideClick)
        assertEquals(listOf(2 to OverlayDismissReason.OutsideClick), seen)
    }

    @Test
    fun conditionalToggleFiveCyclesNoChildDrift() {
        val state = OverlayState()
        state.show(OverlayAnimation.None)
        var on by mutableStateOf(true)
        h.setContent {
            if (on) {
                BasicDialog(state = state, animation = OverlayAnimation.None) { Text("A") }
            } else {
                Text("B")
            }
        }
        h.pumpFrames()
        repeat(5) {
            on = false; h.pumpFrames()
            assertTrue(h.root.children.none { it is BirchDialogNode })
            on = true; h.pumpFrames()
            assertEquals(1, h.root.children.count { it is BirchDialogNode })
        }
    }

    @Test
    fun overlayChildrenAreRemovedOnUnmount() {
        val state = OverlayState()
        state.show(OverlayAnimation.None)
        var on by mutableStateOf(true)
        h.setContent {
            if (on) BasicDialog(state = state, animation = OverlayAnimation.None) { Text("leaf") }
        }
        h.pumpFrames()
        val dialog = firstDialog()
        assertEquals(1, dialog.children.size)
        on = false
        h.pumpFrames()
        assertTrue(dialog.children.isEmpty() || dialog !in h.root.children)
    }
}
