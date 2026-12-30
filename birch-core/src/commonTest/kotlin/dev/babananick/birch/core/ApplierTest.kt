package dev.babananick.birch.core

import androidx.compose.runtime.Composition
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.Recomposer
import androidx.compose.runtime.ReusableComposeNode
import dev.babananick.birch.core.ui.dp
import kotlin.coroutines.EmptyCoroutineContext
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertFailsWith
import kotlin.test.assertNull
import kotlin.test.assertSame
import kotlin.test.assertTrue

class ApplierTest {

    /** Exposes the protected [BirchApplier.current] setter for direct tree building. */
    private class TestableApplier(root: BirchRootNode) : BirchApplier(root) {
        fun setCurrent(node: BirchNode) {
            current = node
        }
    }

    @Test
    fun clearOutsideApplyReleasesSubtreeAfterDisposeEffectThrows() {
        val root = BirchRootNode()
        val applier = BirchApplier(root)
        val recomposer = Recomposer(EmptyCoroutineContext)
        val composition = Composition(applier, recomposer)
        val branch = object : BirchContainerNode() {}
        val leaf = TestTextNode()
        val failure = IllegalStateException("effect cleanup failed")
        try {
            composition.setContent {
                ReusableComposeNode<BirchNode, BirchApplier>(factory = { branch }, update = {}) {
                    ReusableComposeNode<BirchNode, BirchApplier>(factory = { leaf }, update = {})
                }
                DisposableEffect(Unit) { onDispose { throw failure } }
            }
            assertSame(failure, assertFailsWith<IllegalStateException> { composition.dispose() })
            assertEquals(0, root.childCount)
            assertEquals(0, branch.removals)
            assertEquals(0, leaf.removals)

            // LinkedBirchComposition clears its applier in the dispose finally block.
            applier.clear()
            applier.clear()
            assertEquals(1, branch.removals)
            assertEquals(1, leaf.removals)
        } finally {
            applier.clear()
            recomposer.cancel()
        }
    }

    @Test
    fun releaseUnlinksLastChildAndCleansSubtreeWhenRemovalHookThrows() {
        val unlinkFailure = IllegalStateException("parent removal failed")
        val leafFailure = IllegalStateException("leaf cleanup failed")
        val parent = object : BirchContainerNode() {
            override fun onChildrenRemoved(index: Int, count: Int) {
                assertEquals(1, index)
                assertEquals(1, count)
                throw unlinkFailure
            }
        }
        val sibling = TestTextNode()
        val branch = object : BirchContainerNode() {}
        val leaf = object : BirchNode() {
            override fun onRemoved() = throw leafFailure
        }
        parent.insertChildAt(0, sibling)
        parent.insertChildAt(1, branch)
        branch.insertChildAt(0, leaf)

        assertSame(unlinkFailure, assertFailsWith<IllegalStateException> { branch.onRelease() })
        assertEquals(listOf(leafFailure), unlinkFailure.suppressedExceptions)
        assertSame(sibling, parent.childAt(0))
        assertEquals(1, parent.childCount)
        assertNull(branch.parent)
        assertNull(leaf.parent)
        branch.onRelease()
        assertEquals(1, branch.removals)
        assertEquals(1, leaf.removals)
    }

    @Test
    fun detachedBranchMigratesToNewApplierBeforeItsParentIsInserted() {
        val original = BirchRootNode()
        val first = BirchApplier(original)
        val branch = TestColumnNode()
        val leaf = TestTextNode()
        branch.insertChildAt(0, leaf)
        first.insertBottomUp(0, branch)
        first.onBeginChanges()
        first.remove(0, 1)
        first.onEndChanges()
        assertNull(leaf.applier)

        val root = BirchRootNode()
        val second = BirchApplier(root)
        val outer = TestColumnNode()
        second.onBeginChanges()
        second.down(outer)
        second.down(branch)
        assertSame(second, leaf.applier)
        assertFalse(leaf.isAttached)
        second.up()
        second.insertBottomUp(0, branch)
        second.up()
        second.insertBottomUp(0, outer)
        second.onEndChanges()
        first.clear()
        assertTrue(leaf.isAttached)
        assertSame(leaf, root.childAt(0).childAt(0).childAt(0))
        assertEquals(0, leaf.removals)
        second.clear()
        second.clear()
        assertEquals(1, leaf.removals)
        assertEquals(1, branch.removals)
        assertNull(leaf.applier)
    }

