package dev.babananick.birch.core

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import dev.babananick.birch.core.layout.LayoutConstraints
import dev.babananick.birch.core.layout.LayoutPolicy
import dev.babananick.birch.core.layout.layout
import dev.babananick.birch.core.ui.Modifier
import dev.babananick.birch.core.ui.Orientation
import dev.babananick.birch.core.ui.dp
import dev.babananick.birch.core.ui.elements
import dev.babananick.birch.core.ui.grow
import dev.babananick.birch.core.ui.padding
import dev.babananick.birch.core.ui.scrollable
import dev.babananick.birch.core.ui.size
import dev.babananick.birch.core.widgets.Button
import dev.babananick.birch.core.widgets.Layout
import dev.babananick.birch.core.widgets.ScrollableLayout
import dev.babananick.birch.core.widgets.Text
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/**
 * Custom-layout widget ([dev.babananick.birch.core.widgets.Layout] + [LayoutPolicy]) contracts:
 * node emission, policy propagation, and scroll wrapping.
 */
class CustomLayoutTest {

    @Test
    fun layoutEmitsBirchLayoutNodeWithChildrenInOrder() = runTest {
        val harness = RecompositionBudgetHarness()
        try {
            harness.setContent {
                Layout {
                    Text("a")
                    Text("b")
                }
            }
            harness.pumpFrames()
            val node = harness.root.childAt(0)
            assertEquals(BirchNodeKind.Layout, node.kind)
            assertEquals(listOf("a", "b"), node.children.filter { it.kind == BirchNodeKind.Text }.map { it.text })
            assertEquals(LayoutPolicy.Default, node.layoutPolicy)
        } finally {
            harness.dispose()
        }
    }

    @Test
    fun layoutPropagatesMeasurePolicyAndModifier() = runTest {
        val policy = LayoutPolicy { _, _ -> layout(10f, 10f) }
        val harness = RecompositionBudgetHarness()
        try {
            harness.setContent {
                Layout(
                    modifier = Modifier.padding(4.dp).grow(2f),
                    measurePolicy = policy,
                ) { Text("x") }
            }
            harness.pumpFrames()
            val node = harness.root.childAt(0)
            assertEquals(BirchNodeKind.Layout, node.kind)
            assertEquals(policy, node.layoutPolicy)
            assertTrue(node.modifier.elements().isNotEmpty())
            assertEquals(2f, node.growWeight())
        } finally {
            harness.dispose()
        }
    }

    @Test
    fun scrollableLayoutWrapsCustomNodeInScrollNode() = runTest {
        val harness = RecompositionBudgetHarness()
        try {
            harness.setContent {
                ScrollableLayout(modifier = Modifier.size(100.dp, 100.dp)) { Text("a") }
            }
            harness.pumpFrames()
            val scroll = harness.root.childAt(0)
            assertEquals(BirchNodeKind.Scroll, scroll.kind)
            assertEquals(BirchNodeKind.Layout, scroll.childAt(0).kind)
            // scrollable element itself is consumed by the core wrapper
            assertTrue(scroll.modifier.elements().none { it is dev.babananick.birch.core.ui.ScrollableElement })
        } finally {
            harness.dispose()
        }
    }

    @Test
    fun scrollableModifierOnLayoutWrapsInScrollNode() = runTest {
        val harness = RecompositionBudgetHarness()
        try {
            harness.setContent {
                Layout(modifier = Modifier.scrollable(Orientation.Vertical)) { Text("a") }
            }
            harness.pumpFrames()
            val scroll = harness.root.childAt(0)
            assertEquals(BirchNodeKind.Scroll, scroll.kind)
            assertEquals(BirchNodeKind.Layout, scroll.childAt(0).kind)
        } finally {
            harness.dispose()
        }
    }

