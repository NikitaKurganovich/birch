package dev.babananick.birch.web

import dev.babananick.birch.core.BirchNode
import dev.babananick.birch.core.BirchNodeKind
import dev.babananick.birch.core.style.StyleSpec
import dev.babananick.birch.core.ui.Alignment2D
import dev.babananick.birch.core.ui.Arrangement
import dev.babananick.birch.core.ui.FontWeight
import dev.babananick.birch.core.ui.Modifier
import dev.babananick.birch.core.ui.TextStyle
import dev.babananick.birch.core.ui.absolutePadding
import dev.babananick.birch.core.ui.padding
import dev.babananick.birch.core.ui.safeArea
import dev.babananick.birch.core.ui.scale
import dev.babananick.birch.core.ui.grow
import dev.babananick.birch.core.ui.size
import dev.babananick.birch.core.ui.width
import dev.babananick.birch.core.ui.height
import dev.babananick.birch.core.ui.dp
import dev.babananick.birch.core.layout.BirchLayoutResult
import dev.babananick.birch.core.layout.BirchMeasurable
import dev.babananick.birch.core.layout.LayoutConstraints
import dev.babananick.birch.core.layout.LayoutPolicy
import dev.babananick.birch.core.layout.layout
import dev.babananick.birch.core.widgets.Box
import dev.babananick.birch.core.widgets.Button
import dev.babananick.birch.core.widgets.Column
import dev.babananick.birch.core.widgets.FlowRow
import dev.babananick.birch.core.widgets.Layout
import dev.babananick.birch.core.widgets.Row
import dev.babananick.birch.core.widgets.Spacer
import dev.babananick.birch.core.widgets.Text
import dev.babananick.birch.interop.BirchScreen
import dev.babananick.birch.test.RendererContractHarness
import dev.babananick.birch.test.RendererContractTest
import dev.babananick.birch.test.StandaloneRendererHarness
import androidx.compose.runtime.mutableStateOf
import kotlinx.browser.document
import kotlinx.coroutines.test.runTest
import org.w3c.dom.HTMLElement
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertFailsWith
import kotlin.test.assertNotNull
import kotlin.test.assertSame
import kotlin.test.assertTrue

class DomRendererTest : RendererContractTest() {

    @Test
    fun customLayoutRepositionsChildrenWhenInheritedDirectionChanges() = runTest {
        val harness = createHarness()
        try {
            harness.setContent {
                Column {
                    Layout(
                        modifier = Modifier.size(160.dp, 50.dp)
                            .padding(start = 12.dp).absolutePadding(left = 5.dp),
                        measurePolicy = RecordingPolicy(100f, 40f),
                    ) {
                        Spacer(Modifier.size(20.dp, 10.dp))
                    }
                }
            }
            harness.pump()
            val column = harness.root.childAt(0)
            val child = column.childAt(0).childAt(0)
            val css = kotlinx.browser.window.getComputedStyle(child.domEl)
            assertEquals("17px", css.getPropertyValue("left"))
            column.domEl.setAttribute("dir", "rtl")
            assertEquals("5px", css.getPropertyValue("left"))
            column.domEl.setAttribute("dir", "ltr")
            assertEquals("17px", css.getPropertyValue("left"))
        } finally {
            harness.dispose()
        }
    }

    @Test
    fun mixedLogicalAndAbsolutePaddingUpdatesOnRtlDirectionChange() = runTest {
        val harness = createHarness()
        try {
            harness.setContent {
                Column {
                    Text("rtl", modifier = Modifier.padding(start = 12.dp).absolutePadding(left = 5.dp))
                }
            }
            val column = harness.root.childAt(0)
            val text = column.childAt(0)
            val css = kotlinx.browser.window.getComputedStyle(text.domEl)
            assertEquals("17px / 0px", css.getPropertyValue("padding-left") + " / " + css.getPropertyValue("padding-right"))

            text.domEl.setAttribute("dir", "rtl")
            assertEquals("5px / 12px", css.getPropertyValue("padding-left") + " / " + css.getPropertyValue("padding-right"))

            text.domEl.setAttribute("dir", "ltr")
            assertEquals("17px / 0px", css.getPropertyValue("padding-left") + " / " + css.getPropertyValue("padding-right"))

            text.domEl.removeAttribute("dir")
            column.domEl.setAttribute("dir", "rtl")
            assertEquals("5px / 12px", css.getPropertyValue("padding-left") + " / " + css.getPropertyValue("padding-right"))
        } finally {
            harness.dispose()
        }
    }

    @Test
    fun lazyColumnViewportSubtractsAbsoluteAndSafeAreaPadding() = runTest {
        val harness = createHarness()
        try {
            harness.setContent {
                dev.babananick.birch.core.lazy.LazyColumn(
                    modifier = Modifier.size(200.dp, 100.dp).absolutePadding(top = 10.dp, bottom = 10.dp),
                ) { items(30) { Text("item $it") } }
                dev.babananick.birch.core.lazy.LazyRow(
                    modifier = Modifier
                        .size(200.dp, 100.dp)
                        .padding(start = 12.dp, end = 8.dp)
                        .absolutePadding(left = 5.dp, right = 5.dp)
                        .safeArea(top = false, bottom = false, start = true, end = false),
                ) { items(10) { Text("col $it") } }
            }
            harness.pump()
            val vNode = harness.root.childAt(0) as DomLazyListNode
            assertEquals(100, vNode.el.clientHeight)
            assertEquals(80f, vNode.viewport.viewportSize)

            val hNode = harness.root.childAt(1) as DomLazyListNode
            assertTrue(hNode.el.hasAttribute("data-birch-pad"))
            assertEquals(200, hNode.el.clientWidth)
            assertEquals(170f, hNode.viewport.viewportSize)
        } finally {
            harness.dispose()
        }
    }

