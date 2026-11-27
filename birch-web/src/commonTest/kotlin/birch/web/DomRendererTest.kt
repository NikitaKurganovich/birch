package birch.web

import androidx.compose.runtime.Composable
import androidx.compose.runtime.Composition
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.MonotonicFrameClock
import androidx.compose.runtime.Recomposer
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import birch.core.BirchApplier
import birch.core.BirchComposable
import birch.core.BirchHostNode
import birch.core.LocalBirchRoot
import birch.core.LocalWidgetFactory
import birch.core.lazy.LazyColumn
import birch.core.lazy.LazyListState
import birch.core.lazy.items
import birch.core.startGlobalSnapshotNotifications
import birch.core.ui.Arrangement
import birch.core.ui.Dp
import birch.core.ui.Modifier
import birch.core.ui.dp
import birch.core.ui.grow
import birch.core.ui.padding
import birch.core.ui.size
import birch.core.widgets.Button
import birch.core.widgets.Column
import birch.core.widgets.Host
import birch.core.widgets.Row
import birch.core.widgets.Spacer
import birch.core.widgets.Text
import birch.interop.BirchScreen
import kotlinx.browser.document
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.test.runTest
import org.w3c.dom.HTMLElement
import kotlin.coroutines.resume
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertSame
import kotlin.test.assertTrue

private class WebTestFrameClock : MonotonicFrameClock {
    private val waiters = mutableListOf<(Long) -> Unit>()
    private var nowNanos = 0L

    override suspend fun <R> withFrameNanos(onFrame: (frameTimeNanos: Long) -> R): R {
        var result: Result<R>? = null
        suspendCancellableCoroutine<Unit> { cont ->
            waiters += { frameTime ->
                result = runCatching { onFrame(frameTime) }
                cont.resume(Unit)
            }
        }
        return result!!.getOrThrow()
    }

    fun pumpFrames(maxFrames: Int = 16, stepNanos: Long = 16_000_000L): Int {
        var count = 0
        while (count < maxFrames && waiters.isNotEmpty()) {
            nowNanos += stepNanos
            val batch = waiters.toList()
            waiters.clear()
            batch.forEach { it(nowNanos) }
            count++
        }
        return count
    }
}

private class WebCompositionHarness {
    val container = (document.createElement("div") as HTMLElement).also {
        document.body?.appendChild(it)
    }
    val rootEl = (document.createElement("div") as HTMLElement).also {
        container.appendChild(it)
    }
    val factory = DomWidgetFactory(embedded = true).apply {
        host = rootEl
    }
    val clock = WebTestFrameClock()
    private val scope = CoroutineScope(Dispatchers.Unconfined + clock)
    private val recomposer = Recomposer(scope.coroutineContext)
    val root = factory.root() as DomRootNode
    private val applier = BirchApplier(root)
    private val composition = Composition(applier, recomposer)
    private val notifications = startGlobalSnapshotNotifications(scope)
    private var disposed = false

    init {
        scope.launch(start = CoroutineStart.UNDISPATCHED) {
            recomposer.runRecomposeAndApplyChanges()
        }
    }

    fun setContent(content: @Composable @BirchComposable () -> Unit) {
        composition.setContent {
            CompositionLocalProvider(
                LocalWidgetFactory provides factory,
                LocalBirchRoot provides root,
            ) {
                content()
            }
        }
    }

    fun pump(maxFrames: Int = 16): Int = clock.pumpFrames(maxFrames)

    fun dispose() {
        if (disposed) return
        disposed = true
        notifications.dispose()
        try {
            composition.dispose()
        } finally {
            recomposer.cancel()
            scope.cancel()
            applier.clear()
            root.onRemoved()
            container.remove()
        }
    }
}

class DomRendererTest {