    @Test
    fun scrollToggleKeepsButtonTextStateAndClickHandlerAndCleansUpPeers() = runTest {
        val harness = RecompositionBudgetHarness()
        try {
            var scrollable by mutableStateOf(true)
            var tokenCreations = 0
            var clicks = 0
            harness.setContent {
                Layout(
                    modifier = Modifier.size(120.dp, 80.dp).let {
                        if (scrollable) it.scrollable(Orientation.Vertical) else it
                    },
                ) {
                    val token = remember { ++tokenCreations }
                    Button(onClick = { clicks++ }) {
                        Text("label-$token")
                    }
                }
            }
            harness.pumpFrames()

            fun layoutNode(): BirchNode {
                val top = harness.root.childAt(0)
                return if (top.kind == BirchNodeKind.Scroll) top.childAt(0) else top
            }

            fun button(): BirchNode = layoutNode().childAt(0)

            val scrollWrappers = mutableListOf<BirchNode>()
            val initialScroll = harness.root.childAt(0).also { assertEquals(BirchNodeKind.Scroll, it.kind) }
            scrollWrappers += initialScroll
            val initialButton = layoutNode().childAt(0).also { assertEquals(BirchNodeKind.Button, it.kind) }
            val initialText = initialButton.childAt(0).also { assertEquals(BirchNodeKind.Text, it.kind) }
            assertEquals("label-1", initialText.text)
            assertEquals(1, tokenCreations)

            for ((step, enabled) in listOf(false, true, false).withIndex()) {
                scrollable = enabled
                harness.pumpFrames()

                val top = harness.root.childAt(0)
                assertEquals(1, harness.root.childCount)
                if (enabled) {
                    assertEquals(BirchNodeKind.Scroll, top.kind)
                    if (top !== scrollWrappers.last()) scrollWrappers += top
                } else {
                    assertEquals(BirchNodeKind.Layout, top.kind)
                }
                assertEquals(1, layoutNode().childCount)

                val currentButton = button()
                assertFalse(currentButton.recording.isDisposed)
                assertTrue(currentButton.recording.listenersConnected)
                assertEquals(1, currentButton.childCount)
                assertEquals("label-1", currentButton.childAt(0).text)
                assertEquals(1, tokenCreations)
                assertTrue(currentButton.simulateNativeClick())
                assertEquals(step + 1, clicks)
                assertSameButtonNode(initialButton, currentButton)
                assertEquals(initialText, currentButton.childAt(0))
            }

            // Final state (off) has disposed only the retired scroll wrappers; button and label stay live.
            assertEquals(2, scrollWrappers.size)
            scrollWrappers.forEach { wrapper ->
                assertTrue(wrapper.recording.isDisposed)
                assertEquals(1, wrapper.recording.disposeCount)
            }
            assertFalse(initialButton.recording.isDisposed)
            assertFalse(initialText.recording.isDisposed)
            assertEquals(0, initialButton.recording.disposeCount)
            assertEquals(0, initialText.recording.disposeCount)
            assertEquals(3, clicks)

            harness.dispose()
            assertEquals(1, initialButton.recording.disposeCount)
            assertEquals(1, initialText.recording.disposeCount)
            scrollWrappers.forEach { wrapper -> assertEquals(1, wrapper.recording.disposeCount) }
            assertEquals(1, harness.root.recording.disposeCount)
            assertEquals(0, harness.backend.activeNativeHandles)
        } finally {
            harness.dispose()
        }
    }

    private fun assertSameButtonNode(expected: BirchNode, actual: BirchNode) {
        assertTrue(expected === actual, "Button node should be preserved across scrollable toggles")
    }

    @Test
    fun layoutConstraintsNormalizeInvalidAndNanBounds() {
        val inverted = LayoutConstraints(minWidth = 50f, maxWidth = 20f, minHeight = Float.NaN, maxHeight = -5f)
        assertEquals(50f, inverted.minWidth)
        assertEquals(50f, inverted.maxWidth)
        assertEquals(0f, inverted.minHeight)
        assertEquals(0f, inverted.maxHeight)
        assertEquals(50f, inverted.constrainWidth(10f))
        assertEquals(0f, inverted.constrainHeight(Float.NaN))
    }

    @Test
    fun dynamicScrollableTogglePreservesRememberedState() = runTest {
        val harness = RecompositionBudgetHarness()
        try {
            var isScrollable by mutableStateOf(false)
            var counter = 0
            harness.setContent {
                Layout(
                    modifier = Modifier.size(120.dp, 80.dp).let {
                        if (isScrollable) it.scrollable(Orientation.Vertical) else it
                    },
                ) {
                    val token = remember { ++counter }
                    Text("tok-$token")
                }
            }
            harness.pumpFrames()
            assertEquals(1, counter)
            val layout = harness.root.childAt(0).also { assertEquals(BirchNodeKind.Layout, it.kind) }
            assertEquals("tok-1", layout.childAt(0).text)

            isScrollable = true
            harness.pumpFrames()
            val scroll = harness.root.childAt(0).also { assertEquals(BirchNodeKind.Scroll, it.kind) }
            val wrappedLayout = scroll.childAt(0).also { assertEquals(BirchNodeKind.Layout, it.kind) }
            assertEquals(1, counter)
            assertEquals("tok-1", wrappedLayout.childAt(0).text)

            isScrollable = false
            harness.pumpFrames()
            val restoredLayout = harness.root.childAt(0).also { assertEquals(BirchNodeKind.Layout, it.kind) }
            assertEquals(1, counter)
            assertEquals("tok-1", restoredLayout.childAt(0).text)
        } finally {
            harness.dispose()
        }
    }

    @Test
    fun horizontalScrollableLayoutFailsFast() = runTest {
        assertFailsWith<IllegalArgumentException> {
            val bad = RecompositionBudgetHarness()
            try {
                bad.setContent {
                    ScrollableLayout(orientation = Orientation.Horizontal) { Text("x") }
                }
            } finally {
                bad.dispose()
            }
        }
    }
}