    @Test
    fun chainedGrowUsesLastWeight() {
        val harness = createHarness()
        try {
            harness.setContent {
                Column { Text("growing", modifier = Modifier.grow(1f).grow(3f)) }
            }
            val text = harness.root.childAt(0).childAt(0)
            assertEquals("3", text.domEl.style.getPropertyValue("flex-grow"))
        } finally {
            harness.dispose()
        }
    }

    @Test
    fun chainedBoxAlignmentUsesLastAnchor() {
        val harness = createHarness()
        try {
            harness.setContent {
                Box {
                    Text("anchored", modifier = Modifier.align(Alignment2D.TopStart).align(Alignment2D.BottomEnd))
                }
            }
            val text = harness.root.childAt(0).childAt(0)
            assertEquals("end", text.domEl.style.getPropertyValue("justify-self"))
            assertEquals("end", text.domEl.style.getPropertyValue("align-self"))
        } finally {
            harness.dispose()
        }
    }

    @Test
    fun identityScaleClearsEarlierScale() = runTest {
        val harness = createHarness()
        val resetScale = mutableStateOf(false)
        try {
            harness.setContent {
                val scaled = Modifier.scale(2f)
                Text("scaled", modifier = if (resetScale.value) scaled.scale(1f) else scaled)
            }
            val text = harness.root.childAt(0)
            assertTrue(text.domEl.style.getPropertyValue("scale").isNotEmpty())

            resetScale.value = true
            harness.pump()
            assertEquals("", text.domEl.style.getPropertyValue("scale"))
        } finally {
            harness.dispose()
        }
    }

    @Test
    fun logicalPaddingFollowsDirectionAndAbsolutePaddingUsesPhysicalSides() = runTest {
        val harness = createHarness()
        val padding = mutableStateOf(Modifier.padding(start = 12.dp, top = 4.dp, end = 6.dp, bottom = 8.dp))
        try {
            harness.setContent { Text("padded", modifier = padding.value) }
            val text = harness.root.childAt(0)
            val css = text.domEl.style
            assertEquals("12px", css.getPropertyValue("padding-inline-start"))
            assertEquals("6px", css.getPropertyValue("padding-inline-end"))
            assertEquals("4px", css.getPropertyValue("padding-top"))
            assertEquals("8px", css.getPropertyValue("padding-bottom"))

            text.domEl.setAttribute("dir", "rtl")
            val computed = kotlinx.browser.window.getComputedStyle(text.domEl)
            assertEquals("12px", computed.getPropertyValue("padding-right"))
            assertEquals("6px", computed.getPropertyValue("padding-left"))

            padding.value = Modifier.absolutePadding(left = 10.dp, right = 20.dp)
            harness.pump()
            assertEquals("0px 20px 0px 10px", css.getPropertyValue("padding"))
            assertEquals("", css.getPropertyValue("padding-inline-start"))
            assertEquals("", css.getPropertyValue("padding-inline-end"))

            padding.value = Modifier
            harness.pump()
            assertEquals("", css.getPropertyValue("padding"))
        } finally {
            harness.dispose()
        }
    }

    @Test
    fun buttonAndColumnTextStylesReachDescendantText() {
        val harness = createHarness()
        try {
            harness.setContent {
                Button(onClick = {}, style = StyleSpec(textStyle = TextStyle(fontWeight = FontWeight.Bold))) {
                    Column(style = StyleSpec(textStyle = TextStyle(fontSize = 18.dp))) {
                        Text("styled")
                    }
                }
            }
            val text = harness.root.childAt(0).childAt(0).childAt(0)
            assertEquals("700", text.domEl.style.getPropertyValue("font-weight"))
            assertEquals("18px", text.domEl.style.getPropertyValue("font-size"))
        } finally {
            harness.dispose()
        }
    }

