package birch.web

import birch.core.BirchButtonNode
import birch.core.BirchHostNode
import birch.core.BirchNode
import birch.core.ui.Arrangement
import birch.core.ui.Modifier
import birch.core.ui.dp
import birch.core.widgets.Button
import birch.core.widgets.Column
import birch.core.widgets.Text
import birch.interop.BirchScreen
import birch.test.RendererContractHarness
import birch.test.RendererContractTest
import birch.test.StandaloneRendererHarness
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
                    birch.core.widgets.Host(spec = hostSpec)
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
}
