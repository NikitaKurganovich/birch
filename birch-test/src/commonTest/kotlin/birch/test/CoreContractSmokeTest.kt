package birch.test

import birch.core.BirchBoxNode
import birch.core.BirchButtonNode
import birch.core.BirchColumnNode
import birch.core.BirchHostNode
import birch.core.BirchNode
import birch.core.BirchRootNode
import birch.core.BirchRowNode
import birch.core.BirchScrollNode
import birch.core.BirchSpacerNode
import birch.core.BirchTextNode
import birch.core.WidgetFactory
import birch.core.lazy.BirchLazyListNode
import birch.core.lazy.BirchLazySlotNode
import birch.core.lazy.LazyItemSlot
import kotlin.test.assertEquals
import kotlin.test.assertTrue

private interface SmokeTrackedNode {
    val isDisposed: Boolean
    val disposeCount: Int
    fun dispose()
}

private class SmokeTracker {
    var activeCount = 0
}

private class SmokeState(private val tracker: SmokeTracker) {
    var isDisposed = false
    var disposeCount = 0

    init {
        tracker.activeCount++
    }

    fun dispose(onDispose: () -> Unit = {}) {
        if (isDisposed) return
        isDisposed = true
        disposeCount++
        tracker.activeCount--
        onDispose()
    }
}

private class SmokeRootNode(t: SmokeTracker) : BirchRootNode(), SmokeTrackedNode {
    private val s = SmokeState(t)
    override val isDisposed get() = s.isDisposed
    override val disposeCount get() = s.disposeCount
    override fun onRemoved() = dispose()
    override fun dispose() = s.dispose()
}

private class SmokeBoxNode(t: SmokeTracker) : BirchBoxNode(), SmokeTrackedNode {
    private val s = SmokeState(t)
    override val isDisposed get() = s.isDisposed
    override val disposeCount get() = s.disposeCount
    override fun onRemoved() = dispose()
    override fun dispose() = s.dispose()
}

private class SmokeColumnNode(t: SmokeTracker) : BirchColumnNode(), SmokeTrackedNode {
    private val s = SmokeState(t)
    override val isDisposed get() = s.isDisposed
    override val disposeCount get() = s.disposeCount
    override fun onRemoved() = dispose()
    override fun dispose() = s.dispose()
}

private class SmokeRowNode(t: SmokeTracker) : BirchRowNode(), SmokeTrackedNode {
    private val s = SmokeState(t)
    override val isDisposed get() = s.isDisposed
    override val disposeCount get() = s.disposeCount
    override fun onRemoved() = dispose()
    override fun dispose() = s.dispose()
}

private class SmokeScrollNode(t: SmokeTracker) : BirchScrollNode(), SmokeTrackedNode {
    private val s = SmokeState(t)
    override val isDisposed get() = s.isDisposed
    override val disposeCount get() = s.disposeCount
    override fun onRemoved() = dispose()
    override fun dispose() = s.dispose()
}

private class SmokeLazySlotNode(t: SmokeTracker) : BirchLazySlotNode(), SmokeTrackedNode {
    private val s = SmokeState(t)
    override val isDisposed get() = s.isDisposed
    override val disposeCount get() = s.disposeCount
    override fun onRemoved() = dispose()
    override fun dispose() = s.dispose()
}

private class SmokeLazyListNode(private val t: SmokeTracker) : BirchLazyListNode(), SmokeTrackedNode {
    private val s = SmokeState(t)
    override val isDisposed get() = s.isDisposed
    override val disposeCount get() = s.disposeCount
    override fun createSlotNode(): BirchLazySlotNode = SmokeLazySlotNode(t)
    override fun onSlotDisposed(slot: LazyItemSlot) {
        (slot.root as? SmokeTrackedNode)?.dispose()
    }
    override fun onRemoved() {
        dispose()
        super.onRemoved()
    }
    override fun dispose() = s.dispose { slotManager.disposeAll() }
}

private class SmokeTextNode(t: SmokeTracker) : BirchTextNode(), SmokeTrackedNode {
    private val s = SmokeState(t)
    override val isDisposed get() = s.isDisposed
    override val disposeCount get() = s.disposeCount
    override fun onRemoved() = dispose()
    override fun dispose() = s.dispose()
}

private class SmokeButtonNode(t: SmokeTracker) : BirchButtonNode(), SmokeTrackedNode {
    private val s = SmokeState(t)
    override val isDisposed get() = s.isDisposed
    override val disposeCount get() = s.disposeCount
    fun simulateClick() {
        if (!isDisposed && enabled) onClick()
    }
    override fun onRemoved() = dispose()
    override fun dispose() = s.dispose { onClick = {} }
}

private class SmokeSpacerNode(t: SmokeTracker) : BirchSpacerNode(), SmokeTrackedNode {
    private val s = SmokeState(t)
    override val isDisposed get() = s.isDisposed
    override val disposeCount get() = s.disposeCount
    override fun onRemoved() = dispose()
    override fun dispose() = s.dispose()
}

private class SmokeHostNode(t: SmokeTracker) : BirchHostNode(), SmokeTrackedNode {
    private val s = SmokeState(t)
    override val isDisposed get() = s.isDisposed
    override val disposeCount get() = s.disposeCount
    override fun onRemoved() = dispose()
    override fun dispose() = s.dispose { spec = null }
}

private class SmokeFactory(private val t: SmokeTracker) : WidgetFactory {
    override fun root(): BirchRootNode = SmokeRootNode(t)
    override fun box(): BirchBoxNode = SmokeBoxNode(t)
    override fun column(): BirchColumnNode = SmokeColumnNode(t)
    override fun row(): BirchRowNode = SmokeRowNode(t)
    override fun scrollColumn(): BirchScrollNode = SmokeScrollNode(t)
    override fun lazyList(): BirchLazyListNode = SmokeLazyListNode(t)
    override fun text(): BirchTextNode = SmokeTextNode(t)
    override fun button(): BirchButtonNode = SmokeButtonNode(t)
    override fun spacer(): BirchSpacerNode = SmokeSpacerNode(t)
    override fun host(): BirchHostNode = SmokeHostNode(t)
}

class CoreContractSmokeTest : RendererContractTest() {
    override fun createHarness(): RendererContractHarness {
        val tracker = SmokeTracker()
        return StandaloneRendererHarness(
            factory = SmokeFactory(tracker),
            onClickButton = { (it as SmokeButtonNode).simulateClick() },
            nodeDisposedState = { (it as? SmokeTrackedNode)?.isDisposed },
            nativeChildTextsVerifier = { container, expected ->
                assertEquals(expected.size, container.childCount)
                expected.forEachIndexed { idx, txt ->
                    val child = container.childAt(idx)
                    if (child is BirchTextNode) {
                        assertEquals(txt, child.text)
                    }
                }
            },
            detachedVerifier = { node ->
                assertTrue((node as SmokeTrackedNode).isDisposed)
                assertEquals(1, node.disposeCount)
            },
            afterDisposeHook = {
                assertEquals(0, tracker.activeCount)
            },
        )
    }
}
