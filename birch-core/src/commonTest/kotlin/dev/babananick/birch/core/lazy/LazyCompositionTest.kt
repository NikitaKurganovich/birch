package dev.babananick.birch.core.lazy

import androidx.compose.runtime.Composable
import androidx.compose.runtime.Composition
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.Recomposer
import androidx.compose.runtime.ReusableContentHost
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import dev.babananick.birch.core.BirchApplier
import dev.babananick.birch.core.BirchButtonNode
import dev.babananick.birch.core.BirchComposable
import dev.babananick.birch.core.BirchTextNode
import dev.babananick.birch.core.LocalWidgetFactory
import dev.babananick.birch.core.ManualFrameClock
import dev.babananick.birch.core.TestLazyListNode
import dev.babananick.birch.core.TestWidgetFactory
import dev.babananick.birch.core.devtools.devStats
import dev.babananick.birch.core.startGlobalSnapshotNotifications
import dev.babananick.birch.core.style.DefaultStyleKeys
import dev.babananick.birch.core.style.LocalBirchTheme
import dev.babananick.birch.core.style.SolidColor
import dev.babananick.birch.core.style.birchTheme
import dev.babananick.birch.core.style.style
import dev.babananick.birch.core.ui.Color
import dev.babananick.birch.core.ui.Modifier
import dev.babananick.birch.core.ui.Orientation
import dev.babananick.birch.core.ui.dp
import dev.babananick.birch.core.ui.padding
import dev.babananick.birch.core.widgets.Button
import dev.babananick.birch.core.widgets.Column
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
import kotlin.test.assertNotEquals
import kotlin.test.assertSame
import kotlin.test.assertTrue

private val LocalBadgePrefix = compositionLocalOf { "default" }

class LazyCompositionTest {

    private val clock = ManualFrameClock()
    private val factory = TestWidgetFactory()
    private val scope = CoroutineScope(Dispatchers.Unconfined + clock)
    private val recomposer = Recomposer(scope.coroutineContext)
    private val root = factory.root()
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

    private fun compose(content: @Composable @BirchComposable () -> Unit) = composition.setContent {
        CompositionLocalProvider(LocalWidgetFactory provides factory) { content() }
    }

    @Test
    fun tenThousandItemsComposeOnlyVisibleWindowAndReportOVisibleDevStats() {
        compose {
            LazyColumn(overscan = 2) {
                items(10_000, key = { "row-$it" }) { idx ->
                    Text("Row $idx")
                }
            }
        }

        val lazyNode = root.childAt(0) as TestLazyListNode
        lazyNode.bindWindow(0..9)

        assertEquals(10, lazyNode.slotManager.activeSlotCount)
        assertEquals(10, lazyNode.slotManager.createdSlotsCount)
        // Root(1) + LazyList(1) + 10 * (Slot(1) + Text(1)) = 22 nodes (NOT ~20,000!)
        val stats = root.devStats()
        assertEquals(22, stats.nodeCount)
        assertEquals("Row 0", (lazyNode.activeSlotsInOrder().first().root.childAt(0) as BirchTextNode).text)
        assertEquals("Row 9", (lazyNode.activeSlotsInOrder().last().root.childAt(0) as BirchTextNode).text)
    }

    @Test
    fun scrollingReusesDeactivatedSlotsByContentTypeAndResetsLocalRememberWithoutStaleProps() {
        val disposedKeys = mutableListOf<String>()
        val createdTokens = mutableListOf<Int>()

        compose {
            LazyColumn {
                items(
                    count = 100,
                    key = { "item-$it" },
                    contentType = { if (it % 2 == 0) "even" else "odd" },
                ) { idx ->
                    val token = remember { (idx + 1) * 100 }
                    DisposableEffect(idx) {
                        createdTokens += idx
                        onDispose { disposedKeys += "item-$idx" }
                    }
                    val bg = if (idx % 2 == 0) Color(0xFF112233u) else Color(0xFF445566u)
                    val pad = if (idx < 10) 4.dp else 12.dp
                    Button(
                        onClick = {},
                        modifier = Modifier.padding(pad),
                        style = style { background = SolidColor(bg) },
                    ) {
                        Text("Item $idx ($token)")
                    }
                }
            }
        }

        val lazyNode = root.childAt(0) as TestLazyListNode
        lazyNode.bindWindow(0..3)

        val originalEvenNode = lazyNode.activeSlotsInOrder()[0].root.childAt(0) as BirchButtonNode
        val originalEvenLabel = originalEvenNode.childAt(0) as BirchTextNode
        assertEquals("Item 0 (100)", originalEvenLabel.text)
        assertEquals(0, lazyNode.slotManager.reusedSlotsCount)

        // Scroll far forward so 0..3 leave into the pool, then 10..13 reuse them.
        lazyNode.bindWindow(10..13)

        assertEquals(listOf("item-0", "item-1", "item-2", "item-3"), disposedKeys)
        assertTrue(lazyNode.slotManager.reusedSlotsCount == 4)
        assertEquals(4, lazyNode.slotManager.createdSlotsCount)

        val reusedEvenButton = lazyNode.activeSlotsInOrder()[0].root.childAt(0) as BirchButtonNode
        val reusedEvenLabel = reusedEvenButton.childAt(0) as BirchTextNode
        // Exact BirchNode peers are reused while props & local remember state update fresh!
        assertSame(originalEvenNode, reusedEvenButton)
        assertSame(originalEvenLabel, reusedEvenLabel)
        assertEquals("Item 10 (1100)", reusedEvenLabel.text)
        assertEquals(Modifier.padding(12.dp), reusedEvenButton.modifier)
    }

