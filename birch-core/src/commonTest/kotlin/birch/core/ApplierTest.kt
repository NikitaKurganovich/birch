package birch.core

import birch.core.ui.dp
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

class ApplierTest {

    /** Exposes the protected [BirchApplier.current] setter for direct tree building. */
    private class TestableApplier(root: BirchRootNode) : BirchApplier(root) {
        fun setCurrent(node: BirchNode) {
            current = node
        }
    }

    @Test
    fun insertTopDownBuildsTree() {
        val root = TestRootNode()
        val applier = TestableApplier(root)

        val container = TestColumnNode()
        applier.insertTopDown(0, container)
        applier.setCurrent(container)
        val leaf = TestTextNode()
        applier.insertTopDown(0, leaf)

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
        applier.insertTopDown(0, a)
        applier.insertTopDown(1, b)
        applier.insertTopDown(2, c)
        // SnapshotStateList does not structurally equal a plain List on all
        // targets — compare contents via toList().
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

        container.arrangement = birch.core.ui.Arrangement.spacedBy(4.dp)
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
    fun insertBottomUpIsNoOpAndMultiItemMovesPreserveOrder() {
        val root = TestRootNode()
        val applier = TestableApplier(root)

        val a = TestTextNode().apply { text = "A" }
        val b = TestTextNode().apply { text = "B" }
        val c = TestTextNode().apply { text = "C" }
        val d = TestTextNode().apply { text = "D" }

        applier.insertTopDown(0, a)
        applier.insertTopDown(1, b)
        applier.insertTopDown(2, c)
        applier.insertTopDown(3, d)
        // insertBottomUp must be a pure no-op when top-down insertion already attached the node.
        applier.insertBottomUp(0, a)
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

        applier.insertTopDown(0, parentCol)
        applier.setCurrent(parentCol)
        applier.insertTopDown(0, childRow)
        applier.setCurrent(childRow)
        applier.insertTopDown(0, leafText)
        applier.setCurrent(root)

        applier.clear()
        assertEquals(0, root.childCount)
        assertEquals(listOf(leafText.tag, childRow.tag, parentCol.tag), backend.disposalOrder)
        assertEquals(1, leafText.disposeCount)
        assertEquals(1, childRow.disposeCount)
        assertEquals(1, parentCol.disposeCount)

        root.dispose()
        assertEquals(0, backend.activeNativeHandles)
    }
}

// Small bridges to the internal node mutators used by the applier.
internal fun BirchNode.insertChildForTest(index: Int, child: BirchNode) = insertChildAt(index, child)
internal fun BirchNode.removeChildrenForTest(index: Int, count: Int) = removeChildrenAt(index, count)
internal fun BirchNode.clearForTest() = clearChildren()
internal fun BirchNode.testLog(): List<String> = (this as RecordingColumnNode).log
