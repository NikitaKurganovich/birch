package dev.babananick.birch.test

import androidx.compose.runtime.Composable
import androidx.compose.runtime.Composition
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Recomposer
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshots.Snapshot
import dev.babananick.birch.core.BirchApplier
import dev.babananick.birch.core.BirchButtonNode
import dev.babananick.birch.core.BirchComposable
import dev.babananick.birch.core.BirchNode
import dev.babananick.birch.core.BirchRootNode
import dev.babananick.birch.core.BirchTextNode
import dev.babananick.birch.core.FramePulseClock
import dev.babananick.birch.core.LocalBirchRoot
import dev.babananick.birch.core.LocalWidgetFactory
import dev.babananick.birch.core.WidgetFactory
import dev.babananick.birch.core.lazy.LazyColumn
import dev.babananick.birch.core.lazy.LazyListState
import dev.babananick.birch.core.lazy.items
import dev.babananick.birch.core.startGlobalSnapshotNotifications
import dev.babananick.birch.core.ui.Arrangement
import dev.babananick.birch.core.ui.Dp
import dev.babananick.birch.core.ui.Modifier
import dev.babananick.birch.core.ui.dp
import dev.babananick.birch.core.ui.grow
import dev.babananick.birch.core.ui.padding
import dev.babananick.birch.core.ui.size
import dev.babananick.birch.core.widgets.Box
import dev.babananick.birch.core.widgets.Button
import dev.babananick.birch.core.widgets.Column
import dev.babananick.birch.core.widgets.Host
import dev.babananick.birch.core.widgets.Image
import dev.babananick.birch.core.image.ImageSource
import dev.babananick.birch.core.image.BirchImageNode
import dev.babananick.birch.core.widgets.Row
import dev.babananick.birch.core.widgets.Spacer
import dev.babananick.birch.core.widgets.Text
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertSame
import kotlin.test.assertTrue

/**
 * Deterministic [FramePulseClock] with frame-budget enforcement for contract tests across renderers.
 */
public class ContractTestFrameClock(
    private val beforePump: () -> Unit = {},
    private val afterPulse: () -> Unit = {},
) : FramePulseClock() {
    private var nowNanos: Long = 0L

    /** Pulses pending frames up to [maxFrames], failing if recomposition loops indefinitely. */
    public fun pumpFrames(maxFrames: Int = 16, stepNanos: Long = 16_000_000L): Int {
        beforePump()
        var count = 0
        while (hasWaiters) {
            if (count >= maxFrames) {
                throw AssertionError(
                    "Recomposition exceeded frame budget of $maxFrames frames (possible infinite recomposition loop)",
                )
            }
            nowNanos += stepNanos
            pulse(nowNanos)
            afterPulse()
            beforePump()
            count++
        }
        return count
    }
}

/**
 * Per-renderer adapter driving [RendererContractTest] assertions against real native peers.
 */
public interface RendererContractHarness {
    public val root: BirchRootNode
    public fun setContent(content: @Composable @BirchComposable () -> Unit)
    public fun pump(maxFrames: Int = 16): Int
    public fun triggerButtonClick(button: BirchButtonNode)
    public fun isNodeDisposed(node: BirchNode): Boolean? = null
    public fun disposeNodeExtra(node: BirchNode) {
        node.onRemoved()
    }
    public fun verifyNativeChildTexts(container: BirchNode, expectedTexts: List<String>) {}
    public fun verifyNativeChildOrderPreserved(container: BirchNode, expectedChildren: List<BirchNode>) {}
    public fun verifyDetached(node: BirchNode) {}
    public fun afterPumpExtremeLayout(root: BirchRootNode) {}
    public fun afterDisposeVerify() {}
    public fun dispose()
}

/**
 * Reusable standalone Compose harness wrapping [WidgetFactory], [ContractTestFrameClock],
 * [BirchApplier], and global snapshot notification cleanup.
 */