    @Test
    fun compositionLocalsPropagateAndLiveUpdateInsideLazyItems() = runTest {
        var prefix by mutableStateOf("v1")
        var accent by mutableStateOf(Color(0xFFAA0000u))

        compose {
            val theme = birchTheme {
                style(DefaultStyleKeys.Text) {
                    foreground = accent
                }
            }
            CompositionLocalProvider(
                LocalBirchTheme provides theme,
                LocalBadgePrefix provides prefix,
            ) {
                LazyColumn {
                    items(10) { idx ->
                        val p = LocalBadgePrefix.current
                        Text("$p:$idx")
                    }
                }
            }
        }

        val lazyNode = root.childAt(0) as TestLazyListNode
        lazyNode.bindWindow(0..2)
        val firstText = lazyNode.activeSlotsInOrder().first().root.childAt(0) as BirchTextNode
        assertEquals("v1:0", firstText.text)
        assertEquals(Color(0xFFAA0000u), firstText.style.foreground)

        prefix = "v2"
        accent = Color(0xFF00BB00u)
        clock.sendFrame()

        assertEquals("v2:0", firstText.text)
        assertEquals(Color(0xFF00BB00u), firstText.style.foreground)
    }

    @Test
    fun reorderingWithKeysPreservesRememberedStateForRemainingItems() = runTest {
        var items by mutableStateOf(listOf("a", "b", "c", "d"))
        var counter = 0

        compose {
            LazyColumn {
                items(items, key = { it }) { item ->
                    val instanceId = remember { ++counter }
                    Text("$item#$instanceId")
                }
            }
        }

        val lazyNode = root.childAt(0) as TestLazyListNode
        lazyNode.bindWindow(0..3)
        val before = lazyNode.activeSlotsInOrder().map { (it.root.childAt(0) as BirchTextNode).text }
        assertEquals(listOf("a#1", "b#2", "c#3", "d#4"), before)

        items = listOf("d", "b", "a", "c")
        clock.sendFrame()
        lazyNode.bindWindow(0..3)

        val after = lazyNode.activeSlotsInOrder().map { (it.root.childAt(0) as BirchTextNode).text }
        assertEquals(listOf("d#4", "b#2", "a#1", "c#3"), after)
    }

    @Test
    fun duplicateKeysInWindowThrowClearError() {
        compose {
            LazyColumn {
                items(5, key = { "same" }) { idx -> Text("Item $idx") }
            }
        }
        val lazyNode = root.childAt(0) as TestLazyListNode
        assertFailsWith<IllegalArgumentException> {
            lazyNode.bindWindow(0..2)
        }
    }

    @Test
    fun unmountingLazyListDisposesAllActiveAndPooledSlots() = runTest {
        var show by mutableStateOf(true)
        var disposedCount = 0

        compose {
            if (show) {
                LazyColumn {
                    items(30, key = { "k-$it" }) { idx ->
                        DisposableEffect(idx) {
                            onDispose { disposedCount++ }
                        }
                        Text("Item $idx")
                    }
                }
            }
        }

        val lazyNode = root.childAt(0) as TestLazyListNode
        lazyNode.bindWindow(0..6)
        // Move window so 7 slots deactivate into pool, 3 are reused for 10..12, and 4 remain pooled.
        lazyNode.bindWindow(10..12)
        assertEquals(3, lazyNode.slotManager.activeSlotCount)
        assertEquals(4, lazyNode.slotManager.pooledSlotCount)

        show = false
        clock.sendFrame()

        assertEquals(0, root.childCount)
        assertEquals(0, lazyNode.slotManager.activeSlotCount)
        assertEquals(0, lazyNode.slotManager.pooledSlotCount)
        assertEquals(lazyNode.slotManager.createdSlotsCount, lazyNode.slotManager.disposedSlotsCount)
        assertEquals(10, disposedCount)
    }

    @Test
    fun lazyRowSetsHorizontalOrientationAndNestedLazyListsDeactivateCleanly() = runTest {
        var outerWindow by mutableStateOf(0..0)

        compose {
            LazyColumn {
                items(10, key = { "outer-$it" }) { outerIdx ->
                    Column {
                        Text("Section $outerIdx")
                        LazyRow(overscan = 1) {
                            items(20, key = { "inner-$outerIdx-$it" }) { innerIdx ->
                                Text("$outerIdx-$innerIdx")
                            }
                        }
                    }
                }
            }
        }

        val outerLazy = root.childAt(0) as TestLazyListNode
        assertEquals(Orientation.Vertical, outerLazy.orientation)
        outerLazy.bindWindow(outerWindow)

        val outerCol = outerLazy.activeSlotsInOrder().first().root.childAt(0)
        val innerLazyRow = outerCol.childAt(1) as TestLazyListNode
        assertEquals(Orientation.Horizontal, innerLazyRow.orientation)
        innerLazyRow.bindWindow(0..3)
        assertEquals(4, innerLazyRow.slotManager.activeSlotCount)

        // Deactivate outer slot 0 -> nested inner LazyRow must deactivate its inner slots.
        outerLazy.bindWindow(5..5)
        assertEquals(0, innerLazyRow.slotManager.activeSlotCount)
        assertNotEquals(0, innerLazyRow.slotManager.pooledSlotCount)
    }