    @Test
    fun siblingFailureRetiresWebSlotAndTokenOperations() {
        for (isolation in listOf(BirchStyleIsolation.ScopedLightDom, BirchStyleIsolation.ShadowDom)) {
            val container = document.createElement("div") as HTMLElement
            document.body?.appendChild(container)
            val screen = BirchScreen<Unit, Unit>("web-survivor") { _, _ -> Text("alive") }
            val handle = screen.mountWeb(container, Unit, Unit, BirchWebMountOptions(styleIsolation = isolation))
            try {
                val factory = DomWidgetFactory(embedded = true).apply {
                    host = document.createElement("div") as HTMLElement
                }
                assertFailsWith<IllegalStateException> {
                    BirchWebRuntime.runtime.mount(factory) { error("sibling failed") }
                }
                val lateSlot = document.createElement("div") as HTMLElement
                handle.setSlot("late", lateSlot)
                handle.setThemeToken("late", "red")
                assertFalse(container.contains(lateSlot))
                assertEquals("", handle.rootElement.style.getPropertyValue("--birch-late"))
            } finally {
                handle.dispose()
                container.remove()
            }
        }
    }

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
            onClickButton = { it.domEl.click() },
            nativeChildTextsVerifier = { containerNode, expectedTexts ->
                val el = containerNode.domEl
                val actualTexts = (0 until el.children.length).map { idx ->
                    el.children.item(idx)?.textContent
                }
                assertEquals(expectedTexts, actualTexts)
            },
            nativeChildOrderVerifier = { containerNode, expectedChildren ->
                val el = containerNode.domEl
                expectedChildren.forEachIndexed { idx, child ->
                    assertSame(child.domEl, el.children.item(idx))
                }
            },
            detachedVerifier = { node ->
                val el = node.domEl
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
            override fun mount(container: HTMLElement, node: BirchNode) {
                mountCount++
            }
            override fun update(container: HTMLElement, node: BirchNode) = Unit
            override fun unmount(container: HTMLElement, node: BirchNode) {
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
                val lateSlot = document.createElement("div") as HTMLElement
                handle.setSlot("late", lateSlot)
                handle.setThemeToken("late", "red")
                assertFalse(mountContainer.contains(lateSlot))
                assertEquals("", handle.rootElement.style.getPropertyValue("--birch-late"))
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

            val scrollNode = harness.root.childAt(0)
            val layoutNode = scrollNode.childAt(0)
            layoutNode.flushDomLayout()

            assertEquals(280f, lastMaxWidth)
            assertEquals(Float.POSITIVE_INFINITY, lastMaxHeight)
            assertTrue(layoutNode.domEl.offsetWidth > 0)
            assertTrue(layoutNode.domEl.offsetHeight > 0)

            val fifthEl = layoutNode.childAt(4).domEl
            assertTrue(fifthEl.classList.contains("birch-unplaced"))
            assertEquals("none", kotlinx.browser.window.getComputedStyle(fifthEl).display)

            placedState.value = 5
            harness.pump()
            layoutNode.flushDomLayout()
            assertFalse(fifthEl.classList.contains("birch-unplaced"))

            widthState.value = 360.dp
            harness.pump()
            layoutNode.flushDomLayout()
            assertEquals(340f, lastMaxWidth)

            harness.dispose()
            layoutNode.flushDomLayout()
        } finally {
            harness.dispose()
            mountContainer.remove()
        }
    }

    @Test
    fun domLayoutNodeUsesBoundedParentSiblingsGapsAndPreservesScope() = layoutTest(240, 160) { f ->
        val policy = f.policy(320f, 210f)
        f.harness.setContent {
            Column(Modifier.size(240.dp, 160.dp), arrangement = Arrangement.spacedBy(10.dp)) {
                Spacer(Modifier.size(40.dp, 30.dp))
                Layout(measurePolicy = policy) { Spacer(Modifier.size(40.dp, 210.dp)) }
                Spacer(Modifier.size(40.dp, 20.dp))
            }
        }
        f.harness.pump()
        val layout = f.harness.root.childAt(0).childAt(1)
        layout.flushDomLayout()
        // 160 - 30 - 20 - 2*10 gap = 90
        assertEquals(240f, policy.maxWidth)
        assertEquals(90f, policy.maxHeight)
        // Placement scope reports the policy's own result, unclamped.
        assertEquals(320f, policy.scopeWidth)
        assertEquals(210f, policy.scopeHeight)
        assertEquals(240, layout.domEl.offsetWidth)
        assertEquals(90, layout.domEl.offsetHeight)
        assertFalse(layout.domEl.style.getPropertyValue("overflow") == "hidden")
    }

    @Test
    fun domLayoutNodeClampsTrueZeroRemainingSpace() = layoutTest(240, 100) { f ->
        val policy = f.policy(200f, 210f)
        f.harness.setContent {
            Column(Modifier.size(240.dp, 100.dp)) {
                Spacer(Modifier.size(40.dp, 60.dp))
                Layout(measurePolicy = policy) {}
                Spacer(Modifier.size(40.dp, 50.dp))
            }
        }
        f.harness.pump()
        val layout = f.harness.root.childAt(0).childAt(1)
        layout.flushDomLayout()
        assertEquals(240f, policy.maxWidth)
        assertEquals(0f, policy.maxHeight)
        assertEquals(210f, policy.scopeHeight)
        assertEquals(0, layout.domEl.offsetHeight)
        assertEquals("0px", layout.domEl.style.height)
    }

    @Test
    fun domLayoutNodeKeepsAutoParentAxisUnboundedAndCapsExplicitPreferred() = layoutTest(240, 400) { f ->
        val autoPolicy = f.policy(200f, 210f)
        val explicitPolicy = f.policy(300f, 160f)
        f.harness.setContent {
            Column {
                Layout(measurePolicy = autoPolicy) { Spacer(Modifier.size(40.dp, 50.dp)) }
                Layout(Modifier.size(300.dp, 160.dp), measurePolicy = explicitPolicy) {
                    Spacer(Modifier.size(40.dp, 50.dp))
                }
            }
        }
        f.harness.pump()
        val column = f.harness.root.childAt(0)
        val autoLayout = column.childAt(0)
        val explicitLayout = column.childAt(1)
        autoLayout.flushDomLayout()
        explicitLayout.flushDomLayout()
        assertEquals(240f, autoPolicy.maxWidth)
        assertEquals(Float.POSITIVE_INFINITY, autoPolicy.maxHeight)
        assertEquals(210, autoLayout.domEl.offsetHeight)
        // Explicit width is preferred (300) but capped by the 240px parent;
        // the content-driven auto parent keeps explicit height (160).
        assertEquals(240f, explicitPolicy.maxWidth)
        assertEquals(160f, explicitPolicy.maxHeight)
        assertEquals(300f, explicitPolicy.scopeWidth)
        assertEquals("240px", explicitLayout.domEl.style.width)
        assertEquals("160px", explicitLayout.domEl.style.height)
        assertEquals(240, explicitLayout.domEl.offsetWidth)
        assertEquals(160, explicitLayout.domEl.offsetHeight)
    }

