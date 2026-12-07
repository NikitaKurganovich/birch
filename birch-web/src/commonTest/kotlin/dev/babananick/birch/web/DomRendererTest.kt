package dev.babananick.birch.web

import dev.babananick.birch.core.BirchButtonNode
import dev.babananick.birch.core.BirchHostNode
import dev.babananick.birch.core.BirchNode
import dev.babananick.birch.core.ui.Arrangement
import dev.babananick.birch.core.ui.Modifier
import dev.babananick.birch.core.ui.dp
import dev.babananick.birch.core.widgets.Button
import dev.babananick.birch.core.widgets.Column
import dev.babananick.birch.core.widgets.Text
import dev.babananick.birch.interop.BirchScreen
import dev.babananick.birch.test.RendererContractHarness
import dev.babananick.birch.test.RendererContractTest
import dev.babananick.birch.test.StandaloneRendererHarness
import kotlinx.browser.document
import kotlinx.coroutines.test.runTest
import org.w3c.dom.HTMLElement
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertSame
import kotlin.test.assertTrue

class DomRendererTest : RendererContractTest() {

    override fun createHarness(): RendererContractHarness {
        val container = (document.createElement("div") as HTMLElement).also {
            document.body?.appendChild(it)
        }
        val rootEl = (document.createElement("div") as HTMLElement).also {
            container.appendChild(it)
        }
        val factory = DomWidgetFactory(embedded = true).apply {
            host = rootEl
        }
        return StandaloneRendererHarness(
            factory = factory,
            onClickButton = { (it as DomButtonNode).el.click() },
            nativeChildTextsVerifier = { containerNode, expectedTexts ->
                val el = (containerNode as DomWidgetNode).el
                val actualTexts = (0 until el.children.length).map { idx ->
                    el.children.item(idx)?.textContent
                }
                assertEquals(expectedTexts, actualTexts)
            },
            nativeChildOrderVerifier = { containerNode, expectedChildren ->
                val el = (containerNode as DomWidgetNode).el
                expectedChildren.forEachIndexed { idx, child ->
                    assertSame((child as DomWidgetNode).el, el.children.item(idx))
                }
            },
            detachedVerifier = { node ->
                val el = (node as DomWidgetNode).el
                assertFalse(rootEl.contains(el))
                assertFalse(document.body?.contains(el) == true)
            },
            onDisposeRoot = { root ->
                root.onRemoved()
                container.remove()
            },
        )
    }