    @Test
    fun unrelatedParentRecompositionDoesNotRecomposeVisibleLazyItemsOrResetRememberState() = runTest {
        var unrelated by mutableStateOf(0)
        var itemCount by mutableStateOf(20)
        val itemRecompositions = mutableMapOf<Int, Int>()
        val rememberedTokens = mutableMapOf<Int, Int>()
        val nextToken = IntArray(1) { 100 }

        compose {
            Column {
                Text("Parent $unrelated")
                LazyColumn(
                    modifier = Modifier.padding(unrelated.dp),
                    overscan = 1,
                ) {
                    items(itemCount, key = { "row-$it" }) { idx ->
                        val token = remember { ++nextToken[0] }
                        itemRecompositions[idx] = (itemRecompositions[idx] ?: 0) + 1
                        rememberedTokens[idx] = token
                        Text("Item $idx ($token)")
                    }
                }
            }
        }

        val col = root.childAt(0)
        val lazyNode = col.childAt(1) as TestLazyListNode
        lazyNode.bindWindow(0..3)
        assertEquals(mapOf(0 to 1, 1 to 1, 2 to 1, 3 to 1), itemRecompositions)
        val initialTokens = rememberedTokens.toMap()

        // Mutate unrelated parent state several times so parent scope & LazyColumn call re-execute.
        repeat(3) {
            unrelated++
            clock.sendFrame()
            lazyNode.bindWindow(0..3)
        }

        assertEquals(mapOf(0 to 1, 1 to 1, 2 to 1, 3 to 1), itemRecompositions)
        assertEquals(initialTokens, rememberedTokens)

        // Mutating snapshot state read inside LazyListScope MUST still invalidate derivedStateOf.
        itemCount = 21
        clock.sendFrame()
        assertEquals(21, lazyNode.itemProvider.itemCount)
    }

    @Test
    fun lazyListNodeDeactivateReuseAndReleaseLifecycleUnbindsStateOncePerCycle() = runTest {
        var bindCount = 0
        var unbindCount = 0
        val countingFactory = object : dev.babananick.birch.core.WidgetFactory {
            private val delegate = TestWidgetFactory()
            override fun root() = delegate.root()
            override fun box() = delegate.box()
            override fun column() = delegate.column()
            override fun row() = delegate.row()
            override fun scrollColumn() = delegate.scrollColumn()
            override fun lazyList(): BirchLazyListNode = object : BirchLazyListNode() {
                override fun onStateBound(state: LazyListState) { bindCount++ }
                override fun onStateUnbound(previous: LazyListState) { unbindCount++ }
            }
            override fun text() = delegate.text()
            override fun button() = delegate.button()
            override fun switch() = delegate.switch()
            override fun checkbox() = delegate.checkbox()
            override fun radioButton() = delegate.radioButton()
            override fun spacer() = delegate.spacer()
            override fun host() = delegate.host()
        }

        var active by mutableStateOf(true)
        var mounted by mutableStateOf(true)
        val listState = LazyListState()

        composition.setContent {
            CompositionLocalProvider(LocalWidgetFactory provides countingFactory) {
                if (mounted) {
                    ReusableContentHost(active = active) {
                        LazyColumn(state = listState) {
                            items(10, key = { "k-$it" }) { idx -> Text("Row $idx") }
                        }
                    }
                }
            }
        }

        val lazyNode = root.childAt(0) as BirchLazyListNode
        lazyNode.bindWindow(0..2)
        assertEquals(1, bindCount)
        assertEquals(0, unbindCount)
        assertEquals(3, lazyNode.slotManager.activeSlotCount)

        // Deactivate -> state unbinds once, slots deactivate into pool.
        active = false
        clock.sendFrame()
        assertEquals(1, unbindCount)
        assertEquals(0, lazyNode.slotManager.activeSlotCount)
        assertEquals(3, lazyNode.slotManager.pooledSlotCount)

        // Reuse -> state rebinds once (even though state instance is identical).
        active = true
        clock.sendFrame()
        assertEquals(2, bindCount)
        assertEquals(1, unbindCount)

        // Evict / unmount -> onRelease + onRemoved must unbind state at most once more (total == 2).
        mounted = false
        clock.sendFrame()
        assertEquals(2, bindCount)
        assertEquals(2, unbindCount)
        assertEquals(0, lazyNode.slotManager.activeSlotCount)
        assertEquals(0, lazyNode.slotManager.pooledSlotCount)
    }
}
