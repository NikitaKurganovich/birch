package dev.babananick.birch.core

import androidx.compose.runtime.Composable
import androidx.compose.runtime.Composition
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.Recomposer
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import dev.babananick.birch.core.BirchComposable
import dev.babananick.birch.core.style.BirchPresetThemes
import dev.babananick.birch.core.style.DefaultStyleKeys
import dev.babananick.birch.core.style.LocalBirchTheme
import dev.babananick.birch.core.style.Paint
import dev.babananick.birch.core.style.SolidColor
import dev.babananick.birch.core.style.birchTheme
import dev.babananick.birch.core.style.style
import dev.babananick.birch.core.ui.Color
import dev.babananick.birch.core.widgets.Button
import dev.babananick.birch.core.widgets.Column
import dev.babananick.birch.core.widgets.Row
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
import kotlin.test.assertSame
import kotlin.test.assertTrue

class TreeCompositionTest {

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
    fun buildsExpectedTreeShape() {
        compose {
            Column {
                Text("hello")
                Button(onClick = {}) { Text("go") }
            }
        }

        assertEquals(1, root.childCount)
        val column = root.childAt(0)
        assertTrue(column is BirchColumnNode)
        assertEquals(2, column.childCount)
        assertTrue(column.childAt(0) is BirchTextNode)
        val button = column.childAt(1)
        assertTrue(button is BirchButtonNode)
        assertEquals(1, button.childCount)
        assertEquals("hello", (column.childAt(0) as BirchTextNode).text)
    }

    @Test
    fun forgettingRememberedApplierRootDoesNotReleaseHostRootOrMountedSibling() = runTest {
        var keepRootReference by mutableStateOf(true)
        compose {
            if (keepRootReference) {
                val rememberedHostRoot = remember { root }
                DisposableEffect(rememberedHostRoot) {
                    onDispose { rememberedHostRoot.onRelease() }
                }
            }
            Text("still mounted")
        }

        assertEquals(1, root.childCount)
        val sibling = root.childAt(0)
        keepRootReference = false
        clock.sendFrame()

        assertEquals(1, root.childCount)
        assertSame(sibling, root.childAt(0))
        assertEquals("still mounted", (sibling as BirchTextNode).text)
        assertEquals(0, root.removals)
    }

    @Test
    fun detachedSubtreeCanBeReattachedBeforeRootTeardown() = runTest {
        compose { Text("movable") }
        val original = root.childAt(0)

        // Mirrors Compose's applier detach/reinsert cycle for movable content.
        root.detachChildrenForComposition(0, 1)
        assertEquals(0, root.childCount)
        assertEquals(0, (original as BirchTextNode).removals)

        root.insertChildAt(0, original)
        assertEquals(1, root.childCount)
        assertSame(original, root.childAt(0))
        assertEquals("movable", original.text)
        assertEquals(0, original.removals)
    }

    @Test
    fun recomposesOnStateChange() = runTest {
        var count by mutableStateOf(0)
        compose { Text("taps: $count") }

        val textNode = root.childAt(0) as BirchTextNode
        assertEquals("taps: 0", textNode.text)

        count = 1
        clock.sendFrame()
        assertEquals("taps: 1", textNode.text)
    }

    @Test
    fun reordersChildrenOnListChange() = runTest {
        var items by mutableStateOf(listOf("a", "b", "c"))
        compose {
            Row {
                items.forEach { item ->
                    key(item) {
                        Text(item)
                    }
                }
            }
        }

        val row = root.childAt(0)
        val nodeA = row.childAt(0)
        val nodeB = row.childAt(1)
        val nodeC = row.childAt(2)
        assertEquals(listOf("a", "b", "c"), row.children.map { (it as BirchTextNode).text })

        // Forward move (a -> end): exercises Applier.move where from < to
        items = listOf("b", "c", "a")
        clock.sendFrame()
        assertEquals(listOf("b", "c", "a"), row.children.map { (it as BirchTextNode).text })
        assertSame(nodeB, row.childAt(0))
        assertSame(nodeC, row.childAt(1))
        assertSame(nodeA, row.childAt(2))

        // Backward move (c -> front): exercises Applier.move where from > to
        items = listOf("c", "a", "b")
        clock.sendFrame()
        assertEquals(listOf("c", "a", "b"), row.children.map { (it as BirchTextNode).text })
        assertSame(nodeC, row.childAt(0))
        assertSame(nodeA, row.childAt(1))
        assertSame(nodeB, row.childAt(2))

        items = listOf("c")
        clock.sendFrame()
        assertEquals(listOf("c"), row.children.map { (it as BirchTextNode).text })
    }

    @Test
    fun themeProvidesDefaultsAndInlineOverrides() {
        val theme = birchTheme {
            style(DefaultStyleKeys.Button) {
                background = SolidColor(Color(0xFF111111u))
            }
        }
        compose {
            CompositionLocalProvider(LocalBirchTheme provides theme) {
                Column {
                    Button(onClick = {}) { Text("themed") }
                    Button(onClick = {}, style = style { background = SolidColor(Color(0xFF222222u)) }) {
                        Text("inline")
                    }
                }
            }
        }

        val column = root.childAt(0)
        val themedButton = column.childAt(0) as BirchButtonNode
        val inlineButton = column.childAt(1) as BirchButtonNode

        assertEquals(Paint.Solid(Color(0xFF111111u)), themedButton.style.background)
        assertEquals(Paint.Solid(Color(0xFF222222u)), inlineButton.style.background)
    }

    @Test
    fun presetThemeIsBuildable() {
        val theme = BirchPresetThemes.light()
        assertEquals(
            Paint.Solid(Color(0xFF3D5AFEu)),
            theme.style(DefaultStyleKeys.Button)?.background,
        )
        assertEquals(Color(0xFF3D5AFEu), theme[BirchPresetThemes.Accent])
    }
}
