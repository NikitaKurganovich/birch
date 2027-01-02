package dev.babananick.birch.core

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import dev.babananick.birch.core.ui.Alignment
import dev.babananick.birch.core.ui.Arrangement
import dev.babananick.birch.core.ui.Dp
import dev.babananick.birch.core.ui.dp
import dev.babananick.birch.core.widgets.FlowColumn
import dev.babananick.birch.core.widgets.FlowRow
import dev.babananick.birch.core.widgets.Text
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * FlowRow / FlowColumn widget contracts: node type, child insertion order,
 * property propagation, dynamic mutation index integrity, and disposal.
 */
class FlowWidgetTest {

    @Test
    fun flowRowEmitsFlowRowNodeWithChildrenInOrder() = runTest {
        val harness = RecompositionBudgetHarness()
        try {
            harness.setContent {
                FlowRow(arrangement = Arrangement.spacedBy(8.dp), crossAxisSpacing = 4.dp) {
                    Text("a")
                    Text("b")
                    Text("c")
                }
            }
            harness.pumpFrames()
            val node = harness.root.childAt(0)
            assertEquals(BirchNodeKind.FlowRow, node.kind)
            assertTrue(node.kind.isFlow && node.kind.isStack)
            assertEquals(Arrangement.spacedBy(8.dp), node.arrangement)
            assertEquals(4f, node.crossAxisSpacing.value)
            assertEquals(listOf("a", "b", "c"), node.children.filter { it.kind == BirchNodeKind.Text }.map { it.text })
        } finally {
            harness.dispose()
        }
    }

    @Test
    fun flowColumnEmitsFlowColumnNodeWithChildrenInOrder() = runTest {
        val harness = RecompositionBudgetHarness()
        try {
            harness.setContent {
                FlowColumn(alignment = Alignment.Center, crossAxisSpacing = 6.dp) {
                    Text("a")
                    Text("b")
                }
            }
            harness.pumpFrames()
            val node = harness.root.childAt(0)
            assertEquals(BirchNodeKind.FlowColumn, node.kind)
            assertTrue(node.kind.isFlow && node.kind.isStack)
            assertEquals(Alignment.Center, node.alignment)
            assertEquals(6f, node.crossAxisSpacing.value)
            assertEquals(listOf("a", "b"), node.children.filter { it.kind == BirchNodeKind.Text }.map { it.text })
        } finally {
            harness.dispose()
        }
    }

    @Test
    fun dynamicMutationKeepsChildOrderAndCountStable() = runTest {
        val harness = RecompositionBudgetHarness()
        try {
            var items by mutableStateOf(listOf("a", "b", "c", "d"))
            harness.setContent {
                FlowRow {
                    items.forEach { Text(it) }
                }
            }
            harness.pumpFrames()
            val node = harness.root.childAt(0)
            assertEquals(BirchNodeKind.FlowRow, node.kind)
            assertEquals(4, node.childCount)

            // Reorder, insert in middle, remove from start/middle/end.
            items = listOf("d", "b", "x", "a", "c")
            harness.pumpFrames()
            assertEquals(listOf("d", "b", "x", "a", "c"), node.children.filter { it.kind == BirchNodeKind.Text }.map { it.text })
            assertEquals(5, node.childCount)

            items = listOf("x", "c")
            harness.pumpFrames()
            assertEquals(listOf("x", "c"), node.children.filter { it.kind == BirchNodeKind.Text }.map { it.text })
            assertEquals(2, node.childCount)
        } finally {
            harness.dispose()
        }
    }

    @Test
    fun conditionalToggleKeepsChildCountsStable() = runTest {
        val harness = RecompositionBudgetHarness()
        try {
            var show by mutableStateOf(true)
            harness.setContent {
                FlowColumn {
                    Text("always")
                    if (show) Text("sometimes")
                }
            }
            harness.pumpFrames()
            val node = harness.root.childAt(0).also { assertEquals(BirchNodeKind.FlowColumn, it.kind) }
            repeat(5) {
                show = !show
                harness.pumpFrames()
                val expected = if (show) 2 else 1
                assertEquals(expected, node.childCount)
            }
        } finally {
            harness.dispose()
        }
    }

    @Test
    fun crossAxisSpacingPropUpdatePropagates() = runTest {
        val harness = RecompositionBudgetHarness()
        try {
            var spacing by mutableStateOf(Dp.Zero)
            harness.setContent { FlowRow(crossAxisSpacing = spacing) { Text("a") } }
            harness.pumpFrames()
            val node = harness.root.childAt(0).also { assertEquals(BirchNodeKind.FlowRow, it.kind) }
            assertEquals(0f, node.crossAxisSpacing.value)
            spacing = 12.dp
            harness.pumpFrames()
            assertEquals(12f, node.crossAxisSpacing.value)
        } finally {
            harness.dispose()
        }
    }

    @Test
    fun unmountDisposesSubtreeOnce() = runTest {
        val harness = RecompositionBudgetHarness()
        try {
            var show by mutableStateOf(true)
            harness.setContent {
                if (show) {
                    FlowRow {
                        Text("child")
                        FlowColumn { Text("nested") }
                    }
                }
            }
            harness.pumpFrames()
            val node = harness.root.childAt(0).also { assertEquals(BirchNodeKind.FlowRow, it.kind) }
            show = false
            harness.pumpFrames()
            assertEquals(0, harness.root.childCount)
            // Disposal hook ran exactly once for the removed subtree root.
            assertEquals(1, node.removals)
        } finally {
            harness.dispose()
        }
    }

    @Test
    fun emptyFlowContainersAreLegal() = runTest {
        val harness = RecompositionBudgetHarness()
        try {
            harness.setContent {
                FlowRow {}
                FlowColumn {}
            }
            harness.pumpFrames()
            assertEquals(BirchNodeKind.FlowRow, harness.root.childAt(0).kind)
            assertEquals(BirchNodeKind.FlowColumn, harness.root.childAt(1).kind)
            assertEquals(0, harness.root.childAt(0).childCount)
            assertEquals(0, harness.root.childAt(1).childCount)
        } finally {
            harness.dispose()
        }
    }

    @Test
    fun extremeCrossAxisSpacingDoesNotCrash() = runTest {
        val harness = RecompositionBudgetHarness()
        try {
            harness.setContent {
                FlowRow(crossAxisSpacing = Float.MAX_VALUE.dp) { repeat(3) { Text("x".repeat(10_000)) } }
            }
            harness.pumpFrames()
            val node = harness.root.childAt(0).also { assertEquals(BirchNodeKind.FlowRow, it.kind) }
            assertTrue(node.crossAxisSpacing.value == Float.MAX_VALUE)
            assertEquals(3, node.childCount)
        } finally {
            harness.dispose()
        }
    }
}