    @Test
    fun domLayoutNodeInvalidatesOnSiblingOnlySizeChange() = layoutTest(240, 160) { f ->
        val siblingHeight = mutableStateOf(30.dp)
        val policy = f.policy(100f, 100f)
        f.harness.setContent {
            Column(Modifier.size(240.dp, 160.dp)) {
                Spacer(Modifier.size(40.dp, siblingHeight.value))
                Layout(measurePolicy = policy) {}
            }
        }
        f.harness.pump()
        val layout = f.harness.root.childAt(0).childAt(1)
        layout.flushDomLayout()
        assertEquals(130f, policy.maxHeight)
        assertEquals(100, layout.domEl.offsetHeight)
        // Parent/layout box sizes stay identical; only the previous sibling changes.
        siblingHeight.value = 80.dp
        f.harness.pump()
        layout.flushDomLayout()
        assertEquals(80f, policy.maxHeight)
        assertEquals(80, layout.domEl.offsetHeight)
        assertEquals("80px", layout.domEl.style.height)
    }

    @Test
    fun domLayoutNodeInvalidatesOnSiblingInsertionAndRemoval() = layoutTest(240, 160) { f ->
        val extra = mutableStateOf(false)
        val policy = f.policy(100f, 100f)
        f.harness.setContent {
            Column(Modifier.size(240.dp, 160.dp), arrangement = Arrangement.spacedBy(10.dp)) {
                Spacer(Modifier.size(40.dp, 30.dp))
                if (extra.value) Spacer(Modifier.size(40.dp, 40.dp))
                Layout(measurePolicy = policy) {}
            }
        }
        f.harness.pump()
        val column = f.harness.root.childAt(0)
        val layout = column.children.single { it.kind == BirchNodeKind.Layout }
        layout.flushDomLayout()
        // 160 - 30 - 10 gap = 120
        assertEquals(120f, policy.maxHeight)
        extra.value = true
        f.harness.pump()
        layout.flushDomLayout()
        // 160 - 30 - 40 - 2*10 gap = 70
        assertEquals(70f, policy.maxHeight)
        extra.value = false
        f.harness.pump()
        layout.flushDomLayout()
        assertEquals(120f, policy.maxHeight)
    }

    @Test
    fun domLayoutNodeIgnoresGrowingSiblingAllocationInBase() = layoutTest(240, 160) { f ->
        val policy = f.policy(100f, 100f)
        f.harness.setContent {
            Column(Modifier.size(240.dp, 160.dp)) {
                Spacer(Modifier.size(40.dp, 30.dp))
                Spacer(Modifier.width(40.dp).grow(1f))
                Layout(measurePolicy = policy) {}
            }
        }
        f.harness.pump()
        val column = f.harness.root.childAt(0)
        val header = column.childAt(0)
        val growSpacer = column.childAt(1)
        val layout = column.childAt(2)
        layout.flushDomLayout()
        // 160 - 30 header - 0 baseline for growing Spacer = 130.
        assertEquals(130f, policy.maxHeight)
        assertEquals(30, header.domEl.offsetHeight)
        assertEquals(30, growSpacer.domEl.offsetHeight)
        assertEquals("1", growSpacer.domEl.style.getPropertyValue("flex-grow"))
        assertEquals("", growSpacer.domEl.style.getPropertyValue("flex-shrink"))
    }

    @Test
    fun domLayoutNodeUsesRowAxisAndTracksParentResize() = layoutTest(500, 200) { f ->
        val rowWidth = mutableStateOf(240.dp)
        val policy = f.policy(100f, 30f)
        f.harness.setContent {
            Row(Modifier.size(rowWidth.value, 80.dp), arrangement = Arrangement.spacedBy(10.dp)) {
                Spacer(Modifier.size(50.dp, 20.dp))
                Spacer(Modifier.grow(1f))
                Layout(measurePolicy = policy) {}
            }
        }
        f.harness.pump()
        val row = f.harness.root.childAt(0)
        val layout = row.childAt(2)
        layout.flushDomLayout()
        // 240 - 50 - 0 grow-Spacer base - 2*10 gaps = 170.
        assertEquals(170f, policy.maxWidth)
        assertEquals(80f, policy.maxHeight)
        assertEquals(30, layout.domEl.offsetHeight)
        rowWidth.value = 400.dp
        f.harness.pump()
        layout.flushDomLayout()
        assertEquals(330f, policy.maxWidth)
    }

    @Test
    fun domLayoutNodeCapsAndRestoresExplicitPreferredOnParentResize() = layoutTest(500, 400) { f ->
        val parentWidth = mutableStateOf(240.dp)
        val parentHeight = mutableStateOf(160.dp)
        val policy = f.policy(320f, 210f)
        f.harness.setContent {
            Column(Modifier.size(parentWidth.value, parentHeight.value)) {
                Layout(Modifier.size(300.dp, 200.dp), measurePolicy = policy) {}
            }
        }
        f.harness.pump()
        val layout = f.harness.root.childAt(0).childAt(0)
        layout.flushDomLayout()
        assertEquals(240f, policy.maxWidth)
        assertEquals(160f, policy.maxHeight)
        assertEquals(320f, policy.scopeWidth)
        assertEquals(210f, policy.scopeHeight)
        assertEquals("240px", layout.domEl.style.width)
        assertEquals("160px", layout.domEl.style.height)
        parentWidth.value = 400.dp
        parentHeight.value = 220.dp
        f.harness.pump()
        layout.flushDomLayout()
        assertEquals(300f, policy.maxWidth)
        assertEquals(200f, policy.maxHeight)
        assertEquals("300px", layout.domEl.style.width)
        assertEquals("200px", layout.domEl.style.height)
        assertEquals(300, layout.domEl.offsetWidth)
        assertEquals(200, layout.domEl.offsetHeight)
    }

