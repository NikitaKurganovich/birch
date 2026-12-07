@file:BirchComposable

package dev.babananick.birch.core

import androidx.compose.runtime.Composable
import androidx.compose.runtime.Composition
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Recomposer
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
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

private interface BirchSlotRenderer {
    @Composable
    fun Render()
}

private data class BirchSlotModel(
    val title: String,
    val content: BirchContent,
)

@Composable
private fun CardSlot(content: @Composable () -> Unit) {
    Column {
        content()
    }
}

class BirchComposableErgonomicsTest {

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

    private fun renderSlot(content: BirchContent) = composition.setContent {
        CompositionLocalProvider(LocalWidgetFactory provides factory) {
            content()
        }
    }

    @Test
    fun fileScopedBirchComposableInterfaceAndInferredSlotComposeCleanly() {
        val renderer = object : BirchSlotRenderer {
            @Composable
            override fun Render() {
                CardSlot {
                    Text("file-scoped-interface")
                }
            }
        }

        renderSlot {
            Column {
                renderer.Render()
            }
        }

        val outerCol = root.childAt(0) as BirchColumnNode
        val cardCol = outerCol.childAt(0) as BirchColumnNode
        assertEquals("file-scoped-interface", (cardCol.childAt(0) as BirchTextNode).text)
    }

    @Test
    fun birchContentTypealiasWorksInModelsAndHostWrappers() = runTest {
        var count by mutableStateOf(0)
        val model = BirchSlotModel(
            title = "counter",
            content = {
                Column {
                    Text("${modelTitlePlaceholder(count)}")
                }
            },
        )

        renderSlot {
            Column(content = model.content)
        }

        val outerCol = root.childAt(0) as BirchColumnNode
        val innerCol = outerCol.childAt(0) as BirchColumnNode
        assertEquals("count=0", (innerCol.childAt(0) as BirchTextNode).text)

        count = 3
        clock.sendFrame()
        assertEquals("count=3", (innerCol.childAt(0) as BirchTextNode).text)
    }
}

private fun modelTitlePlaceholder(count: Int): String = "count=$count"