public open class StandaloneRendererHarness(
    protected val factory: WidgetFactory,
    private val onClickButton: (BirchButtonNode) -> Unit,
    dispatcher: CoroutineDispatcher = Dispatchers.Unconfined,
    beforePump: () -> Unit = {},
    afterPulse: () -> Unit = {},
    private val nodeDisposedState: (BirchNode) -> Boolean? = { null },
    private val extraDisposeNode: (BirchNode) -> Unit = { it.onRemoved() },
    private val nativeChildTextsVerifier: (BirchNode, List<String>) -> Unit = { _, _ -> },
    private val nativeChildOrderVerifier: (BirchNode, List<BirchNode>) -> Unit = { _, _ -> },
    private val detachedVerifier: (BirchNode) -> Unit = {},
    private val extremeLayoutHook: (BirchRootNode) -> Unit = {},
    private val onDisposeRoot: (BirchRootNode) -> Unit = { it.onRemoved() },
    private val afterDisposeHook: () -> Unit = {},
) : RendererContractHarness {
    public val clock: ContractTestFrameClock = ContractTestFrameClock(
        beforePump = beforePump,
        afterPulse = afterPulse,
    )
    private val scope = CoroutineScope(dispatcher + clock)
    private val recomposer = Recomposer(scope.coroutineContext)
    override val root: BirchRootNode = factory.root()
    private val applier = BirchApplier(root)
    private val composition = Composition(applier, recomposer)
    private val notifications = startGlobalSnapshotNotifications(scope)
    private var disposed = false

    init {
        scope.launch(start = CoroutineStart.UNDISPATCHED) {
            recomposer.runRecomposeAndApplyChanges()
        }
    }

    override fun setContent(content: @Composable @BirchComposable () -> Unit) {
        composition.setContent {
            CompositionLocalProvider(
                LocalWidgetFactory provides factory,
                LocalBirchRoot provides root,
            ) {
                content()
            }
        }
    }

    override fun pump(maxFrames: Int): Int = clock.pumpFrames(maxFrames)

    override fun triggerButtonClick(button: BirchButtonNode) = onClickButton(button)

    override fun isNodeDisposed(node: BirchNode): Boolean? = nodeDisposedState(node)

    override fun disposeNodeExtra(node: BirchNode) = extraDisposeNode(node)

    override fun verifyNativeChildTexts(container: BirchNode, expectedTexts: List<String>) =
        nativeChildTextsVerifier(container, expectedTexts)

    override fun verifyNativeChildOrderPreserved(container: BirchNode, expectedChildren: List<BirchNode>) =
        nativeChildOrderVerifier(container, expectedChildren)

    override fun verifyDetached(node: BirchNode) = detachedVerifier(node)

    override fun afterPumpExtremeLayout(root: BirchRootNode) = extremeLayoutHook(root)

    override fun afterDisposeVerify() = afterDisposeHook()

    override fun dispose() {
        if (disposed) return
        disposed = true
        notifications.dispose()
        try {
            composition.dispose()
        } finally {
            recomposer.cancel()
            scope.cancel()
            applier.clear()
            onDisposeRoot(root)
        }
    }
}

/**
 * Shared contract test suite verifying minimal tree mutations, conditional toggle stability,
 * closure freshness across recompositions, boundary prop safety, navigation teardown, and
 * idempotent disposal across every Birch renderer.
 */
public abstract class RendererContractTest {

    /**
     * Returns a fresh renderer harness, or `null` when the host environment lacks an optional
     * native display (for example headless GTK when `BIRCH_REQUIRE_GTK_DISPLAY != 1`).
     */
    protected abstract fun createHarness(): RendererContractHarness?

    private inline fun withHarness(block: (RendererContractHarness) -> Unit) {
        val harness = createHarness() ?: return
        try {
            block(harness)
        } finally {
            harness.dispose()
        }
    }