    @Test
    fun domTreeReorderMiddleInsertBoundaryRemovalsAndConditionalsPreserveDomOrder() = runTest {
        val harness = WebCompositionHarness()
        try {
            var items by mutableStateOf(listOf("A", "B", "C", "D"))
            var showRow by mutableStateOf(true)

            harness.setContent {
                Column(arrangement = Arrangement.spacedBy(4.dp)) {
                    for (item in items) {
                        key(item) { Text(item) }
                    }
                    if (showRow) {
                        Row { Text("Branch-Row") }
                    } else {
                        Button(onClick = {}) { Text("Branch-Btn") }
                    }
                }
            }

            val col = harness.root.childAt(0) as DomColumnNode
            val elA = (col.childAt(0) as DomTextNode).el
            val elB = (col.childAt(1) as DomTextNode).el
            val elC = (col.childAt(2) as DomTextNode).el
            val elD = (col.childAt(3) as DomTextNode).el

            fun childDomTexts(): List<String?> = (0 until col.el.children.length).map { idx ->
                col.el.children.item(idx)?.textContent
            }

            assertEquals(listOf("A", "B", "C", "D", "Branch-Row"), childDomTexts())

            // Reorder [A, B, C, D] -> [D, B, A, C] reusing exact DOM nodes
            items = listOf("D", "B", "A", "C")
            assertEquals(1, harness.pump())
            assertEquals(listOf("D", "B", "A", "C", "Branch-Row"), childDomTexts())
            assertSame(elD, col.el.children.item(0))
            assertSame(elB, col.el.children.item(1))
            assertSame(elA, col.el.children.item(2))
            assertSame(elC, col.el.children.item(3))

            // Middle insert: [D, B, X, A, C]
            items = listOf("D", "B", "X", "A", "C")
            assertEquals(1, harness.pump())
            assertEquals(listOf("D", "B", "X", "A", "C", "Branch-Row"), childDomTexts())

            // Boundary removals: start, middle, end
            items = listOf("B", "X", "A", "C")
            assertEquals(1, harness.pump())
            assertEquals(null, elD.parentNode)

            items = listOf("B", "A", "C")
            assertEquals(1, harness.pump())
            assertEquals(listOf("B", "A", "C", "Branch-Row"), childDomTexts())

            items = listOf("B", "A")
            assertEquals(1, harness.pump())
            assertEquals(null, elC.parentNode)
            assertEquals(listOf("B", "A", "Branch-Row"), childDomTexts())

            // 6 conditional toggle cycles
            repeat(6) { cycle ->
                showRow = !showRow
                assertEquals(1, harness.pump())
                assertEquals(3, col.el.children.length, "cycle=$cycle")
            }

            harness.dispose()
            // Double dispose idempotency
            harness.dispose()
            assertEquals(0, harness.root.childCount)
        } finally {
            harness.dispose()
        }
    }

    @Test
    fun buttonDomClickObservesLatestClosureAndDisconnectsOnUnmount() = runTest {
        val harness = WebCompositionHarness()
        try {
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

            val col = harness.root.childAt(0) as DomColumnNode
            val btnNode = col.childAt(0) as DomButtonNode
            val btnEl = btnNode.el

            count = 1
            assertEquals(1, harness.pump())
            count = 2
            assertEquals(1, harness.pump())
            assertSame(btnNode, col.childAt(0))

            btnEl.click()
            assertEquals(2, observed)

            // Unmount button -> listener must be removed so synthetic click on detached element does nothing
            showButton = false
            assertEquals(1, harness.pump())
            btnEl.click()
            assertEquals(2, observed)

            // Double onRemoved on already disposed node must be safe
            btnNode.onRemoved()
            btnEl.click()
            assertEquals(2, observed)

            harness.dispose()
        } finally {
            harness.dispose()
        }
    }

    @Test
    fun extremeDomConstraintsLazyListHostDelegatesAndMountWebLifecycleAreSafe() = runTest {
        var mountCount = 0
        var unmountCount = 0
        val delegate = object : DomHostDelegate {
            override fun mount(container: HTMLElement, node: BirchHostNode) {
                mountCount++
            }
            override fun update(container: HTMLElement, node: BirchHostNode) = Unit
            override fun unmount(container: HTMLElement, node: BirchHostNode) {
                unmountCount++
            }
        }
        val hostSpec = object : DomHostSpec {
            override fun createDelegate(): DomHostDelegate = delegate
        }

        val harness = WebCompositionHarness()
        try {
            val hugeText = "W".repeat(12_000)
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
                    Host(spec = hostSpec)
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
            assertEquals(1, mountCount)
            flip = false
            assertEquals(1, harness.pump())
            harness.dispose()
            assertEquals(1, unmountCount)
        } finally {
            harness.dispose()
        }

        // mountWeb lifecycle & back dispatch in both ScopedLightDom and ShadowDom
        data class Props(val title: String, val step: Int, val backEnabled: Boolean = true)
        val events = mutableListOf<Int>()

        val screen = BirchScreen<Props, (Int) -> Unit>("web-test") { props, onFire ->
            BackHandler(enabled = props.backEnabled) { onFire(-1) }
            Column {
                Button(onClick = { onFire(props.step) }) {
                    Text(props.title)
                }
            }
        }

        for (isolation in listOf(BirchStyleIsolation.ScopedLightDom, BirchStyleIsolation.ShadowDom)) {
            events.clear()
            val mountContainer = (document.createElement("div") as HTMLElement).also {
                document.body?.appendChild(it)
            }
            val handle = screen.mountWeb(
                container = mountContainer,
                initialProps = Props("Init", 5),
                events = { events += it },
                options = BirchWebMountOptions(styleIsolation = isolation),
            )
            try {
                assertNotNull(handle.rootElement)
                val btn = handle.rootElement.querySelector("button") as HTMLElement
                btn.click()
                assertEquals(5, events.last())
                assertTrue(handle.dispatchBack())
                assertEquals(-1, events.last())

                handle.update(Props("Next", 99, backEnabled = false))
                handle.dispose()
                handle.dispose()
                assertFalse(mountContainer.contains(handle.rootElement))
            } finally {
                handle.dispose()
                mountContainer.remove()
            }
        }
    }
}