    @Test
    fun domLayoutNodeAppliesEffectivePreferredBeforeIntrinsicReads() = layoutTest(200, 400) { f ->
        val policy = f.policy(100f, 100f)
        f.harness.setContent {
            Column(Modifier.size(200.dp, 400.dp)) {
                Layout(Modifier.size(300.dp, 200.dp), measurePolicy = policy) {
                    Text("word ".repeat(120))
                }
            }
        }
        f.harness.pump()
        val layout = f.harness.root.childAt(0).childAt(0)
        layout.flushDomLayout()
        assertEquals(200f, policy.maxWidth)
        // Block text measured under the capped 200px layout, not stale 300px.
        assertEquals(200f, policy.firstIntrinsicWidth)
        assertEquals(200, layout.domEl.offsetWidth)
    }

    @Test
    fun domLayoutNodeKeepsPolicySizeForGrowInAutoHeightColumn() = layoutTest(240, 400) { f ->
        val policy = f.policy(100f, 100f)
        f.harness.setContent {
            Column {
                Layout(Modifier.grow(1f), measurePolicy = policy) {}
            }
        }
        f.harness.pump()
        val layout = f.harness.root.childAt(0).childAt(0)
        layout.flushDomLayout()
        // An auto-height parent does not bound the main axis, so the policy size
        // must be published instead of leaving the grow child with no intrinsic box.
        assertEquals(Float.POSITIVE_INFINITY, policy.maxHeight)
        assertEquals("100px", layout.domEl.style.height)
        assertEquals(100, layout.domEl.offsetHeight)
        assertEquals("1", layout.domEl.style.getPropertyValue("flex-grow"))
    }

    @Test
    fun domLayoutNodeRestoresCappedGrowOnParentResize() = layoutTest(500, 500) { f ->
        val parentHeight = mutableStateOf(160.dp)
        val policy = f.policy(320f, 210f)
        f.harness.setContent {
            Column(Modifier.size(240.dp, parentHeight.value)) {
                Layout(Modifier.size(300.dp, 200.dp).grow(1f), measurePolicy = policy) {}
            }
        }
        f.harness.pump()
        val layout = f.harness.root.childAt(0).childAt(0)
        layout.flushDomLayout()
        // The explicit 200px preferred height is capped to the 160px parent, and
        // the bound comes from the parent, not this layout's old used size.
        assertEquals(240f, policy.maxWidth)
        assertEquals(160f, policy.maxHeight)
        assertEquals("160px", layout.domEl.style.height)
        assertEquals(160, layout.domEl.offsetHeight)
        parentHeight.value = 400.dp
        f.harness.pump()
        layout.flushDomLayout()
        assertEquals(200f, policy.maxHeight)
        assertEquals("200px", layout.domEl.style.height)
        // CSS flex-grow then takes the published 200px base up to the parent height.
        assertEquals(400, layout.domEl.offsetHeight)
    }

    @Test
    fun domLayoutNodeKeepsFlowGrowWeightForCss() = layoutTest(240, 200) { f ->
        val policy = f.policy(100f, 30f)
        f.harness.setContent {
            FlowRow(Modifier.size(240.dp, 200.dp)) {
                Layout(Modifier.grow(1f), measurePolicy = policy) {}
            }
        }
        f.harness.pump()
        val layout = f.harness.root.childAt(0).childAt(0)
        layout.flushDomLayout()
        assertEquals("1", layout.domEl.style.getPropertyValue("flex-grow"))
        assertTrue(policy.maxWidth > 0f)
    }