    @Test
    fun domHostDelegateAndMountWebLifecycleWorkInLightAndShadowDom() = runTest {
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

        val harness = createHarness()
        try {
            harness.setContent {
                Column(arrangement = Arrangement.spacedBy(4.dp)) {
                    dev.babananick.birch.core.widgets.Host(spec = hostSpec)
                }
            }
            assertEquals(1, mountCount)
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

    @Test
    fun domLayoutNodeMeasuresIntrinsicSubtractsPaddingHandlesScrollableGridAndHidesUnplaced() = runTest {
        ensureBirchWebBaseStyles(injectGlobalBodyStyles = false)
        val mountContainer = document.createElement("div") as HTMLElement
        mountContainer.style.width = "400px"
        mountContainer.style.height = "300px"
        document.body?.appendChild(mountContainer)

        val factory = DomWidgetFactory().apply { host = mountContainer }
        val harness = StandaloneRendererHarness(
            factory = factory,
            onClickButton = {},
        )
        val placedState = androidx.compose.runtime.mutableStateOf(4)
        val widthState = androidx.compose.runtime.mutableStateOf(300.dp)
        var lastMaxWidth = -1f
        var lastMaxHeight = -1f

        val gridPolicy = { placedCount: Int ->
            dev.babananick.birch.core.layout.LayoutPolicy { measurables, constraints ->
                lastMaxWidth = constraints.maxWidth
                lastMaxHeight = constraints.maxHeight
                val availW = if (constraints.hasBoundedWidth) constraints.maxWidth else 0f
                val cols = 3
                val gap = 8f
                val cellW = ((availW - gap * (cols - 1)) / cols).coerceAtLeast(0f)
                val count = placedCount.coerceAtMost(measurables.size)
                val placeables = measurables.take(count).map { m ->
                    m.measure(
                        dev.babananick.birch.core.layout.LayoutConstraints(
                            minWidth = cellW,
                            maxWidth = cellW,
                            minHeight = 0f,
                            maxHeight = Float.POSITIVE_INFINITY,
                        ),
                    )
                }
                val rows = (placeables.size + cols - 1) / cols
                val totalH = rows * 24f + ((rows - 1).coerceAtLeast(0) * gap)
                dev.babananick.birch.core.layout.layout(availW, totalH) {
                    placeables.forEachIndexed { idx, p ->
                        val r = idx / cols
                        val c = idx % cols
                        p.place(c * (cellW + gap), r * (24f + gap), cellW, 24f)
                    }
                }
            }
        }

        try {
            harness.setContent {
                val placedCount = placedState.value
                val widthDp = widthState.value
                val policy = androidx.compose.runtime.remember(placedCount) { gridPolicy(placedCount) }
                dev.babananick.birch.core.widgets.ScrollableLayout(
                    modifier = Modifier
                        .then(dev.babananick.birch.core.ui.SizeElement(widthDp, 120.dp))
                        .then(dev.babananick.birch.core.ui.PaddingElement(dev.babananick.birch.core.ui.Padding(10.dp, 10.dp, 10.dp, 10.dp))),
                    measurePolicy = policy,
                ) {
                    repeat(5) { idx -> Text("item-$idx") }
                }
            }
            harness.pump()

            val scrollNode = harness.root.childAt(0) as DomScrollNode
            val layoutNode = scrollNode.childAt(0) as DomLayoutNode
            layoutNode.flushRelayoutIfPending()

            assertEquals(280f, lastMaxWidth)
            assertEquals(Float.POSITIVE_INFINITY, lastMaxHeight)
            assertTrue(layoutNode.el.offsetWidth > 0)
            assertTrue(layoutNode.el.offsetHeight > 0)

            val fifthEl = (layoutNode.childAt(4) as DomWidgetNode).el
            assertTrue(fifthEl.classList.contains("birch-unplaced"))
            assertEquals("none", kotlinx.browser.window.getComputedStyle(fifthEl).display)

            placedState.value = 5
            harness.pump()
            layoutNode.flushRelayoutIfPending()
            assertFalse(fifthEl.classList.contains("birch-unplaced"))

            widthState.value = 360.dp
            harness.pump()
            layoutNode.flushRelayoutIfPending()
            assertEquals(340f, lastMaxWidth)

            harness.dispose()
            layoutNode.flushRelayoutIfPending()
        } finally {
            harness.dispose()
            mountContainer.remove()
        }
    }

    @Test
    fun domImageNodeDeduplicatesStyleUpdatesAndCancelsOnDeactivate() = runTest {
        ensureBirchWebBaseStyles(injectGlobalBodyStyles = false)
        val mountContainer = document.createElement("div") as HTMLElement
        document.body?.appendChild(mountContainer)

        val factory = DomWidgetFactory().apply { host = mountContainer }
        val harness = StandaloneRendererHarness(factory = factory, onClickButton = {})
        var immediateFetchCount = 0
        val sampleBytes = byteArrayOf(1, 2, 3, 4)
        val countingEngine = dev.babananick.birch.core.image.ImageNetworkEngine { _, _ ->
            immediateFetchCount++
            sampleBytes
        }
        val scaleState = androidx.compose.runtime.mutableStateOf(1f)
        val opacityState = androidx.compose.runtime.mutableStateOf(1f)

        try {
            harness.setContent {
                androidx.compose.runtime.CompositionLocalProvider(
                    dev.babananick.birch.core.image.LocalBirchImageNetworkEngine provides countingEngine,
                ) {
                    dev.babananick.birch.core.widgets.Image(
                        source = dev.babananick.birch.core.image.ImageSource.Remote("https://example.invalid/dedupe.png"),
                        modifier = Modifier.then(dev.babananick.birch.core.ui.ScaleElement(scaleState.value, scaleState.value)),
                        style = dev.babananick.birch.core.style.StyleSpec(opacity = opacityState.value),
                    )
                }
            }
            harness.pump()
            kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Main) {
                kotlinx.coroutines.yield()
                kotlinx.coroutines.yield()
            }
            assertEquals(1, immediateFetchCount)

            scaleState.value = 1.5f
            opacityState.value = 0.5f
            harness.pump()
            kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Main) {
                kotlinx.coroutines.yield()
                kotlinx.coroutines.yield()
            }
            assertEquals(1, immediateFetchCount)

            var started = 0
            var cancellations = 0
            val imageNode = factory.image() as DomImageNode
            imageNode.networkEngine = dev.babananick.birch.core.image.ImageNetworkEngine { _, _ ->
                started++
                try {
                    kotlinx.coroutines.awaitCancellation()
                } catch (ce: kotlinx.coroutines.CancellationException) {
                    cancellations++
                    throw ce
                }
            }
            imageNode.source = dev.babananick.birch.core.image.ImageSource.Remote("https://example.invalid/slow.png")
            imageNode.onInserted()
            kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Main) {
                kotlinx.coroutines.yield()
                kotlinx.coroutines.yield()
            }
            assertEquals(1, started)

            imageNode.onDeactivate()
            kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Main) {
                kotlinx.coroutines.yield()
                kotlinx.coroutines.yield()
            }
            assertEquals(1, cancellations)

