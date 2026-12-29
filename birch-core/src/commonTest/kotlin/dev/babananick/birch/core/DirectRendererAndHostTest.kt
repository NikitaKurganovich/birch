package dev.babananick.birch.core

import androidx.compose.runtime.Composable
import androidx.compose.runtime.Composition
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Recomposer
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import dev.babananick.birch.core.devtools.DevOverlay
import dev.babananick.birch.core.lazy.LazyColumn
import dev.babananick.birch.core.lazy.LazyItemProvider
import dev.babananick.birch.core.lazy.LazyListState
import dev.babananick.birch.core.lazy.LazyRow
import dev.babananick.birch.core.lazy.items
import dev.babananick.birch.core.style.StyleSpec
import dev.babananick.birch.core.ui.Alignment
import dev.babananick.birch.core.ui.Alignment2D
import dev.babananick.birch.core.ui.Arrangement
import dev.babananick.birch.core.ui.Dp
import dev.babananick.birch.core.ui.Modifier
import dev.babananick.birch.core.ui.Orientation
import dev.babananick.birch.core.ui.TextStyle
import dev.babananick.birch.core.ui.dp
import dev.babananick.birch.core.ui.size
import dev.babananick.birch.core.widgets.Box
import dev.babananick.birch.core.widgets.BoxScope
import dev.babananick.birch.core.widgets.Button
import dev.babananick.birch.core.widgets.Column
import dev.babananick.birch.core.widgets.Host
import dev.babananick.birch.core.widgets.Row
import dev.babananick.birch.core.widgets.ScrollableColumn
import dev.babananick.birch.core.widgets.Spacer
import dev.babananick.birch.core.widgets.Text
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.runTest
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNull
import kotlin.test.assertTrue

private class RecordingHostNode : BirchNode(BirchNodeKind.Host) {
    var updatedCount = 0
    override fun onUpdated(changedMask: Int) {
        updatedCount++
    }
}

private class RecordingDirectRenderer : BirchDirectRenderer {
    val calls = mutableListOf<String>()
    val renderedTexts = mutableListOf<String>()
    val hostSpecs = mutableListOf<Any?>()

    @Composable
    @BirchComposable
    override fun Box(
        modifier: Modifier,
        alignment: Alignment2D,
        style: StyleSpec,
        content: @Composable @BirchComposable BoxScope.() -> Unit,
    ) {
        calls += "Box"
        BoxScope.Instance.content()
    }

    @Composable
    @BirchComposable
    override fun Column(
        modifier: Modifier,
        arrangement: Arrangement,
        alignment: Alignment,
        style: StyleSpec,
        content: @Composable @BirchComposable () -> Unit,
    ) {
        calls += "Column"
        content()
    }

    @Composable
    @BirchComposable
    override fun Row(
        modifier: Modifier,
        arrangement: Arrangement,
        alignment: Alignment,
        style: StyleSpec,
        content: @Composable @BirchComposable () -> Unit,
    ) {
        calls += "Row"
        content()
    }

    @Composable
    @BirchComposable
    override fun ScrollableColumn(
        modifier: Modifier,
        arrangement: Arrangement,
        alignment: Alignment,
        style: StyleSpec,
        content: @Composable @BirchComposable () -> Unit,
    ) {
        calls += "ScrollableColumn"
        content()
    }

    @Composable
    @BirchComposable
    override fun LazyList(
        orientation: Orientation,
        modifier: Modifier,
        state: LazyListState,
        arrangement: Arrangement,
        alignment: Alignment,
        overscan: Int,
        estimatedItemSize: Dp,
        style: StyleSpec,
        itemProvider: LazyItemProvider,
    ) {
        calls += "LazyList:$orientation:${itemProvider.itemCount}"
        for (i in 0 until itemProvider.itemCount) {
            itemProvider.ItemContent(i)
        }
    }

    @Composable
    @BirchComposable
    override fun Text(
        text: String,
        modifier: Modifier,
        textStyle: TextStyle,
        style: StyleSpec,
    ) {
        calls += "Text"
        renderedTexts += text
    }

    @Composable
    @BirchComposable
    override fun Button(
        onClick: () -> Unit,
        modifier: Modifier,
        enabled: Boolean,
        style: StyleSpec,
        content: @Composable @BirchComposable () -> Unit,
    ) {
        calls += "Button"
        content()
    }

    @Composable
    @BirchComposable
    override fun Switch(
        checked: Boolean,
        onCheckedChange: ((Boolean) -> Unit)?,
        modifier: Modifier,
        enabled: Boolean,
        style: StyleSpec,
    ) {
        calls += "Switch"
    }

    @Composable
    @BirchComposable
    override fun Checkbox(
        checked: Boolean,
        onCheckedChange: ((Boolean) -> Unit)?,
        modifier: Modifier,
        enabled: Boolean,
        style: StyleSpec,
    ) {
        calls += "Checkbox"
    }

    @Composable
    @BirchComposable
    override fun RadioButton(
        selected: Boolean,
        onClick: (() -> Unit)?,
        modifier: Modifier,
        enabled: Boolean,
        style: StyleSpec,
    ) {
        calls += "RadioButton"
    }