    @Test
    fun insertBottomUpBuildsTree() {
        val root = TestRootNode()
        val applier = TestableApplier(root)

        val container = TestColumnNode()
        applier.insertTopDown(0, container)
        applier.setCurrent(container)
        val leaf = TestTextNode()
        applier.insertTopDown(0, leaf)
        assertEquals(0, root.childCount)
        assertEquals(0, container.childCount)

        applier.setCurrent(container)
        applier.insertBottomUp(0, leaf)
        applier.setCurrent(root)
        applier.insertBottomUp(0, container)

        assertEquals(1, root.childCount)
        assertEquals(container, root.childAt(0))
        assertEquals(1, container.childCount)
        assertEquals(leaf, container.childAt(0))
    }

    @Test
    fun removeAndMoveRespectIndices() {
        val root = TestRootNode()
        val applier = TestableApplier(root)

        val a = TestTextNode()
        val b = TestTextNode()
        val c = TestTextNode()
        applier.insertBottomUp(0, a)
        applier.insertBottomUp(1, b)
        applier.insertBottomUp(2, c)
        assertEquals(listOf<BirchNode>(a, b, c), root.children.toList())

        // Applier.move uses pre-removal `to`: move b (index 1) after c (pre-removal index 3): [a, c, b]
        applier.move(1, 3, 1)
        assertEquals(listOf<BirchNode>(a, c, b), root.children.toList())

        // Move a (index 0) to end (pre-removal index 3): [c, b, a]
        applier.move(0, 3, 1)
        assertEquals(listOf<BirchNode>(c, b, a), root.children.toList())

        // Move a (index 2) back to front (pre-removal index 0): [a, c, b]
        applier.move(2, 0, 1)
        assertEquals(listOf<BirchNode>(a, c, b), root.children.toList())

        // Remove two from the front: [b]
        applier.remove(0, 2)
        assertEquals(listOf<BirchNode>(b), root.children.toList())
        assertNull(a.parent)
        assertNull(c.parent)
    }

    @Test
    fun containerHooksFire() {
        val container = RecordingColumnNode()
        val child = RecordingColumnNode()

        container.insertChildForTest(0, child)
        assertTrue("insert@0" in container.log)
        assertTrue("inserted" in child.log)

        container.removeChildrenForTest(0, 1)
        assertTrue("remove@0:1" in container.log)
        assertTrue("removed" in child.log)
        assertNull(child.parent)

        container.arrangement = dev.babananick.birch.core.ui.Arrangement.spacedBy(4.dp)
        assertTrue("updated" in container.log)
    }

    @Test
    fun clearFiresRemovedOnDescendants() {
        val root = RecordingColumnNode()
        val child = RecordingColumnNode()
        val grandchild = RecordingColumnNode()

        root.insertChildForTest(0, child)
        child.insertChildForTest(0, grandchild)
        assertEquals(1, root.childCount)
        assertEquals(1, child.childCount)

        root.clearForTest()
        assertEquals(0, root.childCount)
        assertNull(child.parent)
        assertNull(grandchild.parent)
        assertTrue("remove@0:1" in root.log)
        assertTrue("removed" in child.log)
        assertTrue("removed" in grandchild.log)
        assertEquals(1, child.removals)
        assertEquals(1, grandchild.removals)
    }

