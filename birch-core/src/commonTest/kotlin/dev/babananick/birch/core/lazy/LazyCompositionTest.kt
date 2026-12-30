package dev.babananick.birch.core.lazy

import dev.babananick.birch.core.LazyCompositionFailureCoordinator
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
import kotlin.test.assertNull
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

    // ---------------- LazySlotManager failure ownership (direct manager tests) ----------------

    private class CountingProvider(
        override val itemCount: Int,
        var failAt: Int? = null,
        var failContentTypeAt: Any? = null,
        var disposeFailAt: Int? = null,
    ) : LazyItemProvider {
        var onContentType: ((Int) -> Unit)? = null
        val enterCounts = mutableMapOf<Int, Int>()
        val cleanCounts = mutableMapOf<Int, Int>()

        override fun key(index: Int): Any = "k$index"
        override fun contentType(index: Int): Any? {
            onContentType?.invoke(index)
            if (key(index) == failContentTypeAt) {
                error("contentType boom at $index")
            }
            return null
        }
        override fun indexOfKey(key: Any): Int = key.toString().removePrefix("k").toIntOrNull() ?: -1

        @Composable
        @BirchComposable
        override fun ItemContent(index: Int) {
            DisposableEffect(index) {
                enterCounts[index] = (enterCounts[index] ?: 0) + 1
                onDispose {
                    if (index == disposeFailAt) {
                        error("dispose boom at $index")
                    }
                    cleanCounts[index] = (cleanCounts[index] ?: 0) + 1
                }
            }
            val shouldFail = failAt
            if (shouldFail != null && index == shouldFail) {
                error("compose boom at $index")
            }
        }
    }

    /**
     * Host whose [onSlotAttached] records the slot (the observable side effect of a
     * native attach) BEFORE possibly throwing, so a failed attach leaves a partial
     * host mutation behind. [onSlotDisposed] releases that record — the renderer-side
     * handle cleanup that must run even for a slot whose attach never completed.
     */
    private class AttachRecordingListNode(
        var attachThrowAt: Any?,
        var detachThrowAt: Any? = null,
    ) : BirchLazyListNode() {
        val attachedKeys = mutableListOf<Any>()
        val detachedKeys = mutableListOf<Any>()
        val disposedKeys = mutableListOf<Any>()
        var releaseOnAttach: Any? = null
        var releaseOnDetach: Any? = null
        var releaseEarlierOnAttach: Any? = null
        var onDetach: (() -> Unit)? = null
        var onAttach: ((LazyItemSlot) -> Unit)? = null

        override fun onSlotAttached(slot: LazyItemSlot) {
            attachedKeys += slot.key
            onAttach?.invoke(slot)
            releaseEarlierOnAttach?.let { if (slot.key == "k1") slotManager.releaseSlot(it) }
            if (slot.key == releaseOnAttach) slotManager.releaseSlot(slot.key)
            if (slot.key == attachThrowAt) {
                error("attach boom at ${slot.key}")
            }
        }

        override fun onSlotDetached(slot: LazyItemSlot) {
            detachedKeys += slot.key
            onDetach?.invoke()
            if (slot.key == releaseOnDetach) slotManager.releaseSlot(slot.key)
            if (slot.key == detachThrowAt) {
                error("detach boom at ${slot.key}")
            }
        }

        override fun onSlotDisposed(slot: LazyItemSlot) {
            disposedKeys += slot.key
            attachedKeys.remove(slot.key)
        }
    }

    private fun newManager(
        attachThrowAt: Any? = null,
        detachThrowAt: Any? = null,
    ): Pair<AttachRecordingListNode, LazySlotManager> {
        val node = AttachRecordingListNode(attachThrowAt, detachThrowAt)
        return node to node.slotManager
    }

    @Test
    fun viewportBindsPendingScrollBeforeMeasuringAndDetachesReplacedDrivers() {
        val scrolls = mutableListOf<Float>()
        val passes = mutableListOf<List<Int>>()
        val node = object : BirchViewportListNode() {
            override fun onScrollApplied(offset: Float) {
                scrolls += offset
            }

            override fun onCommitted() {
                configureViewport(100f)
                ensureDriverBound()
                bindMeasuredWindow { slots ->
                    passes += slots.map { it.index }
                    for (slot in slots) viewport.recordMeasurementAndAnchor(slot.index, 25f)
                }
                publishState()
            }
        }
        val first = LazyListState(2, 5f)
        val second = LazyListState(8, 1f)
        try {
            node.parentCompositionContext = recomposer
            node.itemProvider = LazyListScopeImpl().apply { items(30) {} }.build()
            node.overscan = 0
            node.estimatedItemSize = 50.dp
            node.state = first
            node.dispatchCommitted()
            assertEquals(listOf(105f), scrolls)
            assertEquals(listOf((2..4).toList(), (2..6).toList()), passes)
            assertEquals(2, first.firstVisibleItemIndex)
            assertEquals(5f, first.firstVisibleItemScrollOffset)
            val driver = first.currentDriver()
            passes.clear()
            node.dispatchCommitted()
            assertEquals(listOf((2..6).toList()), passes)
            assertSame(driver, first.currentDriver())

            node.state = second
            assertNull(first.currentDriver())
            node.dispatchCommitted()
            assertEquals(listOf(105f, 201f), scrolls)
            assertEquals(8, second.firstVisibleItemIndex)
            assertEquals(1f, second.firstVisibleItemScrollOffset)
        } finally {
            node.onRelease()
        }
        assertNull(second.currentDriver())
    }

    @Test
    fun repeatedWindowStillObservesKeysTypesAndReentrantReleases() {
        val (host, manager) = newManager()
        val keys = mutableListOf("a", "b", "c", "d")
        var type = "old"
        var releaseDuringLookup = false
        val provider = LazyListScopeImpl().apply {
            items(keys.size, key = { keys[it] }, contentType = {
                if (releaseDuringLookup) manager.releaseSlot("b")
                type
            }) { index ->
                CompositionLocalProvider(LocalWidgetFactory provides factory) { Text(keys[index]) }
            }
        }.build()
        try {
            manager.bindWindow(0..2, provider, 1, recomposer)
            val original = manager.activeSlotsInOrder()
            releaseDuringLookup = true
            type = "new"
            host.orientation = Orientation.Horizontal
            manager.bindWindow(0..2, provider, 1, recomposer)
            assertEquals(original, manager.activeSlotsInOrder())
            assertTrue(original.all { it.contentType == "new" && it.root.orientation == Orientation.Horizontal })
            assertTrue(host.detachedKeys.isEmpty())

            releaseDuringLookup = false
            keys[0] = "b"
            assertFailsWith<IllegalArgumentException> { manager.bindWindow(0..2, provider, 1, recomposer) }
            keys[1] = "a"
            manager.bindWindow(0..2, provider, 1, recomposer)
            assertEquals(listOf(original[1], original[0], original[2]), manager.activeSlotsInOrder())
            manager.prefetchRange(3..3, provider, 1, recomposer)
            manager.bindWindow(0..2, provider, 1, recomposer)
            assertEquals(0, manager.prefetchedSlotCount)
            manager.releaseSlot("b")
            assertEquals(2, manager.activeSlotCount)
        } finally {
            manager.disposeAll()
        }
        assertEquals(manager.createdSlotsCount, manager.disposedSlotsCount)
    }

    @Test
    fun failedBindExpansionDisposesFreshSlotKeepsPriorWindowAndStaysRetryable() {
        val (_, manager) = newManager()
        val provider = CountingProvider(itemCount = 4)
        manager.bindWindow(0..1, provider, 1, recomposer)

        assertEquals(mapOf(0 to 1, 1 to 1), provider.enterCounts)
        assertEquals(listOf("k0", "k1"), manager.activeSlotsInOrder().map { it.key })
        assertEquals(2, manager.createdSlotsCount)

        // Expand to 0..3; item 3 throws mid-composition after item 2 was already acquired.
        provider.failAt = 3
        val thrown = assertFailsWith<IllegalStateException> {
            manager.bindWindow(0..3, provider, 2, recomposer)
        }
        assertEquals("compose boom at 3", thrown.message)

        // Prior window fully owned, partially acquired slot disposed, nothing stranded.
        assertEquals(listOf("k0", "k1"), manager.activeSlotsInOrder().map { it.key })
        assertEquals(0, manager.prefetchedSlotCount)
        assertEquals(0, manager.pooledSlotCount)
        // Item 3's slot was disposed by its own acquisition cleanup, item 2's by the rollback.
        assertEquals(2, manager.disposedSlotsCount)
        // Item 2's entered effect was disposed exactly once by the rollback; items 0..1
        // were neither recomposed nor disposed.
        assertEquals(mapOf(2 to 1), provider.cleanCounts)
        assertEquals(mapOf(0 to 1, 1 to 1, 2 to 1), provider.enterCounts)

        // A retry after the provider heals succeeds from the intact window; item 2's slot
        // was disposed, so it is freshly created and its effect runs again.
        provider.failAt = null
        manager.bindWindow(0..3, provider, 3, recomposer)
        assertEquals(listOf("k0", "k1", "k2", "k3"), manager.activeSlotsInOrder().map { it.key })
        assertEquals(mapOf(0 to 1, 1 to 1, 2 to 2, 3 to 1), provider.enterCounts)
        assertEquals(mapOf(2 to 1), provider.cleanCounts)

        manager.disposeAll()
        assertEquals(provider.enterCounts, provider.cleanCounts)
    }

    @Test
    fun failedPooledAcquisitionDisposesPooledSlotAndKeepsPoolConsistent() {
        val manager = TestLazyListNode().slotManager
        val provider = CountingProvider(itemCount = 4)
        manager.bindWindow(0..2, provider, 1, recomposer)
        // Shrink: item 2 deactivates into the pool (its effect is disposed).
        manager.bindWindow(0..1, provider, 2, recomposer)
        assertEquals(1, manager.pooledSlotCount)
        assertEquals(mapOf(2 to 1), provider.cleanCounts)

        // Re-expand; the pooled slot for item 2 now fails while composing.
        provider.failAt = 2
        val thrown = assertFailsWith<IllegalStateException> {
            manager.bindWindow(0..2, provider, 3, recomposer)
        }
        assertEquals("compose boom at 2", thrown.message)
        assertEquals(listOf("k0", "k1"), manager.activeSlotsInOrder().map { it.key })
        assertEquals(0, manager.pooledSlotCount, "failed pooled slot must be disposed, not re-pooled")

        provider.failAt = null
        manager.bindWindow(0..2, provider, 4, recomposer)
        assertEquals(listOf("k0", "k1", "k2"), manager.activeSlotsInOrder().map { it.key })
        manager.disposeAll()
        assertEquals(provider.enterCounts, provider.cleanCounts)
    }

    @Test
    fun failedProviderLookupMidBindKeepsEverySlotOwnedAndRetriable() {
        // provider.contentType() throws mid-loop after earlier keys were already updated.
        // The failed bind must leave every slot owned (no stranding) and the failing slot's
        // metadata uncommitted, so a healed retry succeeds.
        val (_, manager) = newManager()
        val provider = CountingProvider(itemCount = 3)
        manager.bindWindow(0..2, provider, 1, recomposer)
        val before = manager.activeSlotsInOrder().map { it.key }
        val slot1 = manager.peekActiveOrPrefetched("k1")!!

        provider.failContentTypeAt = "k1"
        val thrown = assertFailsWith<IllegalStateException> {
            manager.bindWindow(0..2, provider, 2, recomposer)
        }
        assertEquals("contentType boom at 1", thrown.message)

        assertEquals(before, manager.activeSlotsInOrder().map { it.key })
        assertEquals(3, manager.activeSlotCount)
        assertEquals(0, manager.pooledSlotCount)
        assertEquals(1, slot1.boundProviderVersion, "failed slot must stay retryable")

        provider.failContentTypeAt = null
        manager.bindWindow(0..2, provider, 3, recomposer)
        assertEquals(3, slot1.boundProviderVersion)
        manager.disposeAll()
        assertEquals(provider.enterCounts, provider.cleanCounts)
    }

    @Test
    fun failedPrefetchPromotionDisposesUnsafeSlotAndReleasesPartialAttach() {
        // host.onSlotAttached records the slot (partial native attach) and then throws for
        // the promoted prefetched slot. The host's attach state is unknown, so the slot is
        // unsafe to return to the prefetch pool: rollback must dispose it. Disposal hands
        // the host its onSlotDisposed hook, which releases the partial attach record, and
        // the original error must be preserved.
        val (node, manager) = newManager(attachThrowAt = "k4")
        val provider = CountingProvider(itemCount = 6)
        manager.bindWindow(0..1, provider, 1, recomposer)
        manager.prefetchRange(4..5, provider, 1, recomposer)
        assertEquals(2, manager.prefetchedSlotCount)
        assertEquals(4, manager.createdSlotsCount)

        val thrown = assertFailsWith<IllegalStateException> {
            manager.bindWindow(0..4, provider, 2, recomposer)
        }
        assertEquals("attach boom at k4", thrown.message)
        assertEquals(listOf("k0", "k1"), manager.activeSlotsInOrder().map { it.key })
        // The partially-attached promotion must not stay owned by the prefetch pool.
        assertEquals(0, manager.prefetchedSlotCount, "unsafe promotion must not return to the prefetch pool")
        assertEquals(0, manager.pooledSlotCount)
        // k2/k3 were legitimately acquired with completed attaches and are unwound by the
        // rollback; the failed k4 plus both of those slots were disposed.
        assertEquals(3, manager.disposedSlotsCount)
        assertEquals(setOf("k2", "k3", "k4"), node.disposedKeys.toSet())
        assertTrue("k2" in node.detachedKeys && "k3" in node.detachedKeys)
        // The failed attach gets a best-effort detach attempt: the host may hold a
        // partial native attachment that only a detach can release.
        assertTrue("k4" in node.detachedKeys.map { it.toString() }, "failed attach gets a best-effort detach attempt")
        assertTrue(
            "k4" !in node.attachedKeys,
            "onSlotDisposed must release the partial attach record, attachedKeys=${node.attachedKeys}",
        )

        // The next bind (attach succeeds) composes k4 into a fresh slot.
        node.attachThrowAt = null
        manager.bindWindow(0..4, provider, 3, recomposer)
        assertEquals(listOf("k0", "k1", "k2", "k3", "k4"), manager.activeSlotsInOrder().map { it.key })
        assertEquals(0, manager.prefetchedSlotCount)
        manager.disposeAll()
        assertEquals(provider.enterCounts, provider.cleanCounts)
    }

    @Test
    fun failedAcquireOfPrefetchedSlotDisposesUnsafePromotion() {
        // Native-pull path: acquiring a prefetched slot whose onSlotAttached records the
        // slot and then throws must dispose the unsafe promotion instead of returning it
        // to the prefetch pool, and preserve the original error.
        val (node, manager) = newManager(attachThrowAt = "k2")
        val provider = CountingProvider(itemCount = 4)
        manager.prefetchRange(2..3, provider, 1, recomposer)
        assertEquals(2, manager.prefetchedSlotCount)

        val thrown = assertFailsWith<IllegalStateException> {
            manager.acquireSlot(2, provider, 1, recomposer)
        }
        assertEquals("attach boom at k2", thrown.message)
        assertEquals(0, manager.activeSlotCount)
        // Only the untouched k3 remains prefetched; the unsafe k2 promotion must not
        // return to the prefetch pool.
        assertEquals(1, manager.prefetchedSlotCount)
        assertNull(manager.peekActiveOrPrefetched("k2"), "unsafe promotion must not return to the prefetch pool")
        assertEquals(0, manager.pooledSlotCount)
        assertEquals(1, manager.disposedSlotsCount)
        // The failed attach gets a best-effort detach attempt: the host may hold a
        // partial native attachment that only a detach can release.
        assertTrue("k2" in node.detachedKeys.map { it.toString() }, "failed attach gets a best-effort detach attempt")
        assertTrue("k2" in node.disposedKeys.toSet())
        assertTrue(
            "k2" !in node.attachedKeys,
            "onSlotDisposed must release the partial attach record, attachedKeys=${node.attachedKeys}",
        )

        // A healed retry acquires a fresh slot from a clean state.
        node.attachThrowAt = null
        val slot = manager.acquireSlot(2, provider, 2, recomposer)
        assertEquals("k2", slot.key)
        assertTrue(slot.active)
        manager.disposeAll()
        assertEquals(provider.enterCounts, provider.cleanCounts)
    }

    @Test
    fun slotDisposalAttemptsAllCleanupStagesWhenEffectDisposalThrows() {
        // A DisposableEffect cleanup that throws during composition.dispose() must not skip
        // the peer cleanup stages: clearChildren and the host's onSlotDisposed still run for
        // every slot, and the first failure is rethrown.
        val (node, manager) = newManager()
        val provider = CountingProvider(itemCount = 3, disposeFailAt = 1)
        manager.bindWindow(0..2, provider, 1, recomposer)
        val slotRoots = manager.activeSlotsInOrder().map { it.root }

        val thrown = assertFailsWith<IllegalStateException> { manager.disposeAll() }
        assertEquals("dispose boom at 1", thrown.message)
        assertEquals(3, manager.disposedSlotsCount, "every slot must be disposed despite the failure")
        assertEquals(setOf("k0", "k1", "k2"), node.disposedKeys.toSet(), "onSlotDisposed must run for every slot")
        assertTrue(slotRoots.all { it.childCount == 0 }, "clearChildren must run for every slot")
        assertEquals(0, manager.activeSlotCount)
        assertEquals(0, manager.pooledSlotCount)
    }

    @Test
    fun failedSlotAttachDisposesAcquiredSlotWithoutStrandingIt() {
        // host.onSlotAttached records the slot (partial native attach) and then throws for
        // the fresh slot: the manager records ownership before the callback, so rollback
        // disposes the slot instead of stranding it, and the dispose hook releases the
        // partial attach record.
        val (node, manager) = newManager(attachThrowAt = "k2")
        val provider = CountingProvider(itemCount = 4)
        manager.bindWindow(0..1, provider, 1, recomposer)

        val thrown = assertFailsWith<IllegalStateException> {
            manager.bindWindow(0..2, provider, 2, recomposer)
        }
        assertEquals("attach boom at k2", thrown.message)
        assertEquals(listOf("k0", "k1"), manager.activeSlotsInOrder().map { it.key })
        assertEquals(1, manager.disposedSlotsCount, "acquired slot with failed attach must be disposed")
        // The failed attach gets a best-effort detach attempt: the host may hold a
        // partial native attachment that only a detach can release.
        assertTrue("k2" in node.detachedKeys.map { it.toString() })
        assertTrue("k2" in node.disposedKeys.toSet())
        assertTrue("k2" !in node.attachedKeys, "onSlotDisposed must release the partial attach record")

        // The next bind works from a clean state.
        node.attachThrowAt = null
        manager.bindWindow(0..2, provider, 3, recomposer)
        assertEquals(listOf("k0", "k1", "k2"), manager.activeSlotsInOrder().map { it.key })
        manager.disposeAll()
        assertEquals(provider.enterCounts, provider.cleanCounts)
    }

    @Test
    fun nativeAcquisitionProtectsFreshExistingAndPrefetchedSlotsFromReentrantRelease() {
        val (node, manager) = newManager()
        val provider = CountingProvider(itemCount = 3)
        provider.onContentType = { manager.releaseSlot(provider.key(it)) }
        node.releaseOnAttach = "k0"

        val fresh = manager.acquireSlot(0, provider, 1, recomposer)
        assertSame(fresh, manager.acquireSlot(0, provider, 2, recomposer))
        assertTrue(fresh.active)
        assertEquals(0, manager.pooledSlotCount)

        manager.prefetchRange(1..1, provider, 1, recomposer)
        val prefetched = manager.peekActiveOrPrefetched("k1")
        node.releaseOnAttach = "k1"
        assertSame(prefetched, manager.acquireSlot(1, provider, 2, recomposer))
        assertTrue(prefetched!!.active)
        assertEquals(listOf(fresh, prefetched), manager.activeSlotsInOrder())

        node.releaseOnAttach = "k2"
        node.releaseOnDetach = "k2"
        node.attachThrowAt = "k2"
        assertFailsWith<IllegalStateException> { manager.acquireSlot(2, provider, 2, recomposer) }
        assertEquals(listOf<Any>("k2"), node.detachedKeys)
        assertEquals(listOf<Any>("k2"), node.disposedKeys)
        assertEquals(0, manager.pooledSlotCount)
        assertNull(manager.peekActiveOrPrefetched("k2"))

        node.attachThrowAt = null
        manager.releaseSlot("k1")
        assertSame(prefetched, manager.acquireSlot(2, provider, 2, recomposer))
        assertEquals(3, manager.createdSlotsCount)
        assertEquals(1, manager.reusedSlotsCount)
        manager.disposeAll()
        assertEquals(provider.enterCounts, provider.cleanCounts)
    }

    @Test
    fun reentrantPrefetchDuringPromotionSkipsEverySelectedKey() {
        val (node, manager) = newManager()
        val provider = CountingProvider(itemCount = 3)
        manager.prefetchRange(0..0, provider, 1, recomposer)
        val prefetched = manager.peekActiveOrPrefetched("k0")
        node.onAttach = { slot ->
            if (slot.key == "k0") {
                assertFailsWith<IllegalStateException> { manager.acquireSlot(0, provider, 2, recomposer) }
                assertFailsWith<IllegalStateException> { manager.bindWindow(2..2, provider, 2, recomposer) }
                manager.prefetchRange(2..2, provider, 2, recomposer)
                assertSame(prefetched, manager.peekActiveOrPrefetched("k0"))
                manager.prefetchRange(0..2, provider, 3, recomposer)
                assertTrue(slot.active)
                assertEquals(1, slot.boundProviderVersion)
                assertNull(manager.peekActiveOrPrefetched("k1"))
            }
        }

        manager.bindWindow(0..1, provider, 1, recomposer)
        assertSame(prefetched, manager.peekActiveOrPrefetched("k0"))
        assertEquals(listOf("k0", "k1"), manager.activeSlotsInOrder().map { it.key })
        assertEquals(1, manager.prefetchedSlotCount)
        assertEquals(3, manager.createdSlotsCount)
        manager.disposeAll()
        assertEquals(provider.enterCounts, provider.cleanCounts)
    }

    @Test
    fun reentrantReleaseDuringAttachKeepsSlotActiveUntilBindCommits() {
        val (node, manager) = newManager()
        val provider = CountingProvider(itemCount = 1)
        node.releaseOnAttach = "k0"

        manager.bindWindow(0..0, provider, 1, recomposer)

        val slot = manager.peekActiveOrPrefetched("k0")
        assertTrue(slot != null && slot.active)
        assertEquals(1, manager.activeSlotCount)
        assertEquals(0, manager.pooledSlotCount)
        assertEquals(emptyList(), node.detachedKeys)
        assertEquals(emptyList(), node.disposedKeys)

        node.releaseOnAttach = null
        manager.releaseSlot("k0")
        assertEquals(0, manager.activeSlotCount)
        assertEquals(1, manager.pooledSlotCount)
        assertEquals(listOf<Any>("k0"), node.detachedKeys)
        manager.disposeAll()
        assertEquals(provider.enterCounts, provider.cleanCounts)
    }

    @Test
    fun promotedPrefetchCannotBeReleasedDuringLaterAttach() {
        val (node, manager) = newManager()
        val provider = CountingProvider(itemCount = 2)
        manager.prefetchRange(0..0, provider, 1, recomposer)
        val prefetched = manager.peekActiveOrPrefetched("k0")
        node.releaseEarlierOnAttach = "k0"
        manager.bindWindow(0..1, provider, 1, recomposer)
        assertTrue(manager.peekActiveOrPrefetched("k0") === prefetched)
        assertTrue(prefetched!!.active)
        assertEquals(2, manager.activeSlotCount)
        assertEquals(0, manager.pooledSlotCount)
        manager.disposeAll()
        assertEquals(provider.enterCounts, provider.cleanCounts)
    }

    @Test
    fun nestedReleaseDuringDetachDoesNotDoublePoolOrOrphanSlot() {
        val (node, manager) = newManager()
        val provider = CountingProvider(itemCount = 2)
        manager.bindWindow(0..0, provider, 1, recomposer)
        node.releaseOnDetach = "k0"

        manager.releaseSlot("k0")

        assertEquals(0, manager.activeSlotCount)
        assertEquals(0, manager.prefetchedSlotCount)
        assertEquals(1, manager.pooledSlotCount)
        assertEquals(listOf<Any>("k0"), node.detachedKeys)
        assertEquals(emptyList(), node.disposedKeys)
        assertEquals(mapOf(0 to 1), provider.cleanCounts)

        node.releaseOnDetach = null
        val reused = manager.acquireSlot(1, provider, 2, recomposer)
        assertEquals("k1", reused.key)
        assertEquals(0, manager.pooledSlotCount)
        manager.disposeAll()
        assertEquals(provider.enterCounts, provider.cleanCounts)
    }

    @Test
    fun releaseDisposesInsteadOfPoolingWhenRetiredDuringDetach() {
        val (node, manager) = newManager()
        val provider = CountingProvider(itemCount = 1)
        manager.bindWindow(0..0, provider, 1, recomposer)
        val failure = IllegalStateException("retired")
        var retired = false
        node.compositionFailureCoordinator = object : LazyCompositionFailureCoordinator {
            override val retiredFailure: Throwable? get() = if (retired) failure else null
            override fun beginOperation() = Unit
            override fun endOperation() = Unit
            override fun onCompositionFailure(failure: Throwable) { throw failure }
        }
        node.onDetach = { retired = true }
        assertFailsWith<IllegalStateException> { manager.releaseSlot("k0") }
        assertEquals(0, manager.pooledSlotCount)
        assertEquals(1, manager.disposedSlotsCount)
        assertEquals(provider.enterCounts, provider.cleanCounts)
    }

    @Test
    fun runtimeRetirementAtReleaseUnwindDrainsNewlyPooledSlotOnce() {
        val (node, manager) = newManager()
        val provider = CountingProvider(itemCount = 1)
        manager.bindWindow(0..0, provider, 1, recomposer)
        var operationDepth = 0
        var retired = false
        node.compositionFailureCoordinator = object : LazyCompositionFailureCoordinator {
            override val retiredFailure: Throwable? get() = null
            override fun beginOperation() { operationDepth++ }
            override fun endOperation() {
                operationDepth--
                if (operationDepth == 0 && !retired) {
                    retired = true
                    manager.disposeAll()
                }
            }
            override fun onCompositionFailure(failure: Throwable) { throw failure }
        }

        manager.releaseSlot("k0")

        assertTrue(retired)
        assertEquals(0, operationDepth)
        assertEquals(0, manager.activeSlotCount)
        assertEquals(0, manager.prefetchedSlotCount)
        assertEquals(0, manager.pooledSlotCount)
        assertEquals(1, manager.disposedSlotsCount)
        assertEquals(listOf<Any>("k0"), node.detachedKeys)
        assertEquals(listOf<Any>("k0"), node.disposedKeys)
        assertEquals(provider.enterCounts, provider.cleanCounts)
    }

    @Test
    fun failedRollbackDetachDisposesPromotedPrefetchedSlotInsteadOfPoolingIt() {
        // A promoted prefetched slot whose attach completed but whose best-effort rollback
        // detach throws may still be natively attached: rollback must dispose it and never
        // return it to the prefetch pool, while the original bind error is preserved with
        // the detach failure suppressed.
        val (node, manager) = newManager(detachThrowAt = "k2")
        val provider = CountingProvider(itemCount = 4)
        manager.bindWindow(0..1, provider, 1, recomposer)
        manager.prefetchRange(2..2, provider, 1, recomposer)
        assertEquals(1, manager.prefetchedSlotCount)

        provider.failAt = 3
        val thrown = assertFailsWith<IllegalStateException> {
            manager.bindWindow(0..3, provider, 2, recomposer)
        }
        assertEquals("compose boom at 3", thrown.message)
        assertTrue(
            thrown.suppressedExceptions.any { it.message == "detach boom at k2" },
            "rollback detach failure must be suppressed, suppressed=${thrown.suppressedExceptions}",
        )
        assertEquals(listOf("k0", "k1"), manager.activeSlotsInOrder().map { it.key })
        // The slot whose rollback detach failed must not return to the prefetch pool.
        assertEquals(0, manager.prefetchedSlotCount, "unsafe promotion must not return to the prefetch pool")
        assertNull(manager.peekActiveOrPrefetched("k2"))
        assertEquals(0, manager.pooledSlotCount)
        assertTrue("k2" in node.detachedKeys, "rollback attempts a best-effort detach")
        assertTrue("k2" in node.disposedKeys.toSet())
        assertTrue("k2" !in node.attachedKeys, "onSlotDisposed must release the attach record")

        // A healed retry rebuilds the window; k2 and k3 are freshly created.
        node.detachThrowAt = null
        provider.failAt = null
        manager.bindWindow(0..3, provider, 3, recomposer)
        assertEquals(listOf("k0", "k1", "k2", "k3"), manager.activeSlotsInOrder().map { it.key })
        manager.disposeAll()
        assertEquals(provider.enterCounts, provider.cleanCounts)
    }

    @Test
    fun failedOutgoingDetachDisposesSlotInsteadOfPoolingIt() {
        // An outgoing slot whose onSlotDetached throws may still be natively attached to
        // the host: it must be disposed instead of entering the reuse pool, or a later
        // bind would hand out a slot the host still parents. The original detach error is
        // preserved with the disposal failure suppressed, and a healed retry works.
        val (node, manager) = newManager(detachThrowAt = "k1")
        val provider = CountingProvider(itemCount = 4, disposeFailAt = 1)
        manager.bindWindow(0..2, provider, 1, recomposer)
        assertEquals(3, manager.activeSlotCount)

        val thrown = assertFailsWith<IllegalStateException> {
            manager.bindWindow(0..0, provider, 2, recomposer)
        }
        assertEquals("detach boom at k1", thrown.message)
        assertTrue(
            thrown.suppressedExceptions.any { it.message == "dispose boom at 1" },
            "disposal failure must be suppressed, suppressed=${thrown.suppressedExceptions}",
        )
        // The unsafe slot was disposed, never pooled; the rest of the failed bind's owned
        // slots stay owned.
        assertEquals(0, manager.pooledSlotCount)
        assertNull(manager.peekActiveOrPrefetched("k1"))
        assertTrue("k1" in node.detachedKeys, "the failing detach was still attempted")
        assertTrue("k1" in node.disposedKeys.toSet())
        assertTrue("k1" !in node.attachedKeys, "onSlotDisposed must release the attach record")
        assertEquals(listOf("k0", "k2"), manager.activeSlotsInOrder().map { it.key })

        // A healed retry rebuilds the window from a clean state.
        node.detachThrowAt = null
        provider.disposeFailAt = null
        manager.bindWindow(0..2, provider, 3, recomposer)
        assertEquals(listOf("k0", "k1", "k2"), manager.activeSlotsInOrder().map { it.key })
        manager.disposeAll()
        assertEquals(4, manager.disposedSlotsCount, "the unsafe slot was disposed exactly once")
    }

    // ---------------- Synchronous subcomposition failure propagation to owning runtime ----------------

    @Test
    fun freshSetContentFailureNotifiesRuntimeSinkAfterRollbackWithOriginalCause() {
        val (node, manager) = newManager()
        val failures = mutableListOf<Throwable>()
        node.compositionFailureCoordinator = RecordingFailureCoordinator(failures)
        val provider = CountingProvider(itemCount = 2).apply { failAt = 0 }

        val thrown = assertFailsWith<IllegalStateException> {
            manager.bindWindow(0..1, provider, 1, recomposer)
        }
        assertEquals("compose boom at 0", thrown.message)
        assertEquals(1, failures.size, "fresh setContent failure must notify the runtime once")
        assertSame(thrown, failures.single())
        assertEquals(0, manager.activeSlotCount)
        assertEquals(0, manager.pooledSlotCount)
        assertEquals(0, manager.prefetchedSlotCount)
        assertEquals(1, manager.disposedSlotsCount, "the fresh slot is disposed by acquisition cleanup before rollback")
        manager.disposeAll()
    }

    @Test
    fun reusedSetContentWithReuseFailureNotifiesRuntimeSinkWithOriginalCause() {
        val (node, manager) = newManager()
        val failures = mutableListOf<Throwable>()
        node.compositionFailureCoordinator = RecordingFailureCoordinator(failures)
        val provider = CountingProvider(itemCount = 3)
        manager.bindWindow(0..2, provider, 1, recomposer)
        // Shrink so item 2's slot enters the reuse pool.
        manager.bindWindow(0..1, provider, 2, recomposer)
        assertEquals(1, manager.pooledSlotCount)

        provider.failAt = 2
        val thrown = assertFailsWith<IllegalStateException> {
            manager.bindWindow(0..2, provider, 3, recomposer)
        }
        assertEquals("compose boom at 2", thrown.message)
        assertEquals(1, failures.size, "reused setContentWithReuse failure must notify the runtime once")
        assertSame(thrown, failures.single())
        // The failed pooled slot is disposed, the prior window stays owned and the sink
        // ran only after slot ownership was unwound.
        assertEquals(0, manager.pooledSlotCount)
        assertEquals(listOf("k0", "k1"), manager.activeSlotsInOrder().map { it.key })
        assertEquals(1, manager.disposedSlotsCount, "the failed pooled slot is disposed, not re-pooled")
        manager.disposeAll()
    }

    @Test
    fun activeSetContentFailureNotifiesRuntimeSinkWithOriginalCause() {
        val (node, manager) = newManager()
        val failures = mutableListOf<Throwable>()
        node.compositionFailureCoordinator = RecordingFailureCoordinator(failures)
        val provider = CountingProvider(itemCount = 2)
        manager.bindWindow(0..1, provider, 1, recomposer)
        assertEquals(2, manager.activeSlotCount)

        // Reorder the surviving keys so slot "k1" updates its index (1 -> 0) and its
        // active composition is recomposed synchronously by updateSlotContent.
        val reordered = object : LazyItemProvider {
            override val itemCount: Int = 2
            override fun key(index: Int): Any = if (index == 0) "k1" else "k0"
            override fun contentType(index: Int): Any? = null
            override fun indexOfKey(key: Any): Int = if (key == "k1") 0 else if (key == "k0") 1 else -1

            @Composable
            @BirchComposable
            override fun ItemContent(index: Int) {
                error("active compose boom at $index")
            }
        }
        val thrown = assertFailsWith<IllegalStateException> {
            manager.bindWindow(0..1, reordered, 2, recomposer)
        }
        assertEquals("active compose boom at 0", thrown.message)
        assertEquals(1, failures.size, "active setContent failure must notify the runtime once")
        assertSame(thrown, failures.single())
        assertEquals(2, manager.activeSlotCount)
        assertEquals(0, manager.pooledSlotCount)
        assertEquals(0, manager.disposedSlotsCount)
        manager.disposeAll()
    }
}

private class RecordingFailureCoordinator(
    private val failures: MutableList<Throwable>,
) : LazyCompositionFailureCoordinator {
    override val retiredFailure: Throwable?
        get() = failures.lastOrNull()

    override fun beginOperation() {}

    override fun endOperation() {}

    override fun onCompositionFailure(failure: Throwable) {
        failures += failure
    }
}
