package dev.babananick.birch.core

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import dev.babananick.birch.core.widgets.BasicDialog
import dev.babananick.birch.core.widgets.Button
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

    private fun firstDialog(): BirchNode {
        fun walk(n: BirchNode): BirchNode? {
            if (n.kind == BirchNodeKind.Dialog) return n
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
            assertTrue(h.root.children.none { it.kind == BirchNodeKind.Dialog })
            on = true; h.pumpFrames()
            assertEquals(1, h.root.children.count { it.kind == BirchNodeKind.Dialog })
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
        val leaf = dialog.childAt(0)
        on = false
        h.pumpFrames()

        // Root detachment and descendant cleanup asserted independently.
        assertTrue(dialog !in h.root.children, "dialog must be detached from the root")
        assertEquals(0, dialog.childCount, "dialog's children must be cleared")
        assertEquals(1, dialog.removals)

        // The former child is fully unlinked: no parent, removed exactly once, disposed.
        assertEquals(null, leaf.parent)
        assertEquals(1, leaf.removals)
        assertEquals(1, leaf.recording.disposeCount)
    }

    @Test
    fun buttonInsideOverlayKeepsFreshClickHandlerAcrossRecompositions() {
        val state = OverlayState()
        state.show(OverlayAnimation.None)
        var version by mutableStateOf(0)
        val seen = mutableListOf<Int>()
        h.setContent {
            val v = version
            BasicDialog(state = state, animation = OverlayAnimation.None) {
                Button(onClick = { seen += v }) {
                    Text("action-$v")
                }
            }
        }
        h.pumpFrames()
        fun findButton(node: BirchNode): BirchNode? {
            if (node.kind == BirchNodeKind.Button) return node
            for (child in node.children) findButton(child)?.let { return it }
            return null
        }
        val button = findButton(firstDialog())!!
        assertEquals("action-0", button.childAt(0).text)

        version = 1
        h.pumpFrames()
        version = 2
        h.pumpFrames()
        assertEquals("action-2", button.childAt(0).text)
        assertTrue(button.simulateNativeClick())
        assertEquals(listOf(2), seen)
    }
}