            imageNode.onReuse()
            kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Main) {
                kotlinx.coroutines.yield()
                kotlinx.coroutines.yield()
            }
            assertEquals(2, started)
            imageNode.onRelease()
        } finally {
            harness.dispose()
            mountContainer.remove()
        }
    }

    @Test
    fun domNestedDialogOpensOnInsertBottomUpAndLazySlotDisposesCleanly() = runTest {
        ensureBirchWebBaseStyles(injectGlobalBodyStyles = false)
        val mountContainer = document.createElement("div") as HTMLElement
        mountContainer.style.width = "320px"
        mountContainer.style.height = "240px"
        document.body?.appendChild(mountContainer)

        val factory = DomWidgetFactory().apply { host = mountContainer }
        val harness = StandaloneRendererHarness(factory = factory, onClickButton = {})
        val itemsState = androidx.compose.runtime.mutableStateOf(listOf(0, 1))
        val engine = dev.babananick.birch.core.image.ImageNetworkEngine { _, _ -> byteArrayOf(7, 8, 9) }

        try {
            harness.setContent {
                androidx.compose.runtime.CompositionLocalProvider(
                    dev.babananick.birch.core.image.LocalBirchImageNetworkEngine provides engine,
                ) {
                    Column {
                        dev.babananick.birch.core.widgets.BasicDialog(visible = true, onDismissRequest = {}) {
                            Text("Nested Dialog")
                        }
                        dev.babananick.birch.core.lazy.LazyColumn(
                            modifier = Modifier.then(dev.babananick.birch.core.ui.SizeElement(300.dp, 180.dp)),
                        ) {
                            items(itemsState.value.size, key = { idx -> "item-${itemsState.value[idx]}" }) { idx ->
                                Column {
                                    dev.babananick.birch.core.widgets.Layout {
                                        Text("Slot $idx")
                                    }
                                    dev.babananick.birch.core.widgets.Image(
                                        source = dev.babananick.birch.core.image.ImageSource.Remote("https://example.invalid/slot-$idx.png"),
                                    )
                                }
                            }
                        }
                    }
                }
            }
            harness.pump()
            kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Main) {
                kotlinx.coroutines.yield()
            }

            val rootCol = harness.root.childAt(0)
            val dialogNode = rootCol.childAt(0) as DomDialogNode
            assertTrue(dialogNode.el.hasAttribute("open"))

            // Shrink -> pool -> grow back -> reuse -> dispose
            itemsState.value = emptyList()
            harness.pump()
            itemsState.value = listOf(0, 1)
            harness.pump()
            harness.dispose()
            assertFalse(dialogNode.el.hasAttribute("open"))
        } finally {
            harness.dispose()
            mountContainer.remove()
        }
    }
}
