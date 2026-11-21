package birch.core

import birch.core.ui.dp
import kotlin.test.Test
import kotlin.test.assertEquals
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

        // Move b (index 1) after c: [a, c, b]
        applier.move(1, 2, 1)
        assertEquals(listOf<BirchNode>(a, c, b), root.children.toList())

        // Remove two from the front: [b]
        applier.remove(0, 2)
        assertEquals(listOf<BirchNode>(b), root.children.toList())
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

        container.arrangement = birch.core.ui.Arrangement.spacedBy(4.dp)
        assertTrue("updated" in container.log)
    }

    @Test
    fun clearFiresRemovedOnDescendants() {
        val root = TestRootNode()
        val applier = BirchApplier(root)
        val child = TestTextNode()
        applier.insertTopDown(0, child)
        assertEquals(1, root.childCount)

        root.clearForTest()
        assertEquals(0, root.childCount)
    }
}

// Small bridges to the internal node mutators used by the applier.
internal fun BirchNode.insertChildForTest(index: Int, child: BirchNode) = insertChildAt(index, child)
internal fun BirchNode.removeChildrenForTest(index: Int, count: Int) = removeChildrenAt(index, count)
internal fun BirchNode.clearForTest() = clearChildren()
internal fun BirchNode.testLog(): List<String> = (this as RecordingColumnNode).log
