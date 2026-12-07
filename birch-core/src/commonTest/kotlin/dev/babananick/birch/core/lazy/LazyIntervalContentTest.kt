package dev.babananick.birch.core.lazy

import androidx.compose.runtime.Composable
import dev.babananick.birch.core.BirchTextNode
import dev.babananick.birch.core.LocalWidgetFactory
import dev.babananick.birch.core.ManualFrameClock
import dev.babananick.birch.core.TestWidgetFactory
import dev.babananick.birch.core.BirchApplier
import dev.babananick.birch.core.startGlobalSnapshotNotifications
import dev.babananick.birch.core.widgets.Text
import androidx.compose.runtime.Composition
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Recomposer
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue

class LazyIntervalContentTest {

    @Test
    fun buildsIntervalsAndSupportsBinaryLookupAcrossLargeDatasets() {
        val scope = LazyListScopeImpl()
        scope.item(key = "header", contentType = "header") { Text("Header") }
        scope.items(
            count = 100_000,
            key = { idx -> "row-$idx" },
            contentType = { idx -> if (idx % 10 == 0) "milestone" else "row" },
        ) { idx -> Text("Row $idx") }
        scope.item(key = "footer", contentType = "footer") { Text("Footer") }

        val provider = scope.build()
        assertEquals(100_002, provider.itemCount)

        assertEquals("header", provider.key(0))
        assertEquals("header", provider.contentType(0))

        assertEquals("row-0", provider.key(1))
        assertEquals("milestone", provider.contentType(1))
        assertEquals("row-50000", provider.key(50_001))
        assertEquals("row", provider.contentType(50_002))

        assertEquals("footer", provider.key(100_001))
        assertEquals("footer", provider.contentType(100_001))

        assertEquals(0, provider.indexOfKey("header"))
        assertEquals(50_001, provider.indexOfKey("row-50000"))
        assertEquals(100_001, provider.indexOfKey("footer"))
        assertEquals(-1, provider.indexOfKey("missing"))
    }

    @Test
    fun defaultKeysAndEmptyCountsBehaveCorrectly() {
        val scope = LazyListScopeImpl()
        scope.items(0) { Text("Never") }
        scope.items(listOf("alpha", "beta")) { Text(it) }
        scope.itemsIndexed(arrayOf("x", "y"), key = { idx, item -> "$idx:$item" }) { _, item -> Text(item) }

        val provider = scope.build()
        assertEquals(4, provider.itemCount)
        assertEquals(DefaultLazyKey(0), provider.key(0))
        assertEquals(DefaultLazyKey(1), provider.key(1))
        assertEquals("0:x", provider.key(2))
        assertEquals("1:y", provider.key(3))

        assertEquals(0, provider.indexOfKey(DefaultLazyKey(0)))
        assertEquals(1, provider.indexOfKey(DefaultLazyKey(1)))
        assertEquals(3, provider.indexOfKey("1:y"))
        assertEquals(-1, provider.indexOfKey(DefaultLazyKey(99)))
    }

    @Test
    fun negativeCountThrowsAndZeroTotalBuildsEmptyProvider() {
        val scope = LazyListScopeImpl()
        assertFailsWith<IllegalArgumentException> {
            scope.items(-1) { Text("Bad") }
        }
        scope.items(0) { Text("Empty") }
        val provider = scope.build()
        assertEquals(0, provider.itemCount)
        assertEquals(LazyItemProvider.Empty, provider)
        assertEquals(-1, provider.indexOfKey("anything"))
    }

    @Test
    fun outOfBoundsIndexThrows() {
        val scope = LazyListScopeImpl().apply { item { Text("Only") } }
        val provider = scope.build()
        assertFailsWith<IndexOutOfBoundsException> { provider.key(-1) }
        assertFailsWith<IndexOutOfBoundsException> { provider.key(1) }
    }

    @Test
    fun itemContentComposesExpectedLocalIndex() {
        val factory = TestWidgetFactory()
        val root = factory.root()
        val clock = ManualFrameClock()
        val scope = CoroutineScope(Dispatchers.Unconfined + clock)
        val recomposer = Recomposer(scope.coroutineContext)
        val composition = Composition(BirchApplier(root), recomposer)
        val notifications = startGlobalSnapshotNotifications(scope)
        scope.launch(start = CoroutineStart.UNDISPATCHED) { recomposer.runRecomposeAndApplyChanges() }

        try {
            val lazyScope = LazyListScopeImpl().apply {
                item { Text("head") }
                items(listOf("A", "B")) { item -> Text("item:$item") }
            }
            val provider = lazyScope.build()
            composition.setContent {
                CompositionLocalProvider(LocalWidgetFactory provides factory) {
                    provider.ItemContent(0)
                    provider.ItemContent(2)
                }
            }
            assertEquals(2, root.childCount)
            assertEquals("head", (root.childAt(0) as BirchTextNode).text)
            assertEquals("item:B", (root.childAt(1) as BirchTextNode).text)
            assertTrue(provider.itemCount == 3)
        } finally {
            notifications.dispose()
            composition.dispose()
            recomposer.cancel()
            scope.cancel()
        }
    }
}