    @Test
    public fun contractDynamicListReorderMiddleInsertBoundaryRemovalsAndConditionals(): Unit = withHarness { harness ->
        var items by mutableStateOf(listOf("A", "B", "C", "D"))
        var showRow by mutableStateOf(true)

        harness.setContent {
            Column(arrangement = Arrangement.spacedBy(4.dp)) {
                for (item in items) {
                    key(item) { Text(item) }
                }
                if (showRow) {
                    Row { Text("Branch-A") }
                } else {
                    Button(onClick = {}) { Text("Branch-B") }
                }
            }
        }

        val col = harness.root.childAt(0)
        val nodeA = col.childAt(0) as BirchTextNode
        val nodeB = col.childAt(1) as BirchTextNode
        val nodeC = col.childAt(2) as BirchTextNode
        val nodeD = col.childAt(3) as BirchTextNode
        harness.verifyNativeChildTexts(col, listOf("A", "B", "C", "D", "Branch-A"))

        // Reorder [A, B, C, D] -> [D, B, A, C] reusing exact Birch & native child nodes.
        items = listOf("D", "B", "A", "C")
        assertEquals(1, harness.pump())
        assertSame(nodeD, col.childAt(0))
        assertSame(nodeB, col.childAt(1))
        assertSame(nodeA, col.childAt(2))
        assertSame(nodeC, col.childAt(3))
        harness.verifyNativeChildOrderPreserved(col, listOf(nodeD, nodeB, nodeA, nodeC))
        harness.verifyNativeChildTexts(col, listOf("D", "B", "A", "C", "Branch-A"))

        // Middle insert -> [D, B, X, A, C]
        items = listOf("D", "B", "X", "A", "C")
        assertEquals(1, harness.pump())
        val nodeX = col.childAt(2) as BirchTextNode
        assertEquals("X", nodeX.text)
        assertSame(nodeA, col.childAt(3))
        assertSame(nodeC, col.childAt(4))
        harness.verifyNativeChildTexts(col, listOf("D", "B", "X", "A", "C", "Branch-A"))

        // Boundary removals: start (D), middle (X), end (C)
        items = listOf("B", "X", "A", "C")
        assertEquals(1, harness.pump())
        harness.isNodeDisposed(nodeD)?.let { assertTrue(it) }
        harness.verifyDetached(nodeD)

        items = listOf("B", "A", "C")
        assertEquals(1, harness.pump())
        harness.isNodeDisposed(nodeX)?.let { assertTrue(it) }
        harness.verifyDetached(nodeX)
        harness.verifyNativeChildTexts(col, listOf("B", "A", "C", "Branch-A"))

        items = listOf("B", "A")
        assertEquals(1, harness.pump())
        harness.isNodeDisposed(nodeC)?.let { assertTrue(it) }
        harness.verifyDetached(nodeC)
        harness.isNodeDisposed(nodeA)?.let { assertFalse(it) }
        harness.isNodeDisposed(nodeB)?.let { assertFalse(it) }
        assertEquals(listOf("B", "A"), col.children.take(2).map { (it as BirchTextNode).text })

        // 6 conditional toggle cycles without child-count drift
        repeat(6) { cycle ->
            showRow = !showRow
            assertEquals(1, harness.pump())
            assertEquals(3, col.childCount, "cycle=$cycle")
        }

        harness.dispose()
        // Double dispose must stay idempotent.
        harness.dispose()
        assertEquals(0, harness.root.childCount)
        harness.afterDisposeVerify()
    }

    @Test
    public fun contractButtonClosureUpdatesAcrossRecompositionAndDisconnectsOnUnmount(): Unit = withHarness { harness ->
        var count by mutableStateOf(0)
        var showButton by mutableStateOf(true)
        var observed = -1

        harness.setContent {
            Column {
                if (showButton) {
                    Button(onClick = { observed = count }) {
                        Text("Count $count")
                    }
                }
            }
        }

        val col = harness.root.childAt(0)
        val btn = col.childAt(0) as BirchButtonNode

        count = 1
        assertEquals(1, harness.pump())
        count = 2
        assertEquals(1, harness.pump())
        assertSame(btn, col.childAt(0))

        harness.triggerButtonClick(btn)
        assertEquals(2, observed)

        // Unmount button -> native callback must disconnect so triggers on old node are ignored.
        showButton = false
        assertEquals(1, harness.pump())
        harness.isNodeDisposed(btn)?.let { assertTrue(it) }
        harness.verifyDetached(btn)
        harness.triggerButtonClick(btn)
        assertEquals(2, observed)

        // Double dispose on already-disposed button must remain safe and disconnected.
        harness.disposeNodeExtra(btn)
        harness.triggerButtonClick(btn)
        assertEquals(2, observed)

        harness.dispose()
        harness.afterDisposeVerify()
    }