    @Test
    fun domLayoutNodeLeavesInlineAutoRootHeightUnbounded() = layoutTest(240, 300) { f ->
        f.container.style.height = "auto"
        val policy = f.policy(200f, 210f)
        f.harness.setContent { Layout(measurePolicy = policy) {} }
        f.harness.pump()
        val layout = f.harness.root.childAt(0)
        layout.flushDomLayout()
        assertEquals(240f, policy.maxWidth)
        assertEquals(Float.POSITIVE_INFINITY, policy.maxHeight)
        assertEquals("210px", layout.domEl.style.height)
        assertEquals(210, layout.domEl.offsetHeight)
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
            val imageNode = factory.createNode(BirchNodeKind.Image)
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
            val dialogNode = rootCol.childAt(0)
            assertTrue(dialogNode.domEl.hasAttribute("open"))

            // Shrink -> pool -> grow back -> reuse -> dispose
            itemsState.value = emptyList()
            harness.pump()
            itemsState.value = listOf(0, 1)
            harness.pump()
            harness.dispose()
            assertFalse(dialogNode.domEl.hasAttribute("open"))
        } finally {
            harness.dispose()
            mountContainer.remove()
        }
    }

    @Test
    fun scrollableLayoutKeepsCellsContainedInScrollViewport() = runTest {
        ensureBirchWebBaseStyles(injectGlobalBodyStyles = false)
        val mountContainer = (document.createElement("div") as HTMLElement).apply {
            style.width = "400px"
            style.height = "300px"
            document.body?.appendChild(this)
        }
        val factory = DomWidgetFactory().apply { host = mountContainer }
        val harness = StandaloneRendererHarness(factory, onClickButton = {})
        val policy = dev.babananick.birch.core.layout.LayoutPolicy { measurables, constraints ->
            val availW = if (constraints.hasBoundedWidth) constraints.maxWidth else 0f
            val cols = 3
            val gap = 8f
            val cellH = 40f
            val cellW = ((availW - gap * (cols - 1)) / cols).coerceAtLeast(0f)
            val placeables = measurables.map { m ->
                m.measure(dev.babananick.birch.core.layout.LayoutConstraints(0f, cellW, 0f, Float.POSITIVE_INFINITY))
            }
            val rows = (placeables.size + cols - 1) / cols
            val totalH = rows * cellH + (rows - 1) * gap
            dev.babananick.birch.core.layout.layout(availW, totalH) {
                placeables.forEachIndexed { i, p ->
                    val r = i / cols
                    val c = i % cols
                    p.place(c * (cellW + gap), r * (cellH + gap), cellW, cellH)
                }
            }
        }
        try {
            harness.setContent {
                Column(modifier = Modifier.size(width = 400.dp, height = 300.dp)) {
                    Spacer(modifier = Modifier.height(100.dp))
                    dev.babananick.birch.core.widgets.ScrollableLayout(
                        modifier = Modifier.size(width = 300.dp, height = 200.dp),
                        measurePolicy = policy,
                    ) {
                        repeat(60) { idx -> Text("item-$idx") }
                    }
                }
            }
            harness.pump()

            val column = harness.root.childAt(0)
            val header = column.childAt(0)
            val scrollNode = column.childAt(1)
            val layoutNode = scrollNode.childAt(0)
            layoutNode.flushDomLayout()

            // The custom layout must keep its relative containing block.
            val layoutEl = layoutNode.domEl
            assertEquals("relative", kotlinx.browser.window.getComputedStyle(layoutEl).position)

            // The viewport must overflow and scroll.
            val scrollEl = scrollNode.domEl
            assertTrue(scrollEl.scrollHeight > scrollEl.clientHeight)
            assertEquals("auto", kotlinx.browser.window.getComputedStyle(scrollEl).overflowY)

            // Deep cells must be absolutely positioned against the custom layout,
            // which is the scrollable content, not against an outer/initial containing block.
            val deepCell = layoutNode.childAt(59).domEl
            assertEquals("absolute", kotlinx.browser.window.getComputedStyle(deepCell).position)
            assertSame(layoutEl, deepCell.offsetParent)

            // First cell must start at the viewport top (within 1px).
            val viewportRect = scrollEl.getBoundingClientRect()
            val firstCell = layoutNode.childAt(0).domEl
            val firstRectBefore = firstCell.getBoundingClientRect()
            assertTrue(kotlin.math.abs(firstRectBefore.top - viewportRect.top) <= 1.0,
                "first cell top=${firstRectBefore.top} viewport top=${viewportRect.top}")

            // After scrolling by 150px, the first cell moves up by ~150px and the
            // containing block stays the custom layout (in-scroll), not the document body.
            scrollEl.scrollTop = 150.0
            assertTrue(scrollEl.scrollTop > 0)
            assertSame(layoutEl, deepCell.offsetParent)
            val firstRectAfter = firstCell.getBoundingClientRect()
            val delta = firstRectBefore.top - firstRectAfter.top
            assertTrue(kotlin.math.abs(delta - 150.0) <= 5.0, "cell moved by $delta after 150px scroll")

            // A point inside the header region (above the viewport) must not land inside the layout.
            val headerRect = header.domEl.getBoundingClientRect()
            val pointX = headerRect.left + 10.0
            val pointY = headerRect.top + 10.0
            val hit = document.elementFromPoint(pointX, pointY)
            assertTrue(hit != null && !layoutEl.contains(hit),
                "header hit must not be inside layout element (hit=$hit)")
        } finally {
            harness.dispose()
            mountContainer.remove()
        }
    }

    @Test
    fun nestedCustomLayoutKeepsAbsoluteContainingBlock() = runTest {
        ensureBirchWebBaseStyles(injectGlobalBodyStyles = false)
        val mountContainer = (document.createElement("div") as HTMLElement).apply {
            style.width = "300px"
            style.height = "300px"
            document.body?.appendChild(this)
        }
        val factory = DomWidgetFactory().apply { host = mountContainer }
        val harness = StandaloneRendererHarness(factory, onClickButton = {})
        val outerPolicy = dev.babananick.birch.core.layout.LayoutPolicy { measurables, constraints ->
            if (measurables.isEmpty()) {
                return@LayoutPolicy dev.babananick.birch.core.layout.layout(constraints.maxWidth, 100f) {}
            }
            val child = measurables.first()
            val p = child.measure(dev.babananick.birch.core.layout.LayoutConstraints(0f, constraints.maxWidth, 0f, 100f))
            dev.babananick.birch.core.layout.layout(constraints.maxWidth, 100f) {
                p.place(0f, 0f, p.width, 100f)
            }
        }
        val innerPolicy = dev.babananick.birch.core.layout.LayoutPolicy { measurables, constraints ->
            if (measurables.isEmpty()) {
                return@LayoutPolicy dev.babananick.birch.core.layout.layout(100f, 40f) {}
            }
            val child = measurables.first()
            val p = child.measure(dev.babananick.birch.core.layout.LayoutConstraints(0f, 100f, 0f, 40f))
            dev.babananick.birch.core.layout.layout(100f, 40f) {
                p.place(0f, 0f, 100f, 40f)
            }
        }
        try {
            harness.setContent {
                Layout(
                    measurePolicy = outerPolicy,
                    modifier = Modifier.size(width = 300.dp, height = 100.dp),
                ) {
                    Layout(
                        measurePolicy = innerPolicy,
                        modifier = Modifier.size(width = 100.dp, height = 40.dp),
                    ) {
                        Text("grandchild")
                    }
                }
            }
            harness.pump()

            val outer = harness.root.childAt(0)
            val nested = outer.childAt(0)
            outer.flushDomLayout()
            nested.flushDomLayout()

            // The nested layout is absolutely placed by the outer layout (intentional).
            assertEquals("absolute", kotlinx.browser.window.getComputedStyle(nested.domEl).position)

            // The nested layout's grandchild must resolve its containing block to the
            // nested layout element, not to an outer ancestor.
            val grandchild = nested.childAt(0).domEl
            assertEquals("absolute", kotlinx.browser.window.getComputedStyle(grandchild).position)
            assertSame(nested.domEl, grandchild.offsetParent)
        } finally {
            harness.dispose()
            mountContainer.remove()
        }
    }

    @Test
    fun nestedLayoutResetClearsStaleAbsoluteThenOuterRelayoutRestoresIt() = runTest {
        ensureBirchWebBaseStyles(injectGlobalBodyStyles = false)
        val mountContainer = (document.createElement("div") as HTMLElement).apply {
            style.width = "300px"
            style.height = "300px"
            document.body?.appendChild(this)
        }
        val factory = DomWidgetFactory().apply { host = mountContainer }
        val harness = StandaloneRendererHarness(factory, onClickButton = {})
        val outerPolicy = dev.babananick.birch.core.layout.LayoutPolicy { measurables, constraints ->
            if (measurables.isEmpty()) {
                return@LayoutPolicy dev.babananick.birch.core.layout.layout(constraints.maxWidth, 100f) {}
            }
            val child = measurables.first()
            val p = child.measure(dev.babananick.birch.core.layout.LayoutConstraints(0f, constraints.maxWidth, 0f, 100f))
            dev.babananick.birch.core.layout.layout(constraints.maxWidth, 100f) {
                p.place(0f, 0f, p.width, 100f)
            }
        }
        val innerPolicy = dev.babananick.birch.core.layout.LayoutPolicy { measurables, constraints ->
            if (measurables.isEmpty()) {
                return@LayoutPolicy dev.babananick.birch.core.layout.layout(100f, 40f) {}
            }
            val child = measurables.first()
            val p = child.measure(dev.babananick.birch.core.layout.LayoutConstraints(0f, 100f, 0f, 40f))
            dev.babananick.birch.core.layout.layout(100f, 40f) {
                p.place(0f, 0f, 100f, 40f)
            }
        }
        try {
            harness.setContent {
                Layout(
                    measurePolicy = outerPolicy,
                    modifier = Modifier.size(width = 300.dp, height = 100.dp),
                ) {
                    Layout(
                        measurePolicy = innerPolicy,
                        modifier = Modifier.size(width = 100.dp, height = 40.dp),
                    ) {
                        Text("grandchild")
                    }
                }
            }
            harness.pump()

            val outer = harness.root.childAt(0)
            val nested = outer.childAt(0)
            outer.flushDomLayout()
            nested.flushDomLayout()

            // The nested layout is absolutely placed by the outer layout (intentional).
            assertEquals("absolute", kotlinx.browser.window.getComputedStyle(nested.domEl).position)

            // Resetting placement (e.g. the nested layout moving into a Column) must
            // clear the stale absolute position AND leave the relative containing block.
            resetChildPlacement(nested)
            assertEquals("relative", kotlinx.browser.window.getComputedStyle(nested.domEl).position)

            // The nested layout's grandchild must still resolve its containing block
            // to the nested layout element, not to an outer ancestor.
            val grandchild = nested.childAt(0).domEl
            assertSame(nested.domEl, grandchild.offsetParent)

            // A subsequent outer relayout places the nested layout absolute again.
            outer.onUpdated()
            outer.flushDomLayout()
            assertEquals("absolute", kotlinx.browser.window.getComputedStyle(nested.domEl).position)
        } finally {
            harness.dispose()
            mountContainer.remove()
        }
    }

    @Test
    fun domPostApplyAndStyleCachingHandleReorderToggleAndFreshClosures() = runTest {
        val harness = createHarness()
        val items = mutableStateOf(listOf("A", "B", "C", "D"))
        val showOverlay = mutableStateOf(false)
        val version = mutableStateOf(1)
        val clicks = mutableListOf<String>()
        try {
            harness.setContent {
                val v = version.value
                Column {
                    items.value.forEach { label ->
                        androidx.compose.runtime.key(label) {
                            Button(
                                onClick = { clicks += "$label:$v" },
                                modifier = Modifier.padding(4.dp),
                            ) {
                                Text("$label-$v")
                            }
                        }
                    }
                    dev.babananick.birch.core.widgets.BasicDialog(
                        visible = showOverlay.value,
                        onDismissRequest = { clicks += "dismiss:$v" },
                        animation = dev.babananick.birch.core.widgets.OverlayAnimation.None,
                    ) {
                        Text("dialog-$v")
                    }
                }
            }
            harness.pump()
            val col = harness.root.childAt(0)
            assertEquals(4, col.childCount)

            // Reorder list + update captured state -> verify DOM order & fresh closure.
            items.value = listOf("D", "B", "A", "C")
            version.value = 2
            showOverlay.value = true
            harness.pump()
            assertEquals(listOf("D-2", "B-2", "A-2", "C-2"), (0 until 4).map { col.domEl.children.item(it)?.textContent })
            col.childAt(0).domEl.click()
            assertEquals(listOf("D:2"), clicks)

            // Toggle overlay off and shrink list cleanly.
            showOverlay.value = false
            items.value = listOf("B", "C")
            version.value = 3
            harness.pump()
            assertEquals(2, col.childCount)
            col.childAt(1).domEl.click()
            assertEquals(listOf("D:2", "C:3"), clicks)
        } finally {
            harness.dispose()
        }
    }

    @OptIn(kotlin.js.ExperimentalWasmJsInterop::class)
    @Test
    fun webMicrotaskDispatcherRunsBeforeMacrotaskAndDrivesBirchWebRuntime() = runTest {
        val order = mutableListOf<String>()
        kotlinx.coroutines.suspendCancellableCoroutine<Unit> { cont ->
            kotlinx.browser.window.setTimeout({
                order += "macrotask"
                if (cont.isActive) cont.resumeWith(Result.success(Unit))
                null
            }, 0)
            WebMicrotaskDispatcher.dispatch(kotlin.coroutines.EmptyCoroutineContext, kotlinx.coroutines.Runnable {
                order += "microtask"
            })
        }
        assertEquals(listOf("microtask", "macrotask"), order)

        val host = document.createElement("div") as HTMLElement
        document.body?.appendChild(host)
        val count = mutableStateOf(0)
        val showAlt = mutableStateOf(false)
        val effectDone = mutableStateOf(false)
        val observedClicks = mutableListOf<Int>()
        val root = startBirchWebIn(hostElement = host, defaultStyles = false) {
            val current = count.value
            androidx.compose.runtime.LaunchedEffect(Unit) {
                kotlinx.coroutines.delay(5)
                effectDone.value = true
            }
            Column {
                Button(onClick = {
                    observedClicks += current
                    count.value = current + 1
                }) {
                    Text("count=$current")
                }
                if (showAlt.value) Text("alt-$current") else Text("primary-$current")
                Text(if (effectDone.value) "ready" else "loading")
            }
        }
        try {
            suspend fun flushMicrotasks() {
                kotlinx.coroutines.suspendCancellableCoroutine<Unit> { cont ->
                    scheduleMicrotask {
                        if (cont.isActive) cont.resumeWith(Result.success(Unit))
                    }
                }
            }
            suspend fun nextAnimationFrame() {
                // Drain microtasks first so WebMicrotaskDispatcher delivers
                // Snapshot.sendApplyNotifications() and schedules RafFrameClock
                // ahead of this test's rAF observer on the very next frame.
                flushMicrotasks()
                flushMicrotasks()
                kotlinx.coroutines.suspendCancellableCoroutine<Unit> { cont ->
                    kotlinx.browser.window.requestAnimationFrame {
                        if (cont.isActive) cont.resumeWith(Result.success(Unit))
                    }
                }
                flushMicrotasks()
            }
            val colEl = host.firstElementChild as HTMLElement
            val btnEl = colEl.children.item(0) as HTMLElement
            assertEquals("count=0", btnEl.textContent)
            assertEquals("primary-0", colEl.children.item(1)?.textContent)

            // Click twice across single animation frames and toggle conditional branch; verify fresh closures and DOM sync.
            btnEl.click()
            showAlt.value = true
            nextAnimationFrame()
            assertEquals("count=1", btnEl.textContent)
            assertEquals("alt-1", colEl.children.item(1)?.textContent)
            assertEquals(listOf(0), observedClicks)

            btnEl.click()
            showAlt.value = false
            nextAnimationFrame()
            assertEquals("count=2", btnEl.textContent)
            assertEquals("primary-2", colEl.children.item(1)?.textContent)
            assertEquals(listOf(0, 1), observedClicks)

            // Verify LaunchedEffect delay() completes cleanly under WebMicrotaskDispatcher.
            var waitedFrames = 0
            while (colEl.children.item(2)?.textContent != "ready" && waitedFrames < 30) {
                nextAnimationFrame()
                waitedFrames++
            }
            assertEquals("ready", colEl.children.item(2)?.textContent)

            // Idempotent disposal and disconnected click listener check.
            root.dispose()
            root.dispose()
            btnEl.click()
            assertEquals(listOf(0, 1), observedClicks)
        } finally {
            root.dispose()
            host.remove()
        }
    }

}