    @Composable
    @BirchComposable
    override fun Spacer(modifier: Modifier) {
        calls += "Spacer"
    }

    @Composable
    @BirchComposable
    override fun Host(
        modifier: Modifier,
        style: StyleSpec,
        spec: Any?,
    ) {
        calls += "Host"
        hostSpecs += spec
    }
}

class DirectRendererAndHostTest {

    private val clock = ManualFrameClock()
    private val factory = TestWidgetFactory()
    private val scope = CoroutineScope(Dispatchers.Unconfined + clock)
    private val recomposer = Recomposer(scope.coroutineContext)
    private val root = factory.createRoot()
    private val composition = Composition(BirchApplier(root), recomposer)
    private val notifications = startGlobalSnapshotNotifications(scope)

    init {
        scope.launch(start = CoroutineStart.UNDISPATCHED) { recomposer.runRecomposeAndApplyChanges() }
    }

    @AfterTest
    fun tearDown() {
        notifications.dispose()
        composition.dispose()
        recomposer.cancel()
        scope.cancel()
    }

    @Test
    fun widgetFactoryRejectingHostThrowsUnsupported() {
        val noHostFactory = object : WidgetFactory {
            override fun createPeer(kind: BirchNodeKind): BirchPeer? {
                if (kind == BirchNodeKind.Host) throw UnsupportedOperationException("No Host")
                return null
            }
        }
        assertFailsWith<UnsupportedOperationException> {
            noHostFactory.createNode(BirchNodeKind.Host)
        }
    }

    @Test
    fun localBirchRootDefaultsToNullWithoutRootProvider() {
        val harness = RecompositionBudgetHarness(provideLocals = false)
        try {
            var observed: Any? = "unset"
            harness.setContent {
                observed = LocalBirchRoot.current
            }
            assertNull(observed, "LocalBirchRoot must default to null outside a root provider")
        } finally {
            harness.dispose()
        }
    }

    @Test
    fun birchHostNodeTracksSpecWritesWithEqualityGuard() {
        val node = RecordingHostNode()
        assertNull(node.spec)
        assertEquals(0, node.updatedCount)

        node.spec = "payload-1"
        assertEquals("payload-1", node.spec)
        assertEquals(1, node.updatedCount)
        assertEquals(1, node.propertyUpdates)

        node.spec = "payload-1"
        assertEquals(1, node.updatedCount)

        node.spec = "payload-2"
        assertEquals(2, node.updatedCount)
        assertEquals(2, node.propertyUpdates)
    }

    @Test
    fun hostComposableEmitsBirchHostNodeWhenWidgetFactorySupportsHost() = runTest {
        val hostFactory = object : WidgetFactory by factory {
            override fun createNode(kind: BirchNodeKind): BirchNode =
                if (kind == BirchNodeKind.Host) RecordingHostNode() else factory.createNode(kind)
        }
        var payload by mutableStateOf("first")
        composition.setContent {
            CompositionLocalProvider(LocalWidgetFactory provides hostFactory) {
                Host(spec = payload)
            }
        }
        val hostNode = root.childAt(0) as RecordingHostNode
        assertEquals("first", hostNode.spec)

        payload = "second"
        clock.sendFrame()
        assertEquals("second", hostNode.spec)
    }

    @Test
    fun directRendererInterceptsEveryWidgetWithoutWidgetFactory() {
        val direct = RecordingDirectRenderer()
        // The harness is created with provideLocals = false, so LocalWidgetFactory and
        // LocalBirchRoot are intentionally NOT provided: proves zero BirchNode allocation
        // or factory lookup occurs in direct mode.
        val harness = RecompositionBudgetHarness(provideLocals = false)
        try {
            harness.setContent {
                CompositionLocalProvider(LocalBirchDirectRenderer provides direct) {
                    Column {
                        Row {
                            Box {
                                Text("in-box")
                            }
                            Spacer(Modifier.size(8.dp, 8.dp))
                        }
                        ScrollableColumn {
                            Button(onClick = {}) {
                                Text("click")
                            }
                        }
                        LazyColumn {
                            items(2) { idx -> Text("v-$idx") }
                        }
                        LazyRow {
                            items(1) { idx -> Text("h-$idx") }
                        }
                        Host(spec = "native-island")
                        DevOverlay(visible = true)
                    }
                }
            }

            assertEquals(0, harness.root.childCount)
            assertTrue("Column" in direct.calls)
            assertTrue("Row" in direct.calls)
            assertTrue("Box" in direct.calls)
            assertTrue("Spacer" in direct.calls)
            assertTrue("ScrollableColumn" in direct.calls)
            assertTrue("Button" in direct.calls)
            assertTrue("LazyList:Vertical:2" in direct.calls)
            assertTrue("LazyList:Horizontal:1" in direct.calls)
            assertTrue("Host" in direct.calls)
            assertEquals(listOf<Any?>("native-island"), direct.hostSpecs)
            assertTrue("in-box" in direct.renderedTexts)
            assertTrue("v-1" in direct.renderedTexts)
            assertTrue("h-0" in direct.renderedTexts)
            assertTrue("Birch DevTools" in direct.renderedTexts)
        } finally {
            harness.dispose()
        }
    }
}