    @Test
    public fun contractExtremeConstraintsNanHugeStringsAndLazyListAreSafe(): Unit = withHarness { harness ->
        val hugeText = "B".repeat(12_000)
        var flip by mutableStateOf(true)
        harness.setContent {
            Column(
                modifier = Modifier.padding(if (flip) (-16).dp else Dp(Float.NaN)).grow(1f),
                arrangement = Arrangement.spacedBy(if (flip) (-4).dp else Dp(Float.POSITIVE_INFINITY)),
            ) {
                Text(
                    text = if (flip) hugeText else "",
                    modifier = Modifier.size(if (flip) 0.dp else Int.MAX_VALUE.toFloat().dp, 1.dp),
                )
                Spacer(Modifier.size(Dp(Float.NaN), 0.dp))
                LazyColumn(
                    state = LazyListState(),
                    modifier = Modifier.size(300.dp, 200.dp),
                ) {
                    items(20, key = { it }) { idx ->
                        Row {
                            Button(onClick = {}) { Text("Lazy $idx") }
                        }
                    }
                }
            }
        }

        harness.afterPumpExtremeLayout(harness.root)
        flip = false
        assertEquals(1, harness.pump())
        harness.afterPumpExtremeLayout(harness.root)

        harness.dispose()
        harness.afterDisposeVerify()
    }

    @Test
    public fun contractNavigationSwapDisposesExitedScreensAndKeepsActiveResponsive(): Unit = withHarness { harness ->
        var stack by mutableStateOf(listOf("Home"))
        var activeClicks = 0

        harness.setContent {
            val top = stack.last()
            Box {
                key(top) {
                    Column {
                        Text("Screen:$top")
                        Button(onClick = { activeClicks++ }) {
                            Text("Action:$top")
                        }
                        Host(spec = "native-$top")
                    }
                }
            }
        }

        val box = harness.root.childAt(0)
        fun currentScreenNodes(): List<BirchNode> {
            val col = box.childAt(0)
            val title = col.childAt(0)
            val btn = col.childAt(1) as BirchButtonNode
            val label = btn.childAt(0)
            val host = col.childAt(2)
            return listOf(col, title, btn, label, host)
        }

        val homeNodes = currentScreenNodes()
        stack = listOf("Home", "Details")
        assertEquals(1, harness.pump())
        val detailsNodes = currentScreenNodes()
        homeNodes.forEach { n ->
            harness.isNodeDisposed(n)?.let { assertTrue(it) }
            harness.verifyDetached(n)
        }
        harness.triggerButtonClick(detailsNodes[2] as BirchButtonNode)
        assertEquals(1, activeClicks)

        stack = listOf("Home", "Settings")
        assertEquals(1, harness.pump())
        val settingsNodes = currentScreenNodes()
        detailsNodes.forEach { n ->
            harness.isNodeDisposed(n)?.let { assertTrue(it) }
            harness.verifyDetached(n)
        }
        harness.triggerButtonClick(settingsNodes[2] as BirchButtonNode)
        assertEquals(2, activeClicks)

        stack = listOf("Home")
        assertEquals(1, harness.pump())
        settingsNodes.forEach { n ->
            harness.isNodeDisposed(n)?.let { assertTrue(it) }
            harness.verifyDetached(n)
        }
        val restoredHomeNodes = currentScreenNodes()
        harness.triggerButtonClick(restoredHomeNodes[2] as BirchButtonNode)
        assertEquals(3, activeClicks)

        harness.dispose()
        harness.dispose()
        harness.afterDisposeVerify()
    }

    @Test
    public fun imageWidgetMutationAndDisposal() {
        val harness = createHarness() ?: return
        var show by mutableStateOf(true)
        var src by mutableStateOf<ImageSource>(ImageSource.Bytes(byteArrayOf(1, 2, 3)))
        harness.setContent {
            if (show) {
                Image(source = src, contentDescription = "logo")
            } else {
                Text("no image")
            }
        }
        harness.pump()

        val imageNodes = harness.root.children.filterIsInstance<BirchImageNode>()
        assertEquals(1, imageNodes.size)
        val image = imageNodes.single()
        assertEquals("logo", image.contentDescription)
        assertTrue(image.source is ImageSource.Bytes)

        // Recompose with a different source + drop; node identity preserved for update.
        src = ImageSource.LocalFile("/tmp/x.png")
        assertEquals(1, harness.pump())
        assertTrue(image.source is ImageSource.LocalFile)

        // Toggle off/on 5 cycles; child counts must not drift.
        repeat(5) {
            show = false
            harness.pump()
            show = true
            harness.pump()
        }
        assertEquals(1, harness.root.children.count { it is BirchImageNode })

        show = false
        harness.pump()
        assertEquals(0, harness.root.children.count { it is BirchImageNode })
        image.let { harness.isNodeDisposed(it)?.let { d -> assertTrue(d) } }

        harness.dispose()
        harness.afterDisposeVerify()
    }
}