private fun BirchNode.flushDomLayout() {
    (peer as DomLayoutPeer).flushRelayoutIfPending(this)
}

private class RecordingPolicy(
    private val reportWidth: Float,
    private val reportHeight: Float,
) : LayoutPolicy {
    var maxWidth = -1f
    var maxHeight = -1f
    var scopeWidth = -1f
    var scopeHeight = -1f
    var firstIntrinsicWidth = -1f
    override fun measure(measurables: List<BirchMeasurable>, constraints: LayoutConstraints): BirchLayoutResult {
        maxWidth = constraints.maxWidth
        maxHeight = constraints.maxHeight
        firstIntrinsicWidth = measurables.firstOrNull()?.intrinsicWidth ?: -1f
        val p = measurables.firstOrNull()?.measure(constraints)
        return layout(reportWidth, reportHeight) {
            scopeWidth = width
            scopeHeight = height
            p?.place(0f, 0f)
        }
    }
}

private class LayoutFixture(width: Int, height: Int) {
    val container: HTMLElement = (document.createElement("div") as HTMLElement).also {
        it.style.width = "${width}px"
        it.style.height = "${height}px"
        document.body?.appendChild(it)
    }
    val harness = StandaloneRendererHarness(
        factory = DomWidgetFactory().apply { host = container },
        onClickButton = {},
    )
    fun policy(reportWidth: Float = 320f, reportHeight: Float = 210f): RecordingPolicy =
        RecordingPolicy(reportWidth, reportHeight)
    fun close() {
        harness.dispose()
        container.remove()
    }
}

private fun layoutTest(
    width: Int,
    height: Int,
    block: suspend (LayoutFixture) -> Unit,
) = runTest {
    ensureBirchWebBaseStyles(injectGlobalBodyStyles = false)
    val fixture = LayoutFixture(width, height)
    try {
        block(fixture)
    } finally {
        fixture.close()
    }
}
