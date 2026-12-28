package dev.babananick.birch.core.lazy

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import dev.babananick.birch.core.RecompositionBudgetHarness
import dev.babananick.birch.core.ui.Arrangement
import dev.babananick.birch.core.ui.Modifier
import dev.babananick.birch.core.ui.Orientation
import dev.babananick.birch.core.ui.dp
import dev.babananick.birch.core.ui.padding
import dev.babananick.birch.core.ui.scale
import dev.babananick.birch.core.ui.size
import dev.babananick.birch.core.widgets.Box
import dev.babananick.birch.core.widgets.Button
import dev.babananick.birch.core.widgets.Column
import dev.babananick.birch.core.widgets.Row
import dev.babananick.birch.core.widgets.Spacer
import dev.babananick.birch.core.widgets.Text
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class ViewportAndRecompositionFuzzTest {

    @Test
    fun lazyViewportWindowFuzzHandlesExtremeOverscanExtentsAndScrollOffsets() {
        val counts = listOf(0, 1, -5, 250)
        val overscans = listOf(0, 1, -10, Int.MAX_VALUE)
        val floats = listOf(0f, 1f, -50f, Int.MAX_VALUE.toFloat(), Float.NaN, Float.POSITIVE_INFINITY)

        for (count in counts) {
            val provider = if (count <= 0) {
                LazyItemProvider.Empty
            } else {
                LazyListScopeImpl().apply {
                    items(count, key = { "k-$it" }) {}
                }.build()
            }
            for (overscan in overscans) {
                for (value in floats) {
                    val viewport = LazyViewportWindow()
                    viewport.configure(
                        itemCount = count,
                        gap = value,
                        overscan = overscan,
                        estimatedItemSize = value,
                        orientation = Orientation.Vertical,
                        viewportSize = value,
                        provider = provider,
                    )
                    val range = viewport.computeActiveRange()
                    if (count <= 0) {
                        assertTrue(range.isEmpty())
                    } else {
                        assertTrue(!range.isEmpty(), "count=$count overscan=$overscan value=$value produced empty range")
                        assertTrue(range.first >= 0)
                        assertTrue(range.last < count)
                        if (overscan == Int.MAX_VALUE) {
                            assertEquals(0 until count, range)
                        }
                    }

                    viewport.setScrollOffset(value)
                    assertTrue(viewport.scrollOffset.isFinite() && viewport.scrollOffset >= 0f)
                    viewport.scrollToItem(Int.MIN_VALUE, value)
                    viewport.scrollToItem(Int.MAX_VALUE, value)
                    assertTrue(viewport.scrollOffset.isFinite() && viewport.scrollOffset >= 0f)

                    if (count > 0) {
                        viewport.recordMeasurementAndAnchor(0, value)
                        assertTrue(viewport.totalContentSize().isFinite() && viewport.totalContentSize() >= 0f)
                    }
                    val snap = viewport.computeLayoutInfo(provider)
                    assertTrue(snap.totalContentSize.isFinite() && snap.totalContentSize >= 0f)
                }
            }
        }
    }

    @Test
    fun extremeStateMutationsConvergeWithinCappedRecompositionBudget() = runTest {
        val harness = RecompositionBudgetHarness()
        try {
            var label by mutableStateOf("")
            var pad by mutableStateOf(0.dp)
            var sizeDim by mutableStateOf(0.dp)
            var spacing by mutableStateOf(0.dp)
            var scaleFactor by mutableStateOf(1f)

            harness.setContent {
                Column(arrangement = Arrangement.spacedBy(spacing)) {
                    Box(modifier = Modifier.padding(pad).size(sizeDim, sizeDim).scale(scaleFactor)) {
                        Row(arrangement = Arrangement.spacedBy(spacing)) {
                            Button(onClick = {}) {
                                Text(label)
                            }
                            Spacer(Modifier.size(sizeDim, sizeDim))
                        }
                    }
                }
            }

            val cases = listOf(
                Triple("", (-10).dp, 0.dp),
                Triple("X".repeat(15_000), 1.dp, 1.dp),
                Triple("Max", Int.MAX_VALUE.dp, Int.MAX_VALUE.dp),
                Triple("Negative", (-500).dp, (-1).dp),
            )
            for ((nextLabel, nextPad, nextSize) in cases) {
                label = nextLabel
                pad = nextPad
                sizeDim = nextSize
                spacing = nextPad
                scaleFactor = if (nextSize.value <= 0f) -2f else 2f
                val frames = harness.pumpFrames(maxFrames = 10)
                assertTrue(frames <= 2, "Expected <= 2 recomposition frames, took $frames")
            }

            harness.dispose()
            assertEquals(0, harness.backend.activeNativeHandles)
        } finally {
            harness.dispose()
        }
    }
}