    @Test
    fun insertTopDownIsNoOpAndMultiItemMovesPreserveOrder() {
        val root = TestRootNode()
        val applier = TestableApplier(root)

        val a = TestTextNode().apply { text = "A" }
        val b = TestTextNode().apply { text = "B" }
        val c = TestTextNode().apply { text = "C" }
        val d = TestTextNode().apply { text = "D" }

        // insertTopDown must be a no-op; insertBottomUp performs the attachment.
        applier.insertTopDown(0, a)
        assertEquals(0, root.childCount)
        applier.insertBottomUp(0, a)
        applier.insertBottomUp(1, b)
        applier.insertBottomUp(2, c)
        applier.insertBottomUp(3, d)
        assertEquals(listOf<BirchNode>(a, b, c, d), root.children.toList())

        // Multi-item forward move: move [A, B] (0..1) past [C, D] (pre-removal index 4) -> [C, D, A, B]
        applier.move(0, 4, 2)
        assertEquals(listOf<BirchNode>(c, d, a, b), root.children.toList())

        // Multi-item backward move: move [A, B] (2..3) to front (index 0) -> [A, B, C, D]
        applier.move(2, 0, 2)
        assertEquals(listOf<BirchNode>(a, b, c, d), root.children.toList())

        // Remove middle range [B, C] -> [A, D]
        applier.remove(1, 2)
        assertEquals(listOf<BirchNode>(a, d), root.children.toList())
        assertNull(b.parent)
        assertNull(c.parent)
        assertEquals(1, b.removals)
        assertEquals(1, c.removals)
    }

    @Test
    fun onClearDisposesSubtreeBottomUp() {
        val backend = RecordingFakeBackend()
        val root = RecordingRootFake(backend)
        val applier = TestableApplier(root)

        val parentCol = RecordingColumnFake(backend)
        val childRow = RecordingRowFake(backend)
        val leafText = RecordingTextFake(backend)

        applier.setCurrent(childRow)
        applier.insertBottomUp(0, leafText)
        applier.setCurrent(parentCol)
        applier.insertBottomUp(0, childRow)
        applier.setCurrent(root)
        applier.insertBottomUp(0, parentCol)

        applier.clear()
        assertEquals(0, root.childCount)
        assertEquals(listOf(leafText.tag, childRow.tag, parentCol.tag), backend.disposalOrder)
        assertEquals(1, leafText.disposeCount)
        assertEquals(1, childRow.disposeCount)
        assertEquals(1, parentCol.disposeCount)

        root.dispose()
        assertEquals(0, backend.activeNativeHandles)
    }

