package birch.test

import birch.core.BirchBoxNode
import birch.core.BirchButtonNode
import birch.core.BirchCheckboxNode
import birch.core.BirchColumnNode
import birch.core.BirchHostNode
import birch.core.BirchNode
import birch.core.BirchRadioButtonNode
import birch.core.BirchRootNode
import birch.core.BirchRowNode
import birch.core.BirchScrollNode
import birch.core.BirchSpacerNode
import birch.core.BirchSwitchNode
import birch.core.BirchTextNode
import birch.core.WidgetFactory
import birch.core.lazy.BirchLazyListNode
import birch.core.lazy.BirchLazySlotNode
import birch.core.lazy.LazyItemSlot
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
            onClickButton = { (it as SmokeButtonNode).simulateClick() },
            nodeDisposedState = { tracker.isDisposed(it) },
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

private class SmokeButtonNode(private val tracker: SmokeTracker) : BirchButtonNode() {
    fun simulateClick() {
        if (!tracker.isDisposed(this) && enabled) onClick()
    }

    override fun onRemoved() {
        tracker.dispose(this) { onClick = {} }
        super.onRemoved()
    }
}

private class SmokeLazyListNode(private val tracker: SmokeTracker) : BirchLazyListNode() {
    override fun createSlotNode(): BirchLazySlotNode = tracker.track(
        object : BirchLazySlotNode() {
            override fun onRemoved() {
                tracker.dispose(this)
                super.onRemoved()
            }
        },
    )

    override fun onSlotDisposed(slot: LazyItemSlot) {
        slot.root.onRemoved()
    }

    override fun onRemoved() {
        tracker.dispose(this) { slotManager.disposeAll() }
        super.onRemoved()
    }
}

private class InMemorySmokeFactory(private val tracker: SmokeTracker) : WidgetFactory {
    override fun root(): BirchRootNode = tracker.track(
        object : BirchRootNode() {
            override fun onRemoved() = tracker.dispose(this) { super.onRemoved() }
        },
    )

    override fun box(): BirchBoxNode = tracker.track(
        object : BirchBoxNode() {
            override fun onRemoved() = tracker.dispose(this) { super.onRemoved() }
        },
    )

    override fun column(): BirchColumnNode = tracker.track(
        object : BirchColumnNode() {
            override fun onRemoved() = tracker.dispose(this) { super.onRemoved() }
        },
    )

    override fun row(): BirchRowNode = tracker.track(
        object : BirchRowNode() {
            override fun onRemoved() = tracker.dispose(this) { super.onRemoved() }
        },
    )

    override fun scrollColumn(): BirchScrollNode = tracker.track(
        object : BirchScrollNode() {
            override fun onRemoved() = tracker.dispose(this) { super.onRemoved() }
        },
    )

    override fun lazyList(): BirchLazyListNode = tracker.track(SmokeLazyListNode(tracker))

    override fun text(): BirchTextNode = tracker.track(
        object : BirchTextNode() {
            override fun onRemoved() = tracker.dispose(this) { super.onRemoved() }
        },
    )

    override fun button(): BirchButtonNode = tracker.track(SmokeButtonNode(tracker))

    override fun switch(): BirchSwitchNode = tracker.track(
        object : BirchSwitchNode() {
            override fun onRemoved() = tracker.dispose(this) {
                onCheckedChange = null
                super.onRemoved()
            }
        },
    )

    override fun checkbox(): BirchCheckboxNode = tracker.track(
        object : BirchCheckboxNode() {
            override fun onRemoved() = tracker.dispose(this) {
                onCheckedChange = null
                super.onRemoved()
            }
        },
    )

    override fun radioButton(): BirchRadioButtonNode = tracker.track(
        object : BirchRadioButtonNode() {
            override fun onRemoved() = tracker.dispose(this) {
                onClick = null
                super.onRemoved()
            }
        },
    )

    override fun spacer(): BirchSpacerNode = tracker.track(
        object : BirchSpacerNode() {
            override fun onRemoved() = tracker.dispose(this) { super.onRemoved() }
        },
    )

    override fun host(): BirchHostNode = tracker.track(
        object : BirchHostNode() {
            override fun onRemoved() {
                tracker.dispose(this) { spec = null }
                super.onRemoved()
            }
        },
    )

    override fun image(): birch.core.image.BirchImageNode = tracker.track(
        object : birch.core.image.BirchImageNode() {
            override fun onRemoved() = tracker.dispose(this) { super.onRemoved() }
        },
    )
}
