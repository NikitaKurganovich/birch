package dev.babananick.birch.test

import dev.babananick.birch.core.BirchNode
import dev.babananick.birch.core.BirchNodeKind
import dev.babananick.birch.core.BirchPeer
import dev.babananick.birch.core.BirchRootNode
import dev.babananick.birch.core.WidgetFactory
import dev.babananick.birch.core.lazy.BirchLazyListNode
import dev.babananick.birch.core.lazy.BirchLazySlotNode
import dev.babananick.birch.core.lazy.LazyItemSlot
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * Self-test for [RendererContractTest] backed by an in-memory [WidgetFactory].
 *
 * Inherits and executes all 4 shared contract `@Test` methods from [RendererContractTest]
 * across every Kotlin Multiplatform target (including JVM, which has no standalone
 * `WidgetFactory` renderer):
 * - `contractDynamicListReorderMiddleInsertBoundaryRemovalsAndConditionals`
 * - `contractButtonClosureUpdatesAcrossRecompositionAndDisconnectsOnUnmount`
 * - `contractExtremeConstraintsNanHugeStringsAndLazyListAreSafe`
 * - `contractNavigationSwapDisposesExitedScreensAndKeepsActiveResponsive`
 */
class CoreContractSmokeTest : RendererContractTest() {
    override fun createHarness(): RendererContractHarness {
        val tracker = SmokeTracker()
        return StandaloneRendererHarness(
            factory = InMemorySmokeFactory(tracker),
            onClickButton = { button ->
                if (!tracker.isDisposed(button) && button.enabled) button.onClick?.invoke()
            },
            nodeDisposedState = { tracker.isDisposed(it) },
            nativeChildTextsVerifier = { container, expected ->
                assertEquals(expected.size, container.childCount)
                expected.forEachIndexed { idx, txt ->
                    val child = container.childAt(idx)
                    if (child.kind == BirchNodeKind.Text) {
                        assertEquals(txt, child.text)
                    }
                }
            },
            detachedVerifier = { node ->
                assertTrue(tracker.isDisposed(node))
                assertEquals(1, tracker.disposeCount(node))
            },
            afterDisposeHook = {
                assertEquals(0, tracker.activeCount)
            },
        )
    }
}

private class SmokeTracker {
    var activeCount = 0
        private set
    private val disposeCounts = mutableMapOf<BirchNode, Int>()

    fun <T : BirchNode> track(node: T): T {
        activeCount++
        return node
    }

    fun isDisposed(node: BirchNode): Boolean = (disposeCounts[node] ?: 0) > 0

    fun disposeCount(node: BirchNode): Int = disposeCounts[node] ?: 0

    fun dispose(node: BirchNode, cleanup: () -> Unit = {}) {
        if (isDisposed(node)) return
        disposeCounts[node] = 1
        activeCount--
        cleanup()
    }
}

private class SmokePeer(private val tracker: SmokeTracker) : BirchPeer {
    override fun onRemoved(node: BirchNode) {
        tracker.dispose(node) {
            node.onClick = null
            node.onCheckedChange = null
            node.spec = null
        }
    }
}

private class SmokeLazyListNode(private val tracker: SmokeTracker) : BirchLazyListNode() {
    override fun createSlotNode(): BirchLazySlotNode =
        tracker.track(BirchLazySlotNode(peer = SmokePeer(tracker)))

    override fun onSlotDisposed(slot: LazyItemSlot) {
        slot.root.onRemoved()
    }

    override fun onRemoved() {
        tracker.dispose(this) { slotManager.disposeAll() }
        super.onRemoved()
    }
}

private class InMemorySmokeFactory(private val tracker: SmokeTracker) : WidgetFactory {
    override fun createPeer(kind: BirchNodeKind): BirchPeer = SmokePeer(tracker)

    override fun createRoot(): BirchRootNode = tracker.track(super.createRoot())

    override fun createNode(kind: BirchNodeKind): BirchNode = tracker.track(super.createNode(kind))

    override fun createLazyList(): BirchLazyListNode = tracker.track(SmokeLazyListNode(tracker))
}