    @Test
    fun treeMutationInvariantsRejectDoubleInsertAndInvalidMoves() {
        val root = RecordingColumnNode()
        val other = RecordingColumnNode()
        val a = RecordingColumnNode()
        val b = RecordingColumnNode()
        val c = RecordingColumnNode()

        root.insertChildForTest(0, a)
        root.insertChildForTest(1, b)
        root.insertChildForTest(2, c)

        // Double-insert into another parent or same parent must fail fast.
        kotlin.test.assertFailsWith<IllegalArgumentException> {
            other.insertChildForTest(0, a)
        }
        kotlin.test.assertFailsWith<IllegalArgumentException> {
            root.insertChildForTest(0, a)
        }
        // Self-insert must fail fast.
        kotlin.test.assertFailsWith<IllegalArgumentException> {
            root.insertChildForTest(0, root)
        }

        // No-op forward move (from=0, to=2, count=2 -> dest == 0) must not mutate or emit hook.
        root.log.clear()
        root.moveChildren(from = 0, to = 2, count = 2)
        assertEquals(listOf<BirchNode>(a, b, c), root.children.toList())
        assertEquals(0, a.childMoves)
        assertEquals(0, b.childMoves)
        assertTrue(root.log.none { it.startsWith("move@") })

        // Single-item same-index move (from == to) must be a validated no-op.
        root.log.clear()
        root.moveChildren(from = 1, to = 1, count = 1)
        assertEquals(listOf<BirchNode>(a, b, c), root.children.toList())
        assertEquals(0, a.childMoves)
        assertEquals(0, b.childMoves)
        assertEquals(0, c.childMoves)
        assertTrue(root.log.none { it.startsWith("move@") }, "unexpected log: ${root.log}")

        // Range move with from == to must also be a validated no-op.
        root.moveChildren(from = 0, to = 0, count = 2)
        assertEquals(listOf<BirchNode>(a, b, c), root.children.toList())
        assertEquals(0, a.childMoves)
        assertEquals(0, b.childMoves)
        assertEquals(0, c.childMoves)
        assertTrue(root.log.none { it.startsWith("move@") }, "unexpected log: ${root.log}")

        // Move range immediately after itself (to == from + count, dest == from) stays a no-op.
        root.moveChildren(from = 1, to = 2, count = 1)
        root.moveChildren(from = 0, to = 2, count = 2)
        assertEquals(listOf<BirchNode>(a, b, c), root.children.toList())
        assertEquals(0, a.childMoves)
        assertEquals(0, b.childMoves)
        assertEquals(0, c.childMoves)
        assertTrue(root.log.none { it.startsWith("move@") }, "unexpected log: ${root.log}")

        // Applier.move also treats matching pre-removal from/to as a no-op.
        val appliedRoot = TestRootNode()
        val applier = TestableApplier(appliedRoot)
        val na = TestTextNode()
        val nb = TestTextNode()
        applier.insertBottomUp(0, na)
        applier.insertBottomUp(1, nb)
        applier.move(0, 0, 1)
        applier.move(1, 1, 1)
        assertEquals(listOf<BirchNode>(na, nb), appliedRoot.children.toList())

        // Overlapping move (from=0, to=1, count=2) must fail fast without corrupting children.
        kotlin.test.assertFailsWith<IllegalArgumentException> {
            root.moveChildren(from = 0, to = 1, count = 2)
        }
        assertEquals(listOf<BirchNode>(a, b, c), root.children.toList())

        // Negative counts must fail fast.
        kotlin.test.assertFailsWith<IllegalArgumentException> {
            root.moveChildren(from = 0, to = 1, count = -1)
        }
        kotlin.test.assertFailsWith<IllegalArgumentException> {
            root.removeChildrenForTest(index = 0, count = -1)
        }
    }

    @Test
    fun removeDetachesParentListBeforeNotifyingContainerAndDisposingSubtreeBottomUp() {
        val events = mutableListOf<String>()
        lateinit var parent: BirchColumnNode
        parent = object : BirchColumnNode() {
            override fun onChildrenRemoved(index: Int, count: Int) {
                // Parent children must already reflect removal, while removed children are not yet disposed.
                events += "parent.onChildrenRemoved($index,$count,remaining=${children.size})"
            }
        }
        val child = object : BirchColumnNode() {
            override fun onRemoved() {
                events += "child.onRemoved"
            }
        }
        val grandChild = object : BirchTextNode() {
            override fun onRemoved() {
                events += "grandChild.onRemoved"
            }
        }

        parent.insertChildForTest(0, child)
        child.insertChildForTest(0, grandChild)
        parent.removeChildrenForTest(0, 1)

        assertEquals(
            listOf(
                "parent.onChildrenRemoved(0,1,remaining=0)",
                "grandChild.onRemoved",
                "child.onRemoved",
            ),
            events,
        )
        assertEquals(0, parent.childCount)
        assertEquals(0, child.childCount)
        assertNull(child.parent)
        assertNull(grandChild.parent)
    }
}

// Small bridges to the internal node mutators used by the applier.
internal fun BirchNode.insertChildForTest(index: Int, child: BirchNode) = insertChildAt(index, child)
internal fun BirchNode.removeChildrenForTest(index: Int, count: Int) = removeChildrenAt(index, count)
internal fun BirchNode.clearForTest() = clearChildren()
internal fun BirchNode.testLog(): List<String> = (this as RecordingColumnNode).log
